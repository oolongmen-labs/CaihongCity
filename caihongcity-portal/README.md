# 彩虹市：网页接口（caihongcity-portal）

彩虹市服务端的**网页数据后端**：一个端口、一套账号、一套登录态，对外只提供 `/api/*` 与 `/chat/api/*`，
页面与样式全部由网页端仓库 [`CaihongCity-Website`](https://github.com/oolongmen-labs/CaihongCity-Website) 托管。**仅支持专用服务端**。

门户是地图等模块的**可选前置**：没装门户时，地图仍按自己的 `8888` 页面独立工作；门户不会被写进地图的 `depends`，最多出现在 `recommends`。

- mod id：`caihongcity_portal`
- 默认端口：`8890`
- 配置：`config/caihongcity-portal/config.json`
- 账号：`config/caihongcity-portal/accounts.json`
- 网页登录有效期：默认 30 天，配置 `session_days` 可改；会话落盘 `sessions.json`，重启不掉登录
- 模组内**没有任何 HTML / CSS / 图片**：删干净了，避免两边各一份
- 设计：见 [`../docs/PORTAL_DESIGN.md`](../docs/PORTAL_DESIGN.md)
- 微软正版登录完整操作说明（Azure 注册、配置、排错）：见 [`../docs/MICROSOFT_LOGIN_SETUP.md`](../docs/MICROSOFT_LOGIN_SETUP.md)

## 接口一览

这个模组**只出数据，不出页面**：所有 HTML / CSS / 图片都在网页端仓库
[`CaihongCity-Website`](https://github.com/oolongmen-labs/CaihongCity-Website) 里，由那边的 Node 宿主托管。
直接访问模组端口上的 `/`、`/login`、`/chat/` 会得到 404——这是预期行为。

| 路径 | 说明 |
| --- | --- |
| `/api/state` | 登录态、验证方式、已注册子模块、首页入口、地图前缀 |
| `/api/links` | 首页「其他入口」列表 |
| `/api/login`、`/api/logout` | 账号密码登录 / 登出 |
| `/api/pair` | 用**游戏内登录码**建号或重设密码，成功即发会话并**返回一次性恢复码** `recoveryCode`（`POST {code,password}`） |
| `/api/recover` | 用**恢复码**找回账号：改密 + 吊销全部会话 + 换发新恢复码（`POST {name,code,password}`） |
| `/api/reset` | 用**管理员重置码**改密（`POST {code,password}`）；只对已有账号生效，绝不建号 |
| `/api/sessions` | 当前账号的登录设备列表（需登录；每条含 `id`/`ip`/`ua`/`created`/`seen`/`expiresAt`/`current`） |
| `/api/sessions/revoke` | 退出一台设备（`POST {id}`；当前这台要走 `/api/logout`） |
| `/api/sessions/revoke-others` | 退出除当前以外的全部设备（`POST`，无需参数） |
| `/api/pending`、`/api/verify` | 注册与改密的一次性验证 |
| `/api/device/start`、`/api/device/poll` | LittleSkin 设备码流 |
| `/api/browser/start`、`/api/browser/callback` | LittleSkin 授权码流（`/api/microsoft/*` 为别名） |
| `/chat/api/state`、`/chat/api/messages`、`/chat/api/stream`、`/chat/api/send` | 聊天接口（`/chat/api/stream` 是 SSE） |
| `/dynmap/`、`/squaremap/`、`/mtr/` | 反代到对应后端端口，装了什么才有什么 |

页面侧的路径（`/`、`/login`、`/verify`、`/chat/`、`/custom.css`、`/hero.jpg`、`/portal-api.js` 等）
由网页端提供；两边同源部署时，浏览器只看得到网页端那一层。

## 三种部署形态

登录不是「装了就能用」，两个仓库各管一半：

| 形态 | 现象 | 原因 |
| --- | --- | --- |
| 只有网页端（模组没装） | 页面照常打开；点登录时提示「**没有配置登录功能**」，`/api/*`、`/chat/api/*` 回 `503 no_backend` | 网页端没有任何数据后端 |
| 只有模组（网页端没部署） | 不报错、也不产生效果：`/api/*`、`/chat/api/*` 正常，`/`、`/login`、`/chat/` 一律 404；`/account code` 仍会发码，但没人能提交 | 本模组只出数据、不出页面 |
| 双端齐全 | 登录、发消息、看地图都可用 | 网页端把 `/api/*` 反代到 `8890` |

网页端配了后端但模组没起时，它会回 `503 backend_unreachable`「登录服务没有启动」——和上表第一行的「没有配置登录功能」是两种码，别混。本模组侧零配置也能起：`public_url` 为空只在控制台提一句，不影响任何接口。

## 登录态

- 登录成功后下发 `cc_portal` Cookie（`HttpOnly; SameSite=Lax`，`public_url` 是 `https://` 时再加 `Secure`），所有接口共用这一份会话。
- 需要登录的子模块自己拦：门户**不默认拦截**访客，`Portal.registerModule(..., true, handler)` 的 `true` 只是首页上的「需登录」角标；模块在处理器开头调 `Portal.ensureLogin(exchange)`，未登录返回 302 到 `/login?next=<原地址>`（该路径由网页端提供），登录后自动回跳。
- `public_url` 现在指**网页端的对外地址**，不是模组端口：验证链接、`/caihong chat url` 都用它拼。

## 配置

`config/caihongcity-portal/config.json`，首次启动生成；老版本升级时缺失的新键会自动补写进文件。改完重启生效（页面文件除外）。

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `port` | `8890` | 门户端口 |
| `bind` | `0.0.0.0` | 监听地址 |
| `public_url` | 空 | **网页端的对外地址**（如 `https://mc.example.com`）；HTTPS 时 Cookie 加 `Secure`，验证链接与聊天地址都以它为前缀 |
| `session_days` | `30` | 网页登录有效天数 |
| `pending_minutes` | `15` | `/account` 验证链接有效分钟数 |
| `pending_max_attempts` | `5` | 一条验证链接最多试几次 |
| `login_max_attempts` | `5` | 同一 IP + 账号名在窗口内最多登录失败几次 |
| `login_window_seconds` | `300` | 登录失败计数的窗口长度 |
| `min_password_length` | `8` | 网页账号密码最短长度 |
| `pairing.enabled` | `true` | 游戏内登录码（`/account code` + `/api/pair`）开关；关掉就退回只走第三方验证 |
| `pairing.code_ttl_seconds` | `300` | 登录码有效秒数（60–3600） |
| `pairing.max_attempts` | `3` | 同一 IP 在窗口内最多试错几次登录码 |
| `pairing.window_seconds` | `300` | 登录码试错计数窗口 |
| `pairing.code_secret` | 首启自动生成 | 登录码摘要的 HMAC 密钥（`codes.json` 里只有摘要）；改掉等于作废所有未用的码 |
| `provider` / `yggdrasil` / `yggdrasil_connect` / `microsoft` | — | 身份验证方式，见下 |
| `yggdrasil_connect.flow` | `auto` | `code`（授权码流）/ `device`（设备码流）/ `auto`（有 secret 走 code） |
| `yggdrasil_connect.client_secret` | 空（可用 `CAIHONG_LITTLESKIN_CLIENT_SECRET`） | 授权码流必填；设备码流不要填 |
| `yggdrasil_connect.redirect_uri` | `public_url` + `/api/browser/callback` | 与 LittleSkin 应用登记的回调地址一致 |
| `links` | `[]` | 首页「其他入口」按钮：`[{id,title,url,description}]`，地址只收 `http(s)://` 或站内 `/` 路径 |

## 会话与登录有效期

- 登录后下发 `cc_portal` Cookie，`HttpOnly; SameSite=Lax`（`public_url` 是 `https://` 时再加 `Secure`）。
- 有效期由 `session_days` 决定，**默认 30 天**（1–365，按天）；Cookie 的 `Max-Age` 与服务端的
  `expiresAt` 用同一个值，到期后必须重新登录。
- 会话落盘在 `config/caihongcity-portal/sessions.json`，**服务器重启不掉登录**；文件里只存
  `SHA-256(token)` 与对外的 8 位短 id，**没有任何可直接冒用的 Cookie 值**（旧版本的明文 `token` 行
  在启动时会被就地换成摘要并重写文件）。权限设为仅属主可读写（`600`），不要提交到仓库。
- 改密（`/account change` 验证通过、恢复码找回、管理员重置码改密）都会立刻吊销该账号的全部会话，需要重新登录。
- 设备列表页（`/sessions`，由网页端提供）能看「哪台设备、哪个 IP、最近什么时候活跃、什么时候到期」，并支持退出某一台、
  退出其它所有设备。踢人只能踢自己的会话：接口按「当前登录账号 + 会话短 id」定位，短 id 无法反推 token。

## 命令

```text
/account code                # 领取网页登录码（8 位，5 分钟有效，一次性）
/account recover             # 换发网页恢复码（12 位，长期有效，用一次即换新）
/account reset <玩家名>      # 给已有账号发一次性重置码，权限 2；玩家凭码在网页改密
/account change <旧密码> <新密码>
/account create <密码>       # 老的第三方验证注册路径，配置了登录码后不推荐
/caihong chat url            # 聊天网页地址（/chc chat url 同效）
/caihong chat stats          # 累计条数、在线人数
/caihong chat delete <seq>   # 撤回消息，需权限 2
/caihong chat reload         # 重读聊天配置，需权限 2（history_size 改了要重启）
```

- `/account code` 是**推荐入口**：不需要服主配置任何第三方应用。码只私聊给本人、不进日志、不进聊天记录，
  网页端在登录页「用游戏内登录码」里提交它并设密码；已有账号时提交同一个码就是**重设密码**（旧密码与全部旧会话立即失效）。
- `/account change` 在启用登录码时**直接在游戏内生效**（旧密码正确即可，吊销全部网页会话），不再走浏览器；
  关闭登录码时才回落到老流程：生成 15 分钟有效的一次性浏览器验证链接，验证通过后生效。
- `/account create` 是老的第三方验证注册路径，启用登录码后只作为可选；两者都不需要时可以用 `pairing.enabled=false` 关掉。
- 所有这些命令**只能由玩家本人在自己的聊天栏输入**，共四道检查：
  1. 顶层命令是 `execute` / `function` 就拒绝（`/execute as @p run account code` 在这里挡掉）；
  2. 命令源必须挂着玩家实体（控制台、命令方块、数据包函数都没有）；
  3. 命令源名字必须等于角色名——`execute as` 换实体不换名字，这是独立第二道；
  4. 角色必须挂着真实客户端连接，其它模组造的假玩家（Carpet bot、NPC）不给发码。
  被拒绝时会打一条 WARN 日志（记发起者与角色名，不记码）。

## 找回账号：恢复码与管理员重置码

登录码（`/account code`）只有 5 分钟且一次性，用完就没了；系统另外给每条账号准备了两条**找回**通道：

| 凭据 | 形态 | 有效期 | 谁能拿到 | 能做什么 |
| --- | --- | --- | --- | --- |
| 恢复码 | 12 位 Crockford Base32，显示为 `XXXX-XXXX-XXXX` | 长期（用一次即换新） | 玩家本人：建号/改密/找回成功时在网页**显示一次**，或在游戏内 `/account recover` 私聊给自己 | 在网页「忘记密码」里改密并登录，不建号 |
| 重置码 | 8 位，同登录码格式 | 5 分钟，一次性 | 管理员执行 `/account reset <玩家名>` 得到，转交玩家 | 只能给**已有账号**改密，绝不建号 |

- 两者都只存 `HMAC-SHA256(码, pairing.code_secret)`（恢复码带 `recovery:` 域前缀），文件泄漏也无法反推出码。
- 恢复码的发放时机严格限定在「本人刚刚证明过身份」的四类场合：用登录码建号、用登录码重设口令、用恢复码找回、
  管理员重置码改密——每次覆盖旧码，旧码立即失效。
- 试错限次复用 `pairing.max_attempts` / `pairing.window_seconds`：恢复码按「IP + 账号名」计，重置码按 IP 计。
- 管理员这条路是**离线兜底**：玩家进不了游戏、也没保存恢复码时，管理员只拿到一个 5 分钟的改密权，看不到玩家的新口令。

## 身份验证

**默认推荐**：不用配任何东西。玩家进服敲 `/account code`，网页凭码建号/重设密码（见上方「命令」）。
下面三种是**可选**的第三方验证，`provider` 三选一，保留给想绑外部身份的服主：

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

## 聊天接口（`/chat/api/*`）

聊天接口在 `com.caihongcity.portal.chat` 包里，跟网页接口跑在**同一个端口**（默认 `8890`），没有独立进程、没有第二个监听；聊天页面在网页端仓库。

**两个方向都通，只是都绕开控制台**：游戏里说的话进网页存档，控制台照常显示（不拦截原版聊天）；网页里说的话存档后逐个推给**当时在线**的每名玩家，不进服务器控制台。

| 方向 | 行为 |
| --- | --- |
| 游戏 → 网页 | 玩家聊天实时推给网页，并存进记录文件；控制台/游戏内显示不受影响 |
| 网页 → 游戏 | 存档后逐个 `player.sendMessage("[网页] <名字> 内容")`，只写客户端聊天框。**刻意不用 `broadcast`**——那个会顺手写控制台，网页闲聊不该在日志里刷屏 |
| 网页 → 网页 | 网页之间实时同步（SSE），刷新后从记录文件补历史 |
| 记录 | 只保留最近 `history_size` 条（默认 1000，可配），存在 `config/caihongcity-chatroom/history.jsonl` |

只镜像玩家聊天，**不镜像**进服/退服/死亡这类系统消息，也不镜像控制台 `say`。网页发言按「当时在线」投递：玩家中途上线，看不到自己上线前的网页发言（和游戏内聊天一致）。

身份与发言：

- 身份取门户会话（`Portal.session(exchange)`），登录了显示玩家名 + 头像；未登录显示「访客」且无头像。
- **看历史永远不需要登录**，页面打开就是最近一页。
- `allow_guest_send`（默认 `false`）：关着时只有登录用户可以发言，访客输入框禁用、`POST /api/send` 返回 403「访客发言已关闭，登录后才能发言」；打开后访客以「访客」身份发言，写入记录时 `uuid` 为空。
- 头像获取失败（离线 UUID、皮肤站没这个角色）时退回名字首字方块，不会破图。

### 引用、重复抑制与撤回

主流聊天三件套，都在服务端做，前端只是把它们画出来：

| 能力 | 规则 | 接口/命令 |
| --- | --- | --- |
| 引用 | `POST /api/send` 带 `replyTo`（目标 `seq`）。目标不存在或已撤回时**静默降级为普通消息**，不报错——前端不必先确认历史是否还在 | `/api/send` → 条目带 `replyTo` |
| 重复抑制 | 同一作者 3 秒内发**完全相同**的内容，判为双击/断线重试，返回 400「刚刚已经发过同样的内容」。判断在限流之前，两种原因不会互相顶掉 | `/api/send` |
| 限流 | 同一账号（访客按 IP）`cooldown_ms`（默认 1 秒）内只收一条，返回 400「发得太快了，稍等一下」 | `/api/send` |
| 撤回 | 管理员 `/caihong chat delete <seq>`（`caihong`/`chc` 都可以，需权限 2）：正文清空、保留序号与作者，网页实时收到同 `seq` 的「已撤回」更新，引用它的消息跟着变成「该消息已被撤回」。记录文件里追加 `{"op":"delete","seq":N}` 事件行，不打印正文、不进控制台日志 | `/caihong chat delete 12` |

撤回是**软删除**：`seq` 不复用，`since` 游标不受影响，历史里也不会出现空洞语义（拉到的是一条 `deleted:true` 的空正文条目）。

### 「在线 / 离线 / 游客」标签的颜色

每条消息头部有个小标签，文字只有三种：`在线`、`离线`、`游客`；**底色就是这个人在这页的身份色**，文字黑或白由底色亮度决定。

| 谁 | 底色怎么来 |
| --- | --- |
| 玩家（在线或离线都一样） | 头像**各像素颜色的平均值**（完全透明的像素不参与，空头像/取不到时用一个由 UUID 推出来的稳定色顶着） |
| 游客 | 来源 IPv4 的**后三段**当 RGB，各加 `0x22`（超过 255 钳到 255）：`123.45.67.89 → 45/67/89 → 2D4359 + 222222 = 4F657B`（口径里写的 `4F657A` 是末位算错一格，实际是 `59+22=7B`）。不是 IPv4（IPv6、回环、拿不到地址）时退化成按地址做的稳定色 |
| 文字 | 亮度 `0.299R + 0.587G + 0.114B` 高于 `0x88` 用黑字，否则白字 |

- 头像**由服务端取**：浏览器把 `<img>` 画到 canvas 再读像素会被跨域污染（mc-heads / 皮肤站都不发 CORS），服务端取一次就能缓存、对所有人一致，离线玩家的头像也算得出来。
- 取到的平均值存进 `config/caihongcity-chatroom/tag-colors.json`（UUID → `RRGGBB`），重启不用重新拉；取失败的同一个 UUID 本次进程内不再重试。
- 访客的颜色在**发消息时**按来源 IP 算好写进记录（`tag_color`），以后 IP 变了颜色也不会跟着变。
- `online` 状态不是写死在消息里的：`/chat/api/state` 与 SSE 的 `presence` 事件给当前在线 UUID 列表，网页照这份名单把标签在「在线 / 离线」之间翻面（名单每 2 秒比一次，变了就推）。

### 分页与本地缓存的分工

| 位置 | 负责什么 |
| --- | --- |
| 服务端（本模组） | 只留最近 `history_size` 条；`/chat/api/messages?before=&limit=` 往前翻页并回 `hasEarlier` |
| 网页端（浏览器） | 把见过的消息按 `seq` 存进 `localStorage`（最多 2000 条），**服务端裁掉的旧消息仍在本地**；启动时先画本地缓存，再并服务端最新一页，按 `seq` 有序插入，久未登录再进来顺序也不会乱 |

### 聊天室配置

`config/caihongcity-chatroom/config.json`，首次启动自动生成；`/caihong chat reload` 即时重读（`history_size` 改了要重启）。合并后**不再有** `standalone_port` / `standalone_bind` / `nickname_*`，老配置里残留的这几个键会在启动时被清掉，`require_login_to_read` 反读一次后删除（值取反变成 `allow_guest_send`）。

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `history_size` | `1000` | 保留条数，范围 16–8192；文件里也只留这么多行（旧默认值 1024 会被统一成 1000） |
| `max_length` | `256` | 单条消息最大字符数，超出截断 |
| `cooldown_ms` | `1000` | 同一账号两次发言的最小间隔 |
| `stream_ping_seconds` | `15` | SSE 空闲心跳间隔，防代理掐断长连接 |
| `stream_queue_size` | `128` | 每条 SSE 连接的待发队列长度，溢出丢弃最新 |
| `sse_retry_ms` | `3000` | 浏览器断线后的重连间隔 |
| `allow_guest_send` | `false` | 是否允许未登录访客发言（看历史始终不需要登录） |
| `avatar_source` | `auto` | 头像来源：`auto` / `mojang` / `littleskin` / `off`，`auto` 跟随门户登录方式 |
| `avatar_url` | 空 | 自定义头像模板，用 `{uuid}` 占位，非空时优先 |

老版本升级时，配置里缺的新键会自动补写进文件，不用手动加。

### 记录文件

`config/caihongcity-chatroom/history.jsonl`，一行一条：

```json
{"seq":1,"ts":1796831037975,"kind":"chat","name":"Steve","uuid":"…","text":"你好"}
```

- `kind`：`chat`（游戏内聊天）/ `web`（网页发言，含访客）
- `tag_color`：只有游客有，发消息时按 IP 算出的标签底色（`RRGGBB`）；玩家的颜色按 UUID 现算，不落盘
- `seq` 全局递增，重启接着文件里的最大值继续，网页用 `since` 增量补拉
- 撤回以 `{"op":"delete","seq":N}` 事件行追加，回放时抹掉正文、保留序号
- 超过容量阈值（`history_size + max(64, history_size/8)`）时整体重写，文件回落到最近 `history_size` 条
- 删掉文件等于清空历史，下次启动从 `seq = 1` 重新开始
- 同目录下的 `tag-colors.json` 是头像平均色的缓存（UUID → `RRGGBB`），删了只是下次重新拉头像

### 聊天室网页接口

挂在 `/chat/api` 下：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/state` | 登录状态、在线人数、`onlineUuids`（在线玩家 UUID，标签翻面用）、`maxLength`、`cooldownMs`、`capacity`、`stored`、`latest`、`pageSize`、`allowGuestSend`、`avatarUrl` |
| GET | `/api/messages?limit=60` | 最新一页（`before` 省略为 `0`，等价于「最新一页」） |
| GET | `/api/messages?before=<seq>&limit=60` | 取 `seq` 之前的更早一页；返回 `latest` 与 `hasEarlier` |
| GET | `/api/messages?since=<seq>` | 增量拉新消息（SSE 断开时的兜底） |
| GET | `/api/stream?since=` | SSE 实时推送；连上先给一条 `event: presence`，之后在线名单变化时再推同样的命名事件 |
| POST | `/api/send` | `{"text":"…","replyTo":12}`（`replyTo` 可省），需登录或开 `allow_guest_send`；校验 Origin |

`limit` 夹在 1–200，网页端默认一页 60 条。每条消息都带 `tagColor`（`#RRGGBB`），就是上面那个标签的底色。

### 聊天接口排错

- **网页 404**：页面在网页端仓库；模组端只应有 `/chat/api/*`，`/chat/` 本身就是 404
- **能看不能发**：`allow_guest_send=false` 时需要先登录门户；改完用 `/caihong chat reload`
- **网页里看不到游戏聊天**：确认 `history.jsonl` 有新行；只有玩家正常发言才触发
- **游戏里看不到网页发言**：只有**发言当时在线**的玩家会收到；控制台本来就不会有这类行
- **想清空**：停服后删除 `history.jsonl`
- **老服升级**：`standalone_port`（旧 8891）不再被监听，`ss -ltn` 只应看到门户端口，配置文件里残留的旧键启动时会被清掉

## 控制台汉化（ServerLang）

命令回执改成「key + 中文兜底」：装了 [ServerLang](../docs/SERVERLANG_COMPAT.md) 时注册 `en_us` / `zh_cn`
语言表，控制台跟着 `/serverlang set` 的语言输出；没装就和以前一样显示中文。日志行不参与（ServerLang 只处理
命令输出链）。ServerLang 0.2 换了包名（`com.lamian.serverlang.api`，旧版仍是 `io.github.railwayloverlm.*`），本模组的 `L10n` 同时认两个包名，并优先用 `registerAll` 一次注册整张表；服务端装新版 ServerLang 时还要一起装 Architectury API 9.2.14。细节见 [`docs/SERVERLANG_COMPAT.md`](../docs/SERVERLANG_COMPAT.md) 第 7 节。
新增文案的步骤见 [`docs/SERVERLANG_COMPAT.md`](../docs/SERVERLANG_COMPAT.md) 第 4 节。

## 构建

```bash
./gradlew :caihongcity-portal:build
```

## 变更记录

- 2026-12-27：**聊天消息带身份色标签**（`在线 / 离线 / 游客`）。新增 `TagColors`：玩家底色取**头像各像素颜色的平均值**（跳过透明像素，取不到时用 UUID 推出的稳定色），头像由服务端按 `avatar_url`/`avatar_source` 异步拉取并用 `ImageIO` 当场算，结果缓存在 `config/caihongcity-chatroom/tag-colors.json`；游客底色按**来源 IPv4 后三段各加 `0x22`**（`123.45.67.89 → 4F657B`，超 255 钳位，非 IPv4 退化成地址稳定色），在发消息时算好写进记录的 `tag_color`（IP 以后变了颜色不跟着变）。`remoteIp` 优先取 `X-Forwarded-For` 首段，反代后面拿到的是真实访客地址。`/chat/api/state` 增 `onlineUuids`，SSE 增命名事件 `presence`（连上先推一次，之后每 2 秒比一次名单、变了才推），网页据此把标签在「在线 / 离线」之间翻面；每条消息的 JSON 增 `tagColor`。实测（测试服 8890 + 网页端 3142）：本机 127.0.0.1 → `#222223`、伪造 `X-Forwarded-For: 123.45.67.89` → `#4F657B`、`200.200.200.200` → `#EAEAEA`（黑字），玩家头像用一张左黑右白的 64×64 图 → `#7F7F7F`（白字）并写进 `tag-colors.json`；SSE 连上第一条就是 `event: presence`；网页端标签底色/文字色/翻面全部对上（在线 ↔ 离线切换后计数同步变化）。

- 2026-12-27：**聊天改成双向但都绕开控制台**（此前一直写成「网页发言不回传游戏」，按服主口径纠正）。网页发言存档后逐个 `player.sendMessage("[网页] <名字> 内容")` 给**当时在线**的每名玩家，**刻意不用 `broadcast`**（那会顺手写控制台）；游戏内发言照旧进网页与记录文件，控制台显示不受影响。`history_size` 默认 1024→**1000**，`require_login_to_read` 换成语义更直接的 `allow_guest_send`（默认 `false`，老键反读一次后删除），顺带清掉作废的 `standalone_port` / `standalone_bind` / `nickname_*`。新增 `GET /chat/api/messages?before=<seq>&limit=<n>`（往前翻页）与 `hasEarlier`，`?limit=` 首屏、`?since=` 增量依旧可用；`/chat/api/state` 增 `stored` / `pageSize` / `allowGuestSend`。新增 `/caihong chat reload`（权限 2）即时重读配置——配置改为每次用时读当前实例，不再由构造器捕获，所以 `max_length` / `cooldown_ms` / `allow_guest_send` / 头像不重启也能改。删死代码：`mode` 字段、`sendFromWeb` 四参重载、`ChatWeb`/`ChatService` 里缓存配置的字段。另外补齐 `reload` 文案并修掉 `%d` 占位（语言表统一 `%s`，`delete`/`stats` 的旧文案一并修）。实测（测试服 8890）：游客发言关 → 403 文案正确、开 → 200 且**控制台零命中年消息正文**（`grep -c` 为 0）；`?limit=5` 回 5 条且 `hasEarlier=true`、`?before=5&limit=3` 回 #2–#4；`history_size=30` 起服后 `stored=30`、灌 120 条后仍为 30 条、文件回落到 30 行，改了 `history_size` 的 `/caihong chat reload` 明确提示「改记录上限需重启」；登录态（`空降玩家`）网页发言 200 且 `uuid` 正确。

- 2026-12-27：**新增恢复码与管理员离线重置（P2）+ 会话管理（P3）**。恢复码 12 位、长期有效、每次使用即换新，只在「本人刚证明过身份」时发放（配对码建号/改密、恢复码找回、管理员重置后），接口为 `POST /api/recover {name,code,password}`；新增 `/account recover`（玩家本人重发恢复码）与 `/account reset <玩家名>`（权限 2，发 8 位 5 分钟一次性重置码，玩家走 `POST /api/reset {code,password}` 改密，**不建号**）。`SessionStore` 改为**只存 `SHA-256(token)`** + 对外 8 位短 id，新增 `GET /api/sessions` 与 `POST /api/sessions/revoke`、`/api/sessions/revoke-others`；旧的明文 `sessions.json` 启动时自动迁移。`/api/pair`、`/api/recover`、`/api/reset` 成功都会返回一次性 `recoveryCode`，登录/建号会话记录 IP 与 UA。`/account reset` 的玩家名改用「整行参数」解析——原版 `word()` 只认 `[0-9A-Za-z_-+.]+`，中文名必须加引号，现在 `/account reset 空降玩家` 直接可用。实测（测试服 8890 + 网页端 3142）：`sessions.json` 明文 token 启动后变摘要且登录态保持；控制台 `account reset 空降玩家` 拿到 `6TJB-QCBM`，`/api/reset` 用它改密成功并返回新恢复码，用**登录码**冒充重置码返回 401；`/api/recover` 错码/不存在账号均 401 同文案、12 位码带小写与无横线容错通过、旧码立刻失效；`/api/sessions` 列出 2 台设备、踢掉另一台后该 Cookie 立即 401、踢当前这台被拒并提示用「退出登录」。Chromium + CDP 实测网页端：找回页拿到恢复码展示卡 → 点「我已抄好」进大厅 → 大厅出现「登录设备」按钮 → `/sessions` 显示 `Chrome · Linux（当前这台）` 与 `浏览器 · iOS`，点「退出这台」后剩 1 台。

- 2026-12-27：**聊天接口补齐引用、重复抑制、撤回**（页面在网页端仓库）。`POST /api/send` 接受可选的 `replyTo`，目标不存在或已撤回时静默降级为普通消息；同一作者 3 秒内重复内容判为重发（**重复判断移到限流之前**——窗口 3 秒比冷却 1 秒长，反过来的话同内容重发只会收到「发得太快了」，前端拿不到真实原因）；`/caihong chat delete <seq>` 软删除并广播同 `seq` 的撤回条目。修掉 `ChatWeb.sameOrigin` 只看 `Host` 的老问题：经网页端反代提交时 `Origin` 是网页端地址而 `Host` 是 `127.0.0.1:8890`，之前所有经反代的 `POST /chat/api/send` 都被判成跨站 403；现在按 `Host` / `X-Forwarded-Host` / `public_url` 任一匹配即放行（与门户登录接口同一套规则）。实测（测试服 8890 + 网页端 3142，Chromium 走 CDP 真操作）：反代下发消息 200；同内容连发第二条回「刚刚已经发过同样的内容」、换内容立刻回「发得太快了」；`replyTo:9999` 返回的消息不带 `replyTo`；控制台 `caihong chat delete 1` 后网页上 #1 变「该消息已被撤回」、引用它的 #2 引用块同步变灰。

- 2026-12-27：补「三种部署形态」一节（只有网页端 / 只有模组 / 双端齐全分别是什么现象），并说明 `backend_unreachable` 与 `no_backend` 两种码的区别。本模组代码未改动：`public_url` 为空只影响验证链接前缀，不影响接口。

- 2026-12-26：**新增游戏内登录码（配对码）**，注册不再必须配第三方验证。`/account code` 发 8 位 Crockford Base32 码（默认 5 分钟、一次性、每玩家同时一个），只私聊给本人、不进日志与聊天记录；网页端在登录页「用游戏内登录码」提交 `POST /api/pair {code,password}` 即建号并当场发会话，已有账号时同一动作变为**重设密码**（吊销全部旧会话）。新增 `CodeStore`（`config/caihongcity-portal/codes.json`，只存 HMAC-SHA256(码, `pairing.code_secret`)，40 bit 的码用 HMAC 而不是普通加盐哈希，避免文件泄漏后被离线爆破）；`PortalConfig` 新增 `pairing.{enabled,code_ttl_seconds,max_attempts,window_seconds,code_secret}`，老配置自动补写并生成密钥。`/account change` 在启用登录码时改为游戏内直接生效（不再走浏览器），`/account create` 变成可选路径。**防 execute 冒充**共四道：`execute/function` 包装拒绝、命令源必须有玩家实体、命令源名字必须等于角色名（`execute as` 换实体不换名字）、角色必须有真实客户端连接（挡 FakePlayer）；控制台执行实测被拒。`/api/state` 增加 `pairing.{enabled,codeTtlSeconds}`；`registrationEnabled` 在启用登录码时为真。同源检查增加 `X-Forwarded-Host` 与 `public_url` 候选，修复经网页端反代时 POST 一律 403 的问题。

- 2026-12-12：门户**不再默认拦截**访客进入「需登录」子页面：`requiresLogin` 只作为大厅角标，模块需要拦截时自己调用 `Portal.ensureLogin(exchange)`（302 到 `/login?next=` 的能力保留）。

- 2026-12-12：新增页面 API `/portal-api.js`（`window.CaihongPortal`：`addLink`/`addButton`/`state`/`links`/`container`/`safeUrl`），所有页面（含自定义大厅页）自动引用；新增 `GET /api/links`；自定义页一行就能加按钮。

- 2026-12-12：LittleSkin 登录新增**授权码流**（`flow=code`）：新增 `/api/browser/start`、`/api/browser/callback`（`/api/microsoft/*` 保留为别名）；配置新增 `flow`、`client_secret`、`redirect_uri`、`authorization_endpoint`、`token_endpoint`；`flow=auto` 时有 secret 走授权码流、无 secret 走设备码流；验证页按钮文案改为按 `title` 显示。
- 2026-12-12：设备码流改为**长轮询**（`/api/device/poll?wait=1`，服务端最多等 20 秒），空闲请求量由约 12 次/分钟降到约 3 次/分钟；`DeviceFlowStore` 增加过期清理。会话改为落盘持久化（`sessions.json`），`session_days` 默认 30 天且重启不掉登录。
- 2026-12-12：新增 `provider=yggdrasil_connect`（LittleSkin OAuth 设备码流）：门户不接触密码，ID 令牌按 JWKS 验签后取 `selectedProfile`；验证页新增验证码与自动轮询；配置新增 `yggdrasil_connect` 块（缺键自动补写）。详见 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](../docs/PORTAL_YGGDRASIL_CONNECT.md)。
- 2026-12-12：合并重复的「控制台汉化（ServerLang）」章节，按文档机制把变更记录固定放到文件末尾。

- 2026-12-13：内置页改为**浅色主题 + 顶部头图**：新增 `/hero.jpg` 路由（支持 `pages/hero.*` 覆盖，内置方块风占位图），头图向下渐隐到白色，正文卡片压在渐变下沿；大厅 / 登录 / 验证三页统一配色（白底、`#e3e8f2` 描边、蓝紫渐变按钮、16px 圆角卡片）。门户 README 新增「页面外观与头图」一节。

- 2026-12-13：新增**样式自定义** `config/caihongcity-portal/pages/custom.css`（首启自动生成带注释模板，每次请求重读）：自动挂到门户三页、反代的 dynmap / squaremap / MTR 页面和挂载的聊天室；内置页把颜色/圆角/宽度/头图高度抽成 CSS 变量（`--accent`、`--radius`、`--card-w`、`--hero-h` 等），`<body>` 上加 `cc-page-<页面>` 标识用于分页覆盖。整页替换能力不变，两者可同时使用。

- 2026-12-26：**聊天室并入本模组**。`caihongcity-chatroom` 的 8 个类迁到 `com.caihongcity.portal.chat`，由 `CaihongPortal` 在门户初始化后调用 `ChatroomModule.init()`；`settings.gradle` 去掉 `caihongcity-chatroom`，旧模块目录与 jar 一起删除。结果是一个模组、一个端口（8890）、一个入口：`/chat/` 由 `Portal.registerModule("chat", …)` 注册，身份取门户会话。删掉独立模式的 `StandaloneServer`、`standalone_port` / `standalone_bind` / `nickname_*` 配置读写与 `8891` 监听；配置与 `history.jsonl` 仍留在 `config/caihongcity-chatroom/`，老服数据不动。模组显示名改为「彩虹市：网页门户（含聊天室）」，id 仍是 `caihongcity_portal`。顺带修掉 `/caihong chat stats` 的 `%d` 占位符在控制台不替换（语言表统一用 `%s`），并把 `stats` / `delete.*` 三条文案补进 ServerLang 语言表（共 4 条）。

- 2026-12-26：**模组端去掉网页界面，改名「彩虹市：网页接口」**。删掉 `caihongcity_portal/web/*` 与 `caihongcity_chatroom/web/*`（`lobby.html`、`login.html`、`verify.html`、`custom.css`、`maps.css`、`hero.jpg`、`portal-api.js`、聊天 `index.html`/`custom.css`），以及对应的页面路由、`HtmlInject`、`renderPage`/`dataJson`、`/hero.jpg`、`/custom.css`、`/maps.css`、`/portal-api.js`、聊天页与 `/chat/custom.css`；`PortalConfig` 删掉 `pages.*` 配置项与首启写出内置页的逻辑，`ChatroomConfig` 删掉 `nickname_*`，`ChatWeb` 只保留 `/chat/api/*`。反代改为纯透传（不再往地图页塞 `maps.css` 与 `cc-page-*` 标识）。`public_url` 的含义改成**网页端的对外地址**。现在访问模组端 `/`、`/login`、`/chat/` 一律 404，只留接口与地图反代。
