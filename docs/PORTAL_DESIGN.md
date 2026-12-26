# 彩虹市：网页门户（caihongcity-portal）

专用服务端的前置模组，给地图这类需要网页的模块提供**同一个端口、同一套登录态、同一套账号**；聊天室已并入本模组，作为 `/chat/` 子页面，同时让门户成为网页端的数据传输工具（后端）。

- 模块目录：`caihongcity-portal`
- mod id：`caihongcity_portal`
- 环境：`server`（`fabric.mod.json`），运行时再检查 `server.isDedicated()`
- 默认端口：`8890`
- 配置：`config/caihongcity-portal/config.json`
- 账号：`config/caihongcity-portal/accounts.json`

## 1. 为什么需要它

地图原来接管 MTR 的 8888，聊天室原本自带 8891 与昵称登录，于是变成「每个模块一个端口、一套账号、一次登录」。
门户把网页层收拢成一层：

- 一个监听端口，模块按路径前缀挂载（`/map/`、`/chat/`），资源也按 `/{module}/assets/…` 隔离
- 账号、登录、会话、CSRF、限速只实现一次
- 模块不再各自解析 cookie，拿到的请求上下文直接带 `uuid / name`
- 门户**只提供登录接口，不强制登录**；哪个页面要登录由模块自己决定

## 2. 账号模型

- 主键：游戏角色 UUID；一个 UUID 一个网页账号
- 账号名：注册时的游戏名；改名后进服自动同步显示名，旧名字释放
- 密码：PBKDF2-HMAC-SHA256，随机 16 字节盐、210000 次迭代，参数写进每条记录（后续可提高迭代次数）
- 存储：`accounts.json`，带 `version`，单写线程 + 临时文件原子替换；量级几百个账号足够
- 会话：随机 token，内存保存，默认 **30 天**（`session_days` 可改）；**改密会吊销该账号全部会话**；重启后需重新登录

## 3. 注册流程

1. 玩家进服，门户检查 UUID 是否已绑定账号。没有则发两条中英双语提示：
   - `[彩虹市] 你还没有网页账户。在聊天栏输入 /account create 密码 创建。`
   - `[Portal] No web account yet. Type /account create <password> to create one.`
2. 玩家执行 `/account create <密码>`：
   - 只允许玩家本人；控制台、命令方块、`execute as` 全部拒绝
   - 校验未注册、密码长度（默认 8–64）、不能与角色名相同、没有尚未完成的验证请求
   - **不立即建号**，生成 15 分钟有效、一次性的待验证记录（UUID + 名字 + 密码哈希）
   - 聊天里回可点击验证链接，例如 `http://<public_url>/verify?token=…`
3. 浏览器打开验证页，显示「游戏角色 Dev 请求创建网页账户」，选择/使用服务器配置的身份验证方式登录。
4. 浏览器拿到的身份 UUID 必须等于发起命令的角色 UUID：
   - 一致 → 落库建号，提示去登录
   - 不一致 → 拒绝；token 可重试但有次数上限（5 次）
5. 玩家用账号名 + 密码在 `/` 登录。

## 4. 改密流程

`/account change <旧密码> <新密码>`：

- 先校验旧密码，再校验新密码强度
- 生成 `CHANGE` 类型的待验证记录，浏览器重新验证身份
- 验证通过才写入新哈希，并 `revokeAll(uuid)` 吊销全部网页会话

密码在聊天栏输入会进入客户端命令历史；服务端不会把命令回显给其他玩家。后续可以考虑增加纯网页改密入口。

## 5. 身份验证 Provider

接口：`com.caihongcity.portal.auth.VerificationProvider`，分两种：

- `PasswordVerificationProvider`：在门户页面填第三方账号密码，当前实现 `YggdrasilProvider`
- `BrowserVerificationProvider`：跳转第三方官方页面登录，当前实现 `MicrosoftProvider`、`YggdrasilConnectProvider`

第三种实现 `YggdrasilConnectProvider` 虽然也走 `browserFlow`，但页面上没有可点的一次性跳转链接，
而是「先申请设备码、再轮询」：`/api/pending` 返回 `deviceFlow=true`，页面调 `/api/device/start` 拿验证码，
按 `interval` 调 `/api/device/poll` 等结果。详见下一节。

### Yggdrasil

- 向 `api_root + /authserver/authenticate` 提交账号密码
- 读取返回的 `selectedProfile.id`，去掉连字符后比对 UUID
- 适用于 LittleSkin、authlib-injector 及所有兼容 Yggdrasil 的登录
- 第三方密码只在内存中转发给认证服务器，不写日志、不落库

```json
"provider": "yggdrasil",
"yggdrasil": {
  "api_root": "https://littleskin.cn/api/yggdrasil",
  "title": "LittleSkin"
}
```

### Yggdrasil Connect（`yggdrasil_connect`，LittleSkin 设备码流）

不接触密码的登录方式，走 OAuth 2.0 设备代码流（RFC 8628）：

1. `/api/device/start?token=…` → 用配置的 `client_id` 向发现文档里的
   `device_authorization_endpoint` 申请设备码，返回 `user_code`、`verification_uri_complete`、`expires_in`、`interval`；
   门户把 `device_code` 存在内存（`DeviceFlowStore`，键是待验证链接的 token）。
2. 玩家在 LittleSkin 官方页面登录、授权，并**选中自己正在玩的角色**（scope 含 `Yggdrasil.PlayerProfiles.Select`）。
3. 页面调 `/api/device/poll?wait=1&token=…` 做长轮询：服务端最多等 20 秒、期间按对方要求的 `interval`（LittleSkin 为 5 秒）打远端，一有结果立刻返回；空闲时浏览器约 3 次/分钟。`authorization_pending` / `slow_down` 一律当作「还在等」；
   `access_denied` 作废待验证记录；`expired_token` 提示刷新页面。
4. 拿到令牌后先验 ID 令牌：公钥只从发现文档的 `jwks_uri` 取（RS256 / PS256 / ES256），
   再校验 `iss`、`aud`（必须等于本站 `client_id`）、`exp` / `nbf`（60 秒容差）。
5. 从 claims 的 `selectedProfile.id`（32 位无连字符）转 UUID，与游戏角色比对；一致才建号/改密。
   没有 `selectedProfile` 时，只有 `availableProfiles` 恰好一个才退而用它。

```json
"provider": "yggdrasil_connect",
"yggdrasil_connect": {
  "client_id": "服主自己注册的 LittleSkin OAuth 应用 ID",
  "title": "LittleSkin",
  "discovery_url": "https://open.littleskin.cn/.well-known/openid-configuration",
  "scopes": "openid Yggdrasil.PlayerProfiles.Select"
}
```

- 每个服主注册自己的应用：LittleSkin 的设备码流有白名单，未开通会返回 `invalid_client`。
- 不需要 `client_secret`，也不提供该配置项；`client_id` 是公开信息。
- access token / ID 令牌验完即弃，不落盘、不写日志。
- 完整操作与排错见 [`PORTAL_YGGDRASIL_CONNECT.md`](PORTAL_YGGDRASIL_CONNECT.md)。

### Microsoft

采用 **Web 应用 + 授权码 + PKCE + client secret + 公网 HTTPS 回调**。桌面启动器（HMCL / PCL2）用的 localhost 回调或设备码属于公共客户端，不适合服务器门户：门户的回调必须落在服务器域名上。

流程：

1. `/api/microsoft/start?token=…` 校验待验证记录，生成一次性 `state` 与 PKCE verifier/challenge，302 到微软授权页。
2. 玩家在微软官方页面登录，微软回调 `https://域名/api/microsoft/callback?code=…&state=…`。
3. 门户用 `code + code_verifier + client_secret` 换 Microsoft token。
4. `user.auth.xboxlive.com` → `xsts.auth.xboxlive.com`（RelyingParty `rp://api.minecraftservices.com/`）→ `api.minecraftservices.com/authentication/login_with_xbox` → `/minecraft/profile`。
5. 用 Minecraft 档案 UUID 与待验证记录里的游戏 UUID 比对；一致才建号/改密。

配置：

```json
"provider": "microsoft",
"public_url": "https://你的域名",
"microsoft": {
  "client_id": "…",
  "client_secret": "…",
  "redirect_uri": "https://你的域名/api/microsoft/callback",
  "tenant": "consumers"
}
```

- `redirect_uri` 省略时用 `public_url + /api/microsoft/callback`。
- `client_secret` 也可由环境变量 `CAIHONG_MICROSOFT_CLIENT_SECRET` 提供，优先级高于配置文件。
- Azure 应用类型选“仅个人 Microsoft 账户”，授权端点用 `consumers`。
- 运行时 scope：`XboxLive.signin offline_access`；不保存 refresh token。
- 每个服主注册自己的 Azure 应用：回调域名不同，且 secret 不能分发给其他服主。
- 完整操作步骤（Azure 注册、配置示例、排错）见 [`MICROSOFT_LOGIN_SETUP.md`](MICROSOFT_LOGIN_SETUP.md)。

判断不出验证方式时**不允许静默降级成无验证注册**，而是直接拒绝 `/account create` 并在启动日志里提示配置。

## 6. 路由

| 路径 | 说明 | 是否要登录 |
| --- | --- | --- |
| `/` `/lobby` | 大厅：模块入口、地图入口、登录按钮 / 当前账号 | 否 |
| `/login?next=` | 登录页：账号密码表单，成功后回跳 `next` | 否 |
| `/verify?token=…` | 注册/改密验证页 | 否（凭一次性 token） |
| `/api/state` | 当前会话、Provider、模块列表 | 否 |
| `/api/login` | 账号名 + 密码登录，下发 `cc_portal` cookie | 否 |
| `/api/logout` | 退出 | 否 |
| `/api/pending?token=` | 查询待验证请求的角色名与类型 | 凭 token |
| `/api/verify` | 提交第三方账号密码完成验证（仅密码型 Provider） | 凭 token |
| `/api/device/start?token=` | 申请 LittleSkin 设备码 | 凭 token，POST |
| `/api/device/poll?token=` | 查询/长轮询设备码授权结果（`wait=1` 最多等 20 秒），成功即完成验证 | 凭 token，POST |
| `/api/microsoft/start?token=` | 发起微软授权跳转 | 凭 token |
| `/api/microsoft/callback` | 微软 OAuth 回调，完成验证 | 凭一次性 state |
| `/map/…` | 地图模块（后续迁入；未装门户时地图仍用 8888） | 由模块决定 |
| `/chat/…` | 聊天室（本模组内置，`com.caihongcity.portal.chat`；永远可打开；`require_login_to_read` 为真时访客只读，为假时访客可以「访客」身份发言） | 由聊天室自己决定 |

地图迁入时，门户还需要把页面里用到的 `/mtr/api/*` 反代到 MTR 自己的 `8888`。

## 7. 给子模块的 API

> 聊天室就是这套 API 的第一个内部使用者：`ChatroomModule` 在门户初始化后调用 `Portal.registerModule("chat", "聊天室", "/chat/", false, handler)`，处理器里用 `Portal.session(exchange)` 取当前登录身份。

```java
// 匿名可访问
Portal.registerModule("map", "彩虹市地图", "/map/", (exchange, session) -> handle(exchange, session));

// requiresLogin 只是大厅上的「需登录」角标：门户不会拦访客，session 仍可能为 null
Portal.registerModule("chat", "聊天室", "/chat/", true, (exchange, session) -> {
    // 模块需要拦截就自己调；未登录时已写好 302 到 /login?next=<原地址>，登录后自动回跳
    if (!Portal.ensureLogin(exchange)) {
        return;
    }
    handle(exchange, Portal.session(exchange));
});

// 当前请求的登录会话
SessionStore.Session session = Portal.session(exchange);

// 登录页地址（next 必须是站内 / 开头路径，Portal.safeNext 会拦 //host）
String url = Portal.loginUrl("/chat/");

// 首页加一个按钮，指向本模组自己的网址（不需要挂在门户前缀下）
Portal.registerLink("tool", "线路图工具", "http://你的域名:8888/", "独立端口的编辑工具");
Portal.registerLink("docs", "帮助文档", "/help/");            // 站内路径也行
```

`registerLink` 的边界：

- 只接受 `http://` / `https://` 绝对地址或站内 `/` 开头路径；`javascript:`、`//host`、相对路径一律拒绝并记 WARN，
  避免把首页变成跳板。
- 同一个 `id` 重复注册时后注册的生效（方便配置覆盖代码注册）。
- 外部地址在大厅里新标签打开（`target="_blank" rel="noopener"`），站内路径走同标签。
- 不经过门户反代、不共享登录态：模组自己的页面如果也要认门户账号，需要它自己校验 `Portal.session(exchange)`。

统一登录态的三个保证：

1. **门户不默认拦截**：`requiresLogin` 只决定大厅角标，访客照常进入模块；要拦的模块自己在处理器开头调
   `Portal.ensureLogin(exchange)`（未登录时它写好 302 并返回 `false`）。这样只读页面、公开页面、部分子路径
   需要登录的模块都能自己定规则；
2. `next` 回跳地址由门户拼好并编码，登录页登录后 `location.href = next`；`Portal.safeNext` 只认站内路径；
3. 所有页面共用一个 Cookie（`cc_portal`，`Path=/`），大厅、登录页、子页面看到的是同一份会话。

## 7.1 大厅与登录页（整页替换）

- 内置页：`lobby.html`（大厅）、`login.html`（登录页），路由 `/`、`/lobby`、`/login`。
- 首启把内置页复制到 `config/caihongcity-portal/pages/`，服主直接改文件即可，**每次请求重读**，改完刷新生效；文件缺失回落 jar 内置页。
- 服务端在 `</head>` 前注入 `<script id="cc-portal-data" type="application/json">`，内容与 `/api/state` 对齐（`loggedIn`/`name`/`modules`/`maps`/`links`/`provider`），自定义页可直接读取，也可以自己 fetch `/api/state`。
- 大厅首页是三组**按钮卡片**：子页面（`modules`，带「需登录 / 无需登录」角标）、地图入口（`maps`）、其他入口（`links`，外部地址带 ↗）。
- 内置页升级：首次写出时把内容哈希记到 `pages/.<文件名>.bundled`；下次启动若当前文件哈希与记录一致（服主没改过），
  自动换成新版；一旦改过就保留并记一行日志。老版本升级上来的目录没有记录文件，用「旧内置页哈希白名单」判定。
- 注入时把 `<`、`>`、`&` 转成 `\u003c` 等，避免页面内容截断脚本标签。
- 每个页面（含自定义页、验证页）都会自动引用 `/portal-api.js`，暴露 `window.CaihongPortal`（见 7.3）；自定义页
  如果自己写了同名脚本标签，服务端不再重复注入。
- **外观**：三张内置页共用一套浅色主题——顶部 280–330px 的头图（`/hero.jpg`），叠一层「上暗下白」的渐变（`rgba(7,15,32,.70)` → 白），正文卡片用负 margin 压在渐变下沿，其余区域纯白。
  头图按 `pages/hero.jpg|jpeg|png|webp` 顺序查找，都没有才用 jar 内置占位图；因此服主只换图、不改页面也能换风格。

## 7.2 样式自定义（`/custom.css`）

内置页之外再开一条「只改样式」的口子，避免为了改一个颜色去整页替换。

- 两份文件、两个路由，按「谁拥有这个页面」划分：
  - `GET /custom.css` → `pages/custom.css`：门户自己的大厅 / 登录 / 验证页（`renderPage`）。
  - `GET /maps.css` → `pages/maps.css`：反代来的 dynmap / squaremap / MTR 页面（`ReverseProxy.rewriteHtml`，本来就缓冲 HTML 改写，多插一个 `<link>` 不增加阻塞）。
- 都**每次请求重读**（`Cache-Control: no-cache`）；文件不在就发 jar 内置模板，首启把两份模板都写进 `pages/`。
- 注入位置：`</head>` 前，排在页面自带 `<style>` 之后 —— 同权重下服主写的覆盖内置样式，不需要 `!important`。
- **按页面归属分文件**：聊天室虽与门户同模块，样式仍单独放 `config/caihongcity-chatroom/custom.css`（路由 `/chat/custom.css`），由聊天室自己发；门户这两份不注入聊天页。
- 页面标识：`<body class="cc-page cc-page-<页面>">`；地图页额外带 `cc-page-map`，聊天室带 `cc-page-chat`。
- 主题变量：内置页把主色、圆角、内容宽度、头图高度与渐隐层都写成 CSS 变量，`custom.css` 里重写 `:root` 即整站换肤。
- 与整页替换的关系：整页替换管结构与内容，`custom.css` 管外观，两者叠加，互不影响。

## 7.3 页面 API（`/portal-api.js`）

自定义大厅页不用自己画按钮，一行就能加：

```html
<script>
  CaihongPortal.addLink({title: '小游戏', url: 'https://example.com', description: '外部页面'});
  CaihongPortal.addLink({title: '聊天室', url: '/chat/'});
</script>
```

| 成员 | 说明 |
| --- | --- |
| `CaihongPortal.data` | 服务端注入的页面状态（与 `/api/state` 同结构，无需请求） |
| `CaihongPortal.state()` | `Promise`，重新拉 `/api/state`（登录人、验证方式、`modules`、`maps`、`links`） |
| `CaihongPortal.links()` | `Promise`，拉 `/api/links` 的按钮列表 |
| `CaihongPortal.addLink({title,url,description,id})` | 生成一个按钮卡片并追加到容器，返回元素；`addButton` 是别名 |
| `CaihongPortal.container()` | 取（必要时创建）按钮容器 `#cc-portal-links` |
| `CaihongPortal.safeUrl(url)` | 判断地址是否会被接受（`http(s)://` 或站内 `/`） |

- 地址规则与服务端 `Portal.registerLink` 一致：`http(s)://` 整链或站内 `/` 路径；`javascript:`、`//host`、
  相对路径一律拒绝（`addLink` 返回 `null` 并在控制台说明），避免自定义页把按钮做成 XSS 入口。
- 外部地址自动 `target="_blank" rel="noopener"`。
- 样式：脚本自带一套最小的 `.cc-portal-links` / `.cc-portal-link` 样式，只在自定义页缺样式时兜底；
  想完全自定义就自己写 CSS 覆盖，不会和内置页的样式冲突。
- 按钮数据仍然走服务端：第三方模组用 `Portal.registerLink(...)` 注册的入口会出现在 `/api/links` 与
  `data.links` 里，自定义页遍历渲染即可。

## 8. 安全措施

- Cookie：`HttpOnly`、`SameSite=Lax`、`Path=/`；`public_url` 为 HTTPS 时追加 `Secure`
- 所有 POST 校验 `Origin` 与 `Host` 一致
- 登录失败按 `IP + 账号名` 限速：`login_max_attempts` 次 / `login_window_seconds` 秒（默认 5 次 / 5 分钟）
- 验证 token：24 字节随机、一次性、`pending_minutes` 分钟、最多 `pending_max_attempts` 次尝试
- 回跳地址 `next` 只接受站内 `/` 开头路径，`//host` 之类协议相对地址一律拒绝
- 响应头：`X-Content-Type-Options: nosniff`、`Referrer-Policy: no-referrer`、`X-Frame-Options: SAMEORIGIN`
- `CommandGuard` 记录顶层命令文本，`/account` 在 `execute` / `function` 下直接拒绝，避免 `execute as` 冒充

## 8.1 首页入口一览（装齐模块与兼容模组时）

| 页面 | 路由 | 来源 |
| --- | --- | --- |
| 大厅 | `/`、`/lobby` | 门户内置 |
| 登录 | `/login` | 门户内置 |
| 身份验证 | `/verify` | 门户内置，链接由游戏内 `/account` 生成 |
| 聊天室 | `/chat/` | 本模组内置，启动时 `Portal.registerModule` 注册 |
| Dynmap | `/dynmap/` | 反代（装了 dynmap 才出现） |
| Squaremap | `/squaremap/` | 反代（装了 squaremap 才出现） |
| MTR 原版 | `/mtr/` | 反代（装了 MTR 且**没装**彩虹市地图才出现） |
| 其他入口 | 由 `registerLink` 或配置 `links` 决定 | 第三方模组 / 服主 |

线路图工具（`8888` 或 OPanel）不在门户里，需要的话用配置 `links` 指过去。

## 9. 当前边界

- 只支持专用服务端；集成服务器 / LAN 不启动网页，也不会注册注册入口
- Microsoft 验证需要服主自己的 Azure 应用（client id / secret / 回调域名）；没配置时该 Provider 不可用
- Yggdrasil 服必须真的用 Yggdrasil 登录（authlib-injector / LittleSkin）；微软服必须 `online-mode=true` 或代理转发正版 UUID。离线模式下游戏 UUID 与验证档案不同，验证会拒绝
- 地图尚未迁入 `/map/`；门户对地图是可选前置，地图现在仍按自己的 8888 页面独立工作
- 聊天室已并入门户（单模组、单端口 8890）：配置与记录文件仍留在 `config/caihongcity-chatroom/`，模块 id 仍为 `caihongcity_portal`
- 会话不落盘，重启后需重新登录
