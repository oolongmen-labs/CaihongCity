# 彩虹市：网页门户（caihongcity-portal）

给地图这类需要网页的模组提供**同一个端口、同一套登录态、同一套账号**，同时**内置聊天室**并承担网页端的数据后端职责。只支持专用服务端。

门户是地图等模块的**可选前置**：没装门户时，地图仍按自己的 `8888` 页面独立工作；门户不会被写进地图的 `depends`，最多出现在 `recommends`。

- mod id：`caihongcity_portal`
- 默认端口：`8890`
- 配置：`config/caihongcity-portal/config.json`
- 账号：`config/caihongcity-portal/accounts.json`
- 网页登录有效期：默认 30 天，配置 `session_days` 可改；会话在内存，重启需重新登录
- 页面：大厅 `/lobby`（`/` 同）/ 登录 `/login` / 聊天室 `/chat/`，前两页可**整页替换**，见下
- 设计：见 [`../docs/PORTAL_DESIGN.md`](../docs/PORTAL_DESIGN.md)
- 微软正版登录完整操作说明（Azure 注册、配置、排错）：见 [`../docs/MICROSOFT_LOGIN_SETUP.md`](../docs/MICROSOFT_LOGIN_SETUP.md)

## 页面一览

装齐模块与兼容模组时，门户里会出现这些页面：

| 页面 | 路由 | 出现条件 |
| --- | --- | --- |
| 大厅（首页） | `/`、`/lobby` | 总是 |
| 登录 | `/login` | 总是 |
| 身份验证 | `/verify` | 总是（链接由游戏内 `/account` 生成） |
| 聊天室 | `/chat/` | 总是（本模组内置） |
| Dynmap | `/dynmap/` | 装了 dynmap |
| Squaremap | `/squaremap/` | 装了 squaremap |
| MTR 原版地图 | `/mtr/` | 装了 MTR 且**没装**彩虹市地图 |
| 其他入口 | 配置 `links` 或 `registerLink` 指定 | 第三方模组或服主自己加 |

大厅首页用按钮卡片列出这些入口：子页面带「需登录 / 无需登录」角标，外部地址带 ↗ 并在新标签打开。
线路图工具（独立端口 `8888` 或 OPanel）不在门户里，想放上首页就写进配置：

```json
"links": [
  { "id": "tool", "title": "线路图工具", "url": "http://你的域名:8888/", "description": "独立端口的编辑工具" }
]
```

其它模组要加按钮，直接调 API（不需要挂门户前缀）：

```java
Portal.registerLink("tool", "线路图工具", "http://你的域名:8888/", "说明文字");
```

只接受 `http(s)://` 绝对地址或站内 `/` 开头路径，其它形式会被拒绝并记 WARN。

## 页面与登录

| 路径 | 页面 | 是否要登录 |
| --- | --- | --- |
| `/` `/lobby` | 大厅：子页面入口、地图入口、登录按钮（已登录则显示账号与退出） | 否 |
| `/login?next=` | 登录页：账号密码表单，登录成功后回到 `next` | 否 |
| `/verify?token=` | 注册/改密验证页 | 凭一次性 token |
| 子模块路径（如 `/chat/`） | 由模块注册时声明是否需要登录 | 视模块 |

- **需要登录时由模块自己拦**：门户**不默认拦截**访客，`Portal.registerModule(..., true, handler)` 的 `true` 只是大厅上的「需登录」角标。模块要拦就在处理器开头调 `if (!Portal.ensureLogin(exchange)) return;`，未登录会被 302 到 `/login?next=<原地址>`，登录成功后自动回到原页面；`next` 只接受站内 `/` 开头路径，防开放重定向。
- **共用登录态**：所有页面同一个 `cc_portal` Cookie，大厅、登录页、子页面看到的都是同一份会话。

### 整页替换（自定义大厅与登录页）

首次启动会把内置页面复制到：

```text
config/caihongcity-portal/pages/lobby.html
config/caihongcity-portal/pages/login.html
```

直接改这两个文件即可，**刷新浏览器就生效**（每次请求重读，不用重启）。想放到别处就把配置里的 `pages.lobby` / `pages.login` 改成相对 `pages/` 的文件名或绝对路径。文件缺失时回落 jar 内置页，不会白屏。

页面能拿到门户状态，两种方式二选一：

```html
<!-- 服务端注入在 <head> 里，直接用，不用再请求一次 -->
<script id="cc-portal-data" type="application/json">{...}</script>
```

```js
// 或者自己请求
const state = await fetch('/api/state').then(r => r.json());
// state.loggedIn / state.name / state.modules[{id,title,path}] / state.maps[{id,title,path}] / state.provider
```

提交登录可以直接 POST `/api/login`（`{name, password}`），成功后 `location.href = next || '/lobby'`。

### 页面外观与头图

三张内置页（大厅 / 登录 / 验证）共用一套浅色主题：**顶部一张头图，向下渐隐到白色**，正文卡片压在渐变下沿，其余区域纯白。

- 头图路由是 `/hero.jpg`（依次尝试 `pages/hero.jpg|jpeg|png|webp`，都没有才用 jar 内置占位图），`Cache-Control: max-age=300`，换图刷新即可。
- **换自己的头图**：把图片放成 `config/caihongcity-portal/pages/hero.jpg`（建议 1600×520 以上的横图，主体偏上，底部会渐隐成白色，不必自己加渐变）。
- 想改布局就按上一节整页替换 `pages/lobby.html` / `pages/login.html` / `pages/verify.html`，`/hero.jpg` 照样能用。

### 只改样式：`custom.css` / `maps.css`（不用整页替换）

不想重写整页、只想改几处外观时，编辑下面两个文件（首次启动会自动写出带注释的模板）：

| 文件 | 路由 | 作用范围 |
| --- | --- | --- |
| `config/caihongcity-portal/pages/custom.css` | `/custom.css` | 只有门户自己的页面：大厅 / 登录 / 验证 |
| `config/caihongcity-portal/pages/maps.css` | `/maps.css` | 只有反代来的地图页：dynmap / squaremap / MTR |

两者都**每次请求重读**，改完刷新浏览器即可，不用重启。分成两份是为了不让门户换肤波及别人的地图页。

**按页面归属各一份，不共用**：聊天室虽然已经并进本模组，样式仍单独放 `config/caihongcity-chatroom/custom.css`（地址 `/chat/custom.css`），由聊天室自己发；门户这两份不会影响它，反之亦然。

**加载顺序**：内置样式 → 对应的样式文件。同权重下你写的赢，不用 `!important`。

先改变量就能换整体风格（模板里都列好了）：

| 变量 | 默认 | 作用 |
| --- | --- | --- |
| `--accent` / `--accent-2` | `#3f7ee8` / `#6f5cf0` | 主色、按钮渐变 |
| `--text` / `--muted` / `--line` | `#1d2533` / `#5f6b7d` / `#e3e8f2` | 正文、次要文字、描边 |
| `--radius` / `--radius-sm` | `16px` / `10px` | 卡片、按钮输入框圆角 |
| `--card-w` | `860px`（登录 480、验证 520） | 内容区宽度 |
| `--hero-h` / `--hero-pos` | `330px`（登录验证 280）/ `center 55%` | 头图高度与裁切位置 |
| `--tile-bg` / `--chip-bg` / `--field-bg` | `#f8faff` / `#f5f7fb` / `#fbfcff` | 入口卡片、角标、输入框底色 |
| `--shadow` / `--hero-scrim` | 见模板 | 卡片阴影、头图那层渐变 |

再往下用选择器精修个别元素。`<body>` 上带页面标识，可以只改某一页：

| 页面 | body class | 常用选择器 | 改哪个文件 |
| --- | --- | --- | --- |
| 大厅 | `cc-page cc-page-lobby` | `.hero h1` 标题、`.card` 卡片、`.tile` 入口卡、`.btn` 按钮、`.badge` 角标 | `custom.css` |
| 登录 | `cc-page cc-page-login` | `input` 输入框、`button` 登录按钮、`.msg` 提示、`code` 命令 | `custom.css` |
| 验证 | `cc-page cc-page-verify` | `.target` 角色信息框、`.code` 验证码大字、`.msbtn` 授权按钮 | `custom.css` |
| 地图页 | `cc-page cc-page-map cc-page-dynmap`（另有 `-squaremap`、`-mtr`） | 地图 DOM 由各插件提供，通常只改 `body` 背景、字体 | `maps.css` |
| 聊天室 | `cc-page cc-page-chat` | `.board` 消息面板、`.msg` 消息气泡、`.av` 头像、`.composer` 输入区 | 聊天室自己的 `custom.css` |

举例：

```css
/* 换主色 + 把卡片做方 */
:root{--accent:#12b886;--accent-2:#1c9bd0;--radius:6px;--shadow:none}

/* 只改大厅：标题拉开字距 */
.cc-page-lobby .hero h1{letter-spacing:10px}

/* 只改地图页（写进 maps.css） */
.cc-page-dynmap body{background:#0b0f16;font-family:"PingFang SC",sans-serif}
```

整页替换和这两个样式文件不冲突：整页替换管结构与内容，样式文件管外观，两者同时生效。

## 配置

`config/caihongcity-portal/config.json`，首次启动生成；老版本升级时缺失的新键会自动补写进文件。改完重启生效（页面文件除外）。

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `port` | `8890` | 门户端口 |
| `bind` | `0.0.0.0` | 监听地址 |
| `public_url` | 空 | 对外地址（HTTPS 时 Cookie 加 `Secure`，也是验证链接前缀） |
| `session_days` | `30` | 网页登录有效天数 |
| `pending_minutes` | `15` | `/account` 验证链接有效分钟数 |
| `pending_max_attempts` | `5` | 一条验证链接最多试几次 |
| `login_max_attempts` | `5` | 同一 IP + 账号名在窗口内最多登录失败几次 |
| `login_window_seconds` | `300` | 登录失败计数的窗口长度 |
| `min_password_length` | `8` | 网页账号密码最短长度 |
| `pages.lobby` | `lobby.html` | 大厅页面文件（相对 `pages/` 或绝对路径） |
| `pages.login` | `login.html` | 登录页面文件（同上） |
| `provider` / `yggdrasil` / `yggdrasil_connect` / `microsoft` | — | 身份验证方式，见下 |
| `yggdrasil_connect.flow` | `auto` | `code`（授权码流）/ `device`（设备码流）/ `auto`（有 secret 走 code） |
| `yggdrasil_connect.client_secret` | 空（可用 `CAIHONG_LITTLESKIN_CLIENT_SECRET`） | 授权码流必填；设备码流不要填 |
| `yggdrasil_connect.redirect_uri` | `public_url` + `/api/browser/callback` | 与 LittleSkin 应用登记的回调地址一致 |
| `links` | `[]` | 首页「其他入口」按钮：`[{id,title,url,description}]`，地址只收 `http(s)://` 或站内 `/` 路径 |

## 会话与登录有效期

- 登录后下发 `cc_portal` Cookie，`HttpOnly; SameSite=Lax`（`public_url` 是 `https://` 时再加 `Secure`）。
- 有效期由 `session_days` 决定，**默认 30 天**（1–365，按天）；Cookie 的 `Max-Age` 与服务端的
  `expiresAt` 用同一个值，到期后必须重新登录。
- 会话落盘在 `config/caihongcity-portal/sessions.json`，**服务器重启不掉登录**；该文件里是明文 token，
  权限设为仅属主可读写（`600`），不要提交到仓库。
- 改密（`/account change` 验证通过）会立刻吊销该账号的全部会话，需要重新登录。

## 命令

```text
/account create <密码>
/account change <旧密码> <新密码>
/caihong chat url            # 聊天网页地址（/chc chat url 同效）
/caihong chat stats          # 累计条数、在线人数
/caihong chat delete <seq>   # 撤回消息，需权限 2
```

两条命令都会生成 15 分钟有效的一次性浏览器验证链接；验证通过后操作才生效。
只能由玩家本人在聊天栏输入，控制台、命令方块、`execute as` 一律拒绝。

## 身份验证

`provider` 三选一：

- `yggdrasil`：LittleSkin / authlib-injector / 其他兼容 Yggdrasil 的登录（**门户代填密码**）
- `yggdrasil_connect`：LittleSkin 的 OAuth 登录（**授权码流**或设备码流），**门户完全不接触密码**，2FA 账号也能用
- `microsoft`：微软正版账号登录

### Yggdrasil

```json
"provider": "yggdrasil",
"yggdrasil": {
  "api_root": "https://littleskin.cn/api/yggdrasil",
  "title": "LittleSkin"
}
```

### LittleSkin 登录（`yggdrasil_connect`）

两种标准流程，靠 `flow` 选：

- `code`：**授权码流**。门户把浏览器跳到 `littleskin.cn/oauth/authorize`，玩家在官方页登录并**选角色**，
  回调带 `code` 回来，门户用 `client_id` + `client_secret` 换令牌。需要 LittleSkin 应用里登记回调 URL。
- `device`：**设备码流**（RFC 8628）。玩家拿到 8 位验证码，自己在任意设备上输码授权，只需要 `client_id`。
- `auto`（默认）：填了 `client_secret` 走 `code`，没填走 `device`。

```json
{
  "public_url": "http://你的服务器地址:8890",
  "provider": "yggdrasil_connect",
  "yggdrasil_connect": {
    "flow": "code",
    "client_id": "你的 LittleSkin OAuth 应用 ID",
    "client_secret": "对应的客户端 Secret",
    "redirect_uri": "http://你的服务器地址:8890/api/browser/callback",
    "title": "LittleSkin",
    "discovery_url": "https://open.littleskin.cn/.well-known/openid-configuration",
    "scopes": "openid Yggdrasil.PlayerProfiles.Select"
  }
}
```

- `redirect_uri` 必须与 LittleSkin 应用里登记的回调 URL **一字不差**；不填时按 `public_url` + `/api/browser/callback` 推导。
- `client_secret` 建议改用环境变量 `CAIHONG_LITTLESKIN_CLIENT_SECRET`，不进配置文件与备份。
- `client_id` 为空表示这种登录方式不可用，日志会显示「验证方式 LittleSkin（不可用）」。
- 授权页与令牌端点默认取 `https://littleskin.cn/oauth/authorize` 与 `https://littleskin.cn/oauth/token`
  （`open.littleskin.cn` 的发现文档没有授权页）；需要时可改 `authorization_endpoint` / `token_endpoint`。
- 注册步骤、回调地址、预期效果、安全边界、排错与自测命令：见 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](../docs/PORTAL_YGGDRASIL_CONNECT.md)。

### Microsoft 正版登录

门户走 **Web 应用 + 授权码 + PKCE + client secret + 公网 HTTPS 回调**。每个服主需要自己注册一个 Azure 应用；`client_secret` 不能随模组分发，也不能提交到仓库。

#### 1. 注册 Azure 应用（免费）

1. 打开 <https://portal.azure.com> → **Microsoft Entra ID** → **应用注册** → **新注册**。
2. 名称随意，例如 `CaihongCity Portal`。
3. 受支持的账户类型选 **仅个人 Microsoft 账户**（对应 `tenant=consumers`）。
4. 重定向 URI 选平台 **Web**，填：

   ```text
   https://你的域名/api/microsoft/callback
   ```

   必须和配置里的 `redirect_uri` 完全一致（协议、域名、端口、路径、结尾斜杠都算）。本机测试可填：

   ```text
   http://localhost:8890/api/microsoft/callback
   ```

5. 注册后记下 **应用程序(客户端) ID**，这就是 `client_id`。
6. 进入 **证书和密码** → **新客户端密码**，复制“值”（不是“密码 ID”），这就是 `client_secret`。离开页面后值不再显示。

不需要额外添加 Microsoft Graph 权限；登录时请求的是 `XboxLive.signin offline_access`。

#### 2. 填写门户配置

`config/caihongcity-portal/config.json`：

```json
{
  "port": 8890,
  "bind": "0.0.0.0",
  "public_url": "https://你的域名",
  "session_days": 30,
  "pending_minutes": 15,
  "min_password_length": 8,
  "provider": "microsoft",
  "yggdrasil": {
    "api_root": "https://littleskin.cn/api/yggdrasil",
    "title": "LittleSkin"
  },
  "microsoft": {
    "client_id": "你的应用程序(客户端) ID",
    "client_secret": "你的客户端密码值",
    "redirect_uri": "https://你的域名/api/microsoft/callback",
    "tenant": "consumers"
  }
}
```

- `public_url` 必须是玩家浏览器能访问的 **HTTPS** 地址；它决定门户生成的验证链接。
- `redirect_uri` 可省略，省略时自动用 `public_url + /api/microsoft/callback`；生产环境建议显式写上，便于核对。
- `tenant` 个人账号固定 `consumers`。
- 不想把 secret 写进文件时，可留空 `client_secret`，改用环境变量（会覆盖配置文件）：

  ```bash
  export CAIHONG_MICROSOFT_CLIENT_SECRET='你的客户端密码值'
  ```

#### 3. 服务端前提

- `online-mode=true`，或代理已经把正版 UUID 转发给服务端；离线模式 UUID 与 Mojang UUID 不同，验证一定失败。
- 服务端能出网访问：
  - `login.microsoftonline.com`
  - `user.auth.xboxlive.com`
  - `xsts.auth.xboxlive.com`
  - `api.minecraftservices.com`
- 玩家拥有 Minecraft Java 正版，且微软账号下已创建 Minecraft 档案。

#### 4. 重启并验证

重启服务器后，日志应出现：

```text
彩虹市：网页门户已加载，配置 ...，端口 8890，验证方式 Microsoft（可用）
```

游戏内执行 `/account create <密码>`，打开聊天里的链接，应看到 **使用 Microsoft 账号登录**；跳转微软官方页面登录后回到门户，显示验证成功即建号完成。

#### 常见错误

| 现象 | 原因 |
| --- | --- |
| `AADSTS50011` / 回调地址不一致 | Azure 的重定向 URI 与 `redirect_uri` 不完全一致 |
| `invalid_client` | `client_id` 或 `client_secret` 错，或 secret 已过期 |
| `invalid_grant` | 授权码过期/重复使用，重新点登录即可 |
| `XErr 2148916233` | 微软账号还没有 Xbox 档案，先用官方启动器登录一次 Minecraft |
| `XErr 2148916238` | 未成年账号需要家长在 Microsoft 家庭组批准 |
| “没有 Minecraft Java 版” | 该微软账号没有 Java 版授权/档案 |
| “验证的微软账号与游戏角色不匹配” | 登录的微软账号不是这个游戏角色对应的正版账号，或服务器不是正版 UUID |

安全边界：门户不接触微软密码，不保存微软 access token / refresh token；只保留验证结果与 Minecraft UUID。`client_secret` 只放服务端配置或环境变量，不写日志、不进 jar。

## 聊天室（内置子页面 `/chat/`）

聊天室在合并后成为门户的一部分：包 `com.caihongcity.portal.chat`，跟着门户跑在**同一个端口**（默认 `8890`），没有独立进程、没有第二个监听。`fabric.mod.json` 里也不再声明 `caihongcity_chatroom`。

**单向**：游戏里玩家说的话会同步到网页；网页里说的话只在网页里。

| 方向 | 行为 |
| --- | --- |
| 游戏 → 网页 | 玩家聊天实时推给网页，并存进记录文件 |
| 网页 → 游戏 | **不回传**。网页发言不广播到游戏，也不写服务端日志，避免控制台被刷屏 |
| 网页 → 网页 | 网页之间实时同步（SSE），刷新后从记录文件补历史 |
| 记录 | 只保留最近 1024 条，存在 `config/caihongcity-chatroom/history.jsonl` |

只镜像玩家聊天，**不镜像**进服/退服/死亡这类系统消息，也不镜像控制台 `say`。

身份与发言：

- 身份取门户会话（`Portal.session(exchange)`），登录了显示玩家名 + 头像；未登录显示「访客」且无头像。
- `require_login_to_read=true`（默认）：页面照开、记录照看，访客只读，`/api/send` 返回 403「当前为只读模式，登录后才能发言」，输入框禁用。
- `require_login_to_read=false`：访客可以「访客」身份发言。
- 头像获取失败（离线 UUID、皮肤站没这个角色）时退回名字首字方块，不会破图。
- 想对游戏里说话，请回游戏里说——网页是旁听席，不是麦克风。

### 聊天室配置

`config/caihongcity-chatroom/config.json`，首次启动自动生成；改完重启生效。合并后**不再有** `standalone_port` / `standalone_bind` / `nickname_*`（老配置里留着也不影响，只是不再读写）。

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `history_size` | `1024` | 保留条数，范围 16–8192；文件里也只有这么多行 |
| `max_length` | `256` | 单条消息最大字符数，超出截断 |
| `cooldown_ms` | `1000` | 同一账号两次发言的最小间隔 |
| `stream_ping_seconds` | `15` | SSE 空闲心跳间隔，防代理掐断长连接 |
| `stream_queue_size` | `128` | 每条 SSE 连接的待发队列长度，溢出丢弃最新 |
| `sse_retry_ms` | `3000` | 浏览器断线后的重连间隔 |
| `require_login_to_read` | `true` | 是否强制登录才能发言（页面不跳转、不拦截） |
| `avatar_source` | `auto` | 头像来源：`auto` / `mojang` / `littleskin` / `off`，`auto` 跟随门户登录方式 |
| `avatar_url` | 空 | 自定义头像模板，用 `{uuid}` 占位，非空时优先 |

老版本升级时，配置里缺的新键会自动补写进文件，不用手动加。

### 记录文件

`config/caihongcity-chatroom/history.jsonl`，一行一条：

```json
{"seq":1,"ts":1796831037975,"kind":"chat","name":"Steve","uuid":"…","text":"你好"}
```

- `kind`：`chat`（游戏内聊天）/ `web`（网页发言）
- `seq` 全局递增，重启接着文件里的最大值继续，网页用 `since` 增量补拉
- 撤回以 `{"op":"delete","seq":N}` 事件行追加，回放时抹掉正文、保留序号
- 追加到超过 `history_size` 时整体重写，文件里始终只有最近 N 条
- 删掉文件等于清空历史，下次启动从 `seq = 1` 重新开始

### 聊天室网页接口

挂在 `/chat` 下：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/` | 聊天页 |
| GET | `/api/state` | 登录状态、在线人数、上限、最新 `seq` |
| GET | `/api/messages?since=` | 增量拉历史 |
| GET | `/api/stream?since=` | SSE 实时推送 |
| POST | `/api/send` | `{"text":"…"}`，需登录；校验 Origin |
| GET | `/custom.css` | 聊天室样式（读 `config/caihongcity-chatroom/custom.css`） |

### 聊天室样式

```text
config/caihongcity-chatroom/custom.css
```

- 路由 `/chat/custom.css`，首访自动写出带注释模板，之后每次请求重读。
- `<body>` 带 `cc-page cc-page-chat` 标识；门户自己的页面改 `config/caihongcity-portal/pages/custom.css`，两边互不影响。
- 可调变量：`--bg`、`--panel`、`--panel-2`、`--line`、`--text`、`--muted`、`--accent`、`--accent-2`、`--radius`、`--board-bg`、`--av-bg`、`--composer-bg`、`--input-bg`、`--input-text`、`--glow`。

### 聊天室排错

- **网页 404**：看启动日志有没有 `门户已注册子模块 chat → /chat/`，再看 `/api/state` 的 `modules` 里有没有 `chat`
- **能看不能发**：`require_login_to_read=true` 时需要先登录门户
- **网页里看不到游戏聊天**：确认 `history.jsonl` 有新行；只有玩家正常发言才触发
- **想清空**：停服后删除 `history.jsonl`
- **老服升级**：`config/caihongcity-chatroom/config.json` 里的 `standalone_port`（旧 8891）不再被监听，`ss -ltn` 只应看到门户端口

## 控制台汉化（ServerLang）

命令回执改成「key + 中文兜底」：装了 [ServerLang](../docs/SERVERLANG_COMPAT.md) 时注册 `en_us` / `zh_cn`
语言表，控制台跟着 `/serverlang set` 的语言输出；没装就和以前一样显示中文。日志行不参与（ServerLang 只处理
命令输出链）。ServerLang 0.2 换了包名（`com.lamian.serverlang.api`，旧版仍是 `io.github.railwayloverlm.*`），本模组的 `L10n` 同时认两个包名，并优先用 `registerAll` 一次注册整张表；服务端装新版 ServerLang 时还要一起装 Architectury API 9.2.14。细节见 [`docs/SERVERLANG_COMPAT.md`](../docs/SERVERLANG_COMPAT.md) 第 7 节。
新增文案的步骤见 [`docs/SERVERLANG_COMPAT.md`](../docs/SERVERLANG_COMPAT.md) 第 4 节。

## 构建

```bash
./gradlew :caihongcity-portal:build
```

## 自定义页面

`config/caihongcity-portal/pages/lobby.html`、`login.html` 可以整页替换，每次请求重读、改完刷新生效。自定义页
自动获得 `/portal-api.js`，不用自己写按钮 HTML：

```html
<script>
  CaihongPortal.addLink({title: '小游戏', url: 'https://example.com', description: '外部页面'});
  CaihongPortal.addLink({title: '聊天室', url: '/chat/'});
  CaihongPortal.state().then(s => console.log(s.loggedIn, s.modules));
</script>
```

- 地址只收 `http(s)://` 或站内 `/` 路径，其他（`javascript:`、`//host`、相对路径）会被拒绝。
- 其他接口：`CaihongPortal.data`（服务端注入的状态）、`.links()`、`.container()`、`.safeUrl()`。
- 服务端接口 `GET /api/links` 返回同样的按钮列表，配合 `Portal.registerLink(...)` 给第三方模组用。
- 细节：见 [`docs/PORTAL_DESIGN.md`](../docs/PORTAL_DESIGN.md) 7.3。

## 变更记录

- 2026-12-12：门户**不再默认拦截**访客进入「需登录」子页面：`requiresLogin` 只作为大厅角标，模块需要拦截时自己调用 `Portal.ensureLogin(exchange)`（302 到 `/login?next=` 的能力保留）。

- 2026-12-12：新增页面 API `/portal-api.js`（`window.CaihongPortal`：`addLink`/`addButton`/`state`/`links`/`container`/`safeUrl`），所有页面（含自定义大厅页）自动引用；新增 `GET /api/links`；自定义页一行就能加按钮。

- 2026-12-12：LittleSkin 登录新增**授权码流**（`flow=code`）：新增 `/api/browser/start`、`/api/browser/callback`（`/api/microsoft/*` 保留为别名）；配置新增 `flow`、`client_secret`、`redirect_uri`、`authorization_endpoint`、`token_endpoint`；`flow=auto` 时有 secret 走授权码流、无 secret 走设备码流；验证页按钮文案改为按 `title` 显示。
- 2026-12-12：设备码流改为**长轮询**（`/api/device/poll?wait=1`，服务端最多等 20 秒），空闲请求量由约 12 次/分钟降到约 3 次/分钟；`DeviceFlowStore` 增加过期清理。会话改为落盘持久化（`sessions.json`），`session_days` 默认 30 天且重启不掉登录。
- 2026-12-12：新增 `provider=yggdrasil_connect`（LittleSkin OAuth 设备码流）：门户不接触密码，ID 令牌按 JWKS 验签后取 `selectedProfile`；验证页新增验证码与自动轮询；配置新增 `yggdrasil_connect` 块（缺键自动补写）。详见 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](../docs/PORTAL_YGGDRASIL_CONNECT.md)。
- 2026-12-12：合并重复的「控制台汉化（ServerLang）」章节，按文档机制把变更记录固定放到文件末尾。

- 2026-12-13：内置页改为**浅色主题 + 顶部头图**：新增 `/hero.jpg` 路由（支持 `pages/hero.*` 覆盖，内置方块风占位图），头图向下渐隐到白色，正文卡片压在渐变下沿；大厅 / 登录 / 验证三页统一配色（白底、`#e3e8f2` 描边、蓝紫渐变按钮、16px 圆角卡片）。门户 README 新增「页面外观与头图」一节。

- 2026-12-13：新增**样式自定义** `config/caihongcity-portal/pages/custom.css`（首启自动生成带注释模板，每次请求重读）：自动挂到门户三页、反代的 dynmap / squaremap / MTR 页面和挂载的聊天室；内置页把颜色/圆角/宽度/头图高度抽成 CSS 变量（`--accent`、`--radius`、`--card-w`、`--hero-h` 等），`<body>` 上加 `cc-page-<页面>` 标识用于分页覆盖。整页替换能力不变，两者可同时使用。

- 2026-12-26：**聊天室并入本模组**。`caihongcity-chatroom` 的 8 个类迁到 `com.caihongcity.portal.chat`，由 `CaihongPortal` 在门户初始化后调用 `ChatroomModule.init()`；`settings.gradle` 去掉 `caihongcity-chatroom`，旧模块目录与 jar 一起删除。结果是一个模组、一个端口（8890）、一个入口：`/chat/` 由 `Portal.registerModule("chat", …)` 注册，身份取门户会话。删掉独立模式的 `StandaloneServer`、`standalone_port` / `standalone_bind` / `nickname_*` 配置读写与 `8891` 监听；配置与 `history.jsonl` 仍留在 `config/caihongcity-chatroom/`，老服数据不动。模组显示名改为「彩虹市：网页门户（含聊天室）」，id 仍是 `caihongcity_portal`。顺带修掉 `/caihong chat stats` 的 `%d` 占位符在控制台不替换（语言表统一用 `%s`），并把 `stats` / `delete.*` 三条文案补进 ServerLang 语言表（共 4 条）。
