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

**默认路径：游戏内登录码（配对码），服主零配置。**

1. 玩家进服，门户检查 UUID 是否已绑定账号。没有则提示 `/account code`（中英双语，可点击填入）。
2. 玩家执行 `/account code`：只接受本人、专用服务端、`pairing.enabled=true`；
   `CodeStore` 生成 8 位 Crockford Base32 码（默认 300 秒、一次性、每玩家同时一个，再发作废旧码），
   只私聊给本人（不广播、不进日志、不进聊天记录），并记一条「谁领了码」的日志（不含码）。
3. 网页登录页选「用游戏内登录码」，输入码 + 两次密码 → `POST /api/pair {code,password}`。
4. 服务端校验码（HMAC 摘要比对、未过期、未用过）→ 建号（`verified_via=pairing`）→ 当场下发会话 Cookie。
   码绑定发起命令的 UUID，**网页侧无法指定「我要注册成谁」**，因此不存在越权注册他人身份。
5. 已有账号的人提交新码就是**重设密码**：换哈希 + `revokeAll(uuid)`，然后发新会话。

**可选路径：第三方验证（老的 `/account create <密码>`）**

1. 玩家执行 `/account create <密码>`：只允许本人；校验未注册、密码长度（8–64）、不能与角色名相同、没有未完成的验证请求
2. **不立即建号**，生成 15 分钟有效、一次性的待验证记录（UUID + 名字 + 密码哈希）
3. 聊天里回可点击验证链接 `http://<public_url>/verify?token=…`；浏览器用服务器配置的身份验证方式登录
4. 浏览器身份 UUID 必须等于发起命令的角色 UUID：一致才落库，不一致拒绝（token 可重试，上限 5 次）
5. 玩家用账号名 + 密码在 `/login` 登录

两条路径可以并存；`pairing.enabled=false` 时只剩第三方验证那条。

## 4. 改密流程

`/account change <旧密码> <新密码>`：

- 先校验旧密码，再校验新密码强度
- **启用登录码时**：直接写新哈希、`revokeAll(uuid)`、作废该玩家未用的码——信任根是「能进服、能在自己聊天栏敲命令」，不必再开浏览器
- **关闭登录码时**：生成 `CHANGE` 待验证记录，浏览器重新验证身份，通过后才写哈希并吊销会话

密码在聊天栏输入会进入客户端命令历史；服务端不会把命令回显给其他玩家。
忘记密码不必改密：直接 `/account code` 领码，在网页上提交同一个码就是重设。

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

模组只认接口与反代两类路径，其余一律 `404 not found`：

| 路径 | 用途 | 鉴权 |
| --- | --- | --- |
| `/api/state` | 登录态、Provider、已注册子模块、首页入口、地图前缀 | 否 |
| `/api/links` | 首页「其他入口」 | 否 |
| `/api/login` | 账号密码登录 | 否（限流 + 失败计数） |
| `/api/pair` | 游戏内登录码建号 / 重设密码，成功即发会话 | 凭码（按 IP 限错） |
| `/api/logout` | 退出 | 凭 Cookie |
| `/api/pending?token=` | 查询待验证请求 | 凭 token |
| `/api/verify` | 提交第三方账号密码完成验证（仅密码型 Provider） | 凭 token |
| `/api/device/start?token=` / `/api/device/poll?token=` | LittleSkin 设备码流（`wait=1` 长轮询 20 秒） | 凭 token |
| `/api/browser/start?token=` / `/api/browser/callback` | LittleSkin 授权码流（`/api/microsoft/*` 为别名） | 凭 token / state |
| `/chat/api/state`、`/chat/api/messages`、`/chat/api/stream`、`/chat/api/send` | 聊天接口，`stream` 是 SSE | 读：否（`require_login_to_read` 时只读）；写：需登录 |
| `/dynmap/`、`/squaremap/`、`/mtr/` | 反代到后端端口，纯透传（只改写 `<base>` 与绝对路径，不再注入样式） | 否 |

页面路径（`/`、`/lobby`、`/login`、`/verify`、`/chat/`、`/custom.css`、`/maps.css`、`/hero.jpg`、`/portal-api.js`）都在网页端；
两边同源部署时，浏览器只会看到网页端那一层，接口由网页端反代回来。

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

## 7.1 页面与样式（已迁出模组）

整页替换（`pages/lobby.html`、`pages/login.html`、`pages/verify.html`）、两份样式（`custom.css` / `maps.css`）、
头图 `hero.*` 与页面 API `/portal-api.js` 全部归网页端仓库：那边的 Node 宿主按门户路径发页面，并把接口反代回本模组。
模组只保留 `Portal.registerModule` / `registerLink` / `session` / `ensureLogin` 这些**给代码用**的接口，
`/api/state` 里的 `modules` / `links` / `maps` 字段喂给网页端渲染入口。

## 8. 安全措施

- Cookie：`HttpOnly`、`SameSite=Lax`、`Path=/`；`public_url` 为 HTTPS 时追加 `Secure`
- 所有 POST 校验 `Origin`：与 `Host`、`X-Forwarded-Host`（网页端反代会给）或 `public_url` 的主机名之一一致才放行
- 登录失败按 `IP + 账号名` 限速：`login_max_attempts` 次 / `login_window_seconds` 秒（默认 5 次 / 5 分钟）
- 验证 token：24 字节随机、一次性、`pending_minutes` 分钟、最多 `pending_max_attempts` 次尝试
- 回跳地址 `next` 只接受站内 `/` 开头路径，`//host` 之类协议相对地址一律拒绝
- 响应头：`X-Content-Type-Options: nosniff`、`Referrer-Policy: no-referrer`、`X-Frame-Options: SAMEORIGIN`
- 登录码：8 位（40 bit）、`pairing.code_ttl_seconds` 秒、一次性；文件里只存 **HMAC-SHA256(码, `pairing.code_secret`)**（40 bit 不能只加盐哈希，否则文件泄漏可离线爆破；密钥不在同一个文件里）；同一 IP 每 `pairing.max_attempts` 次错码即锁 `pairing.window_seconds`
- `/account` 四道防冒充：`CommandGuard` 拒绝 `execute` / `function` 包裹（含 `execute as`）→ 命令源必须有玩家实体 → 命令源名字必须等于角色名 → 角色必须有真实客户端连接（挡 FakePlayer），每次拒绝都打 WARN（记发起者与角色名，不记码）

## 8.1 首页入口一览（装齐模块与兼容模组时）

| 页面 | 路由 | 来源 |
| --- | --- | --- |
| 大厅 | `/`、`/lobby` | 网页端仓库 |
| 登录 | `/login` | 网页端仓库 |
| 身份验证 | `/verify` | 网页端仓库，链接由游戏内 `/account` 生成 |
| 聊天室 | `/chat/` | 网页端页面；接口 `/chat/api/*` 由本模组提供 |
| Dynmap | `/dynmap/` | 反代（装了 dynmap 才出现） |
| Squaremap | `/squaremap/` | 反代（装了 squaremap 才出现） |
| MTR 原版 | `/mtr/` | 反代（装了 MTR 且**没装**彩虹市地图才出现） |
| 其他入口 | 由 `registerLink` 或配置 `links` 决定 | 第三方模组 / 服主 |

线路图工具（`8888` 或 OPanel）不在门户里，需要的话用配置 `links` 指过去。

## 9. 当前边界

- 只支持专用服务端；集成服务器 / LAN 不启动网页，也不会注册注册入口
- 登录码记录在 `config/caihongcity-portal/codes.json`（只存摘要），重启后 5 分钟内仍有效；不再使用时可直接删文件
- Microsoft 验证需要服主自己的 Azure 应用（client id / secret / 回调域名）；没配置时该 Provider 不可用
- Yggdrasil 服必须真的用 Yggdrasil 登录（authlib-injector / LittleSkin）；微软服必须 `online-mode=true` 或代理转发正版 UUID。离线模式下游戏 UUID 与验证档案不同，验证会拒绝
- 地图尚未迁入 `/map/`；门户对地图是可选前置，地图现在仍按自己的 8888 页面独立工作
- 聊天室已并入门户（单模组、单端口 8890）：配置与记录文件仍留在 `config/caihongcity-chatroom/`，模块 id 仍为 `caihongcity_portal`
- 模组端**不再托管任何页面**：`public_url` 指网页端对外地址；页面缺失时模组只回 404，不会兜底
- 数据同步暂不做：网页端仍是「拉」模式（`/api/state`、`/chat/api/messages`、SSE），模组不主动推送
- 会话不落盘，重启后需重新登录
