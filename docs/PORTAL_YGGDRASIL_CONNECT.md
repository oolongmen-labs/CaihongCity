# LittleSkin 登录（`provider=yggdrasil_connect`）

门户的第三种身份验证方式：走 LittleSkin 的 **OAuth 2.0 / Yggdrasil Connect**。玩家的密码只输入在
LittleSkin 官方页面，**门户完全不接触密码**；门户拿到的是 LittleSkin 签发的 ID 令牌，里面的
`selectedProfile` 就是玩家在授权页挑的那个角色，门户拿它的 UUID 和游戏角色比对。

同一套配置支持两种标准流程，`flow` 决定用哪种：

| `flow` | 流程 | 服主要准备 | 玩家看到 |
| --- | --- | --- | --- |
| `code` | 授权码流（标准 OAuth2，有回调地址） | `client_id` + `client_secret` + 在 LittleSkin 应用里登记回调 URL | 点按钮跳到 LittleSkin，登录并选角色，自动跳回门户 |
| `device` | 设备码流（RFC 8628） | 只要 `client_id`（应用还需申请设备码流白名单） | 门户给一个 8 位验证码，自己在任意设备上打开 LittleSkin 输码 |
| `auto`（默认） | 填了 `client_secret` 就用 `code`，否则用 `device` | 同上 | 同上 |

| | `yggdrasil`（密码代填） | `yggdrasil_connect`（本文） | `microsoft` |
| --- | --- | --- | --- |
| 门户是否接触密码 | 是（表单 → 转发 `/authserver/authenticate`） | **否** | 否 |
| 玩家开 2FA 能否用 | 不能 | **能** | 能 |
| 服主要准备什么 | `api_root` | **自己注册的 OAuth 应用**（`client_id`，授权码流另需 secret 与回调地址） | Azure 应用 + secret |
| 角色选择 | 取登录返回的 `selectedProfile`（可能不是正在玩的角色） | **玩家在授权页自己选** | 固定为该账号档案 |

## 1. 服主侧准备：注册 OAuth 应用

1. 用服主自己的 LittleSkin 账号登录 <https://littleskin.cn>，进入**高级功能 → OAuth2 应用 → 创建应用**。
   - 应用名随意，例如 `彩虹市门户`。
   - 记下页面上的 **客户端 ID**（一小串数字，例如 `1466`）与 **客户端 Secret**。
2. 填**回调 URL**。授权码流会严格比对这一项，必须与门户配置里的 `redirect_uri` **一字不差**：

   ```
   http://你的服务器地址:8890/api/browser/callback
   ```

   - 走 HTTPS 就写 `https://…`；端口是门户的 `port`（默认 8890）。
   - 一个应用只能登记一个回调地址。若同一个应用还要给别的系统（例如自己的交易确认系统）用，
     **请为门户单独创建一个应用**，否则两边会互相覆盖。
3. 走设备码流（`flow=device`）的话不需要回调地址，但要**申请开通设备码流**。未开通时调用
   `/oauth/device_code` 会直接返回：

   ```json
   {"error":"invalid_client","error_description":"Client was not found or not whitelisted"}
   ```

4. 作用域固定 `openid Yggdrasil.PlayerProfiles.Select`：
   - `openid`：要 ID 令牌；
   - `Yggdrasil.PlayerProfiles.Select`：让玩家在授权页**选角色**，令牌里才带 `selectedProfile`。
   - `PlayerProfiles.Select` 与 `PlayerProfiles.Read` **互斥**，同时申请会返回 `invalid_scope`。

## 2. 门户配置

`config/caihongcity-portal/config.json`：

```json
{
  "public_url": "http://你的服务器地址:8890",
  "provider": "yggdrasil_connect",
  "yggdrasil": {
    "api_root": "https://littleskin.cn/api/yggdrasil",
    "title": "LittleSkin"
  },
  "yggdrasil_connect": {
    "flow": "code",
    "client_id": "1466",
    "client_secret": "应用页面上那串 Secret",
    "redirect_uri": "http://你的服务器地址:8890/api/browser/callback",
    "title": "LittleSkin",
    "discovery_url": "https://open.littleskin.cn/.well-known/openid-configuration",
    "scopes": "openid Yggdrasil.PlayerProfiles.Select",
    "authorization_endpoint": "https://littleskin.cn/oauth/authorize",
    "token_endpoint": "https://littleskin.cn/oauth/token"
  }
}
```

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `flow` | `auto` | `code` / `device` / `auto`；`auto` 看 `client_secret` 是否为空 |
| `client_id` | 空 | 必填；为空表示这种方式不可用 |
| `client_secret` | 空（可用环境变量 `CAIHONG_LITTLESKIN_CLIENT_SECRET` 覆盖） | 授权码流必填；设备码流不要填 |
| `redirect_uri` | `public_url` + `/api/browser/callback` | 必须与 LittleSkin 应用里登记的回调 URL 完全一致 |
| `authorization_endpoint` | `https://littleskin.cn/oauth/authorize` | 授权码流的授权页 |
| `token_endpoint` | `https://littleskin.cn/oauth/token` | 授权码流的令牌端点（要求客户端认证） |
| `discovery_url` | LittleSkin 的 OIDC 文档 | 提供 `token_endpoint` / `jwks_uri` / `issuer` |
| `scopes` / `title` | 见上 | 作用域、页面显示名 |

- 升级后首次启动会把整个 `yggdrasil_connect` 块补写进文件（缺哪个键补哪个），所以先启动一次、再填也行。
- `open.littleskin.cn` 的 OIDC 发现文档里**没有** `authorization_endpoint`，只有设备码端点、令牌端点、
  JWKS 与 userinfo——所以授权码流的授权页与令牌端点由上面两个键指定，默认指向 `littleskin.cn`。
- 令牌端点要求客户端认证：只给 `client_id` 会返回 `invalid_client`「Client authentication failed」，
  配上正确的 `client_secret` 才会成功。

## 3. 预期效果

**授权码流（`flow=code`）**

1. 游戏内 `/account create <密码>` 拿到一次性链接（15 分钟、默认 5 次机会），打开后页面显示
   「使用 LittleSkin 账号登录」按钮（按钮文案取 `title`）。
2. 点按钮 → 门户 302 到 `https://littleskin.cn/oauth/authorize?client_id=…&redirect_uri=…&state=…`；
   玩家在 LittleSkin 官方页登录、勾选授权、**选中自己正在玩的角色**。
3. LittleSkin 把浏览器带回 `redirect_uri?code=…&state=…`，门户校验 state（一次性、10 分钟）、
   用 `client_id`+`client_secret`（+`code`+`redirect_uri`）换令牌，验签后取 UUID。
4. UUID 与游戏角色一致 → 建号/改密成功，页面显示「验证成功」，可去 `/login` 登录；
   不一致 → 作废链接并提示「验证的 LittleSkin 账号与游戏角色不匹配」。

**设备码流（`flow=device`）**

1. 同样的入口，页面显示 **8 位验证码**（形如 `ABCD-EFGH`）与「前往 LittleSkin 授权」按钮。
2. 玩家在 LittleSkin 页面输码授权；门户用长轮询（`/api/device/poll?wait=1`，最多等 20 秒）等结果，
   成功后页面立即显示「验证成功」。
3. 设备码默认 300 秒过期；玩家关掉页面不会留下垃圾条目（每次新增时清理过期项）。

## 4. 安全边界

- 门户不接收、不转发、不记录 LittleSkin 密码；注册页里那个密码是**门户网页账号**用的。
- ID 令牌必须验签通过才被采信：公钥只从发现文档的 `jwks_uri` 取，支持 RS256/PS256/ES256，
  校验 `iss`（发现文档 issuer）、`aud`（本站 `client_id`）、`exp`/`nbf`（60 秒容差）；令牌自带的密钥来源一律不认。
  授权码流的令牌由 `littleskin.cn` 签发，`iss` 可能与 `open.*` 的发现文档不一致；验签不通过时会打一条
  WARN 并改用 userinfo（同样 TLS 直连官方端点）取角色，不会因此放宽 UUID 比对。
- `state` 一次性、10 分钟过期，且必须由本站发起；伪造的回调直接被拒。
- PKCE：`client_secret` 为空（公开客户端）时自动带 `code_challenge`（S256）；
  有 secret 的机密客户端不带，避免服务端不认多余参数。
- `client_secret` 建议用环境变量 `CAIHONG_LITTLESKIN_CLIENT_SECRET`，避免进配置文件与备份。
- access token / ID 令牌只用于本次验证，验完即弃，不落盘、不写日志。

## 5. 排错

| 现象 | 原因 / 处理 |
| --- | --- |
| 授权页报 `invalid_client` / 页面提示「LittleSkin 不认这个 OAuth 应用」 | `client_id` 写错；或设备码流未开通白名单；或令牌端点没带正确的 `client_secret` |
| 回调回来提示「登录请求已过期或不是本站发起的」 | `state` 过期/重复使用；或 LittleSkin 应用里登记的回调地址与 `redirect_uri` 不一致（跳回了别处） |
| 授权页提示回调地址不合法 | 把 `redirect_uri` 抄进 LittleSkin 应用的回调 URL，注意协议、端口、路径全一致 |
| 「认证服务器没有提供设备码流端点」 | `flow=device` 但 `discovery_url` 指向的文档没有设备端点；改用 `flow=code` |
| 「LittleSkin 拒绝了请求（invalid_scope）」 | `scopes` 同时写了 `PlayerProfiles.Select` 和 `PlayerProfiles.Read` |
| 「令牌里没有角色信息」 | 应用没申请 `Yggdrasil.PlayerProfiles.Select`，玩家授权时没有角色可选 |
| 「验证的 LittleSkin 账号与游戏角色不匹配」 | 玩家选了别的角色；或服务器离线模式且没装 authlib-injector，游戏 UUID 根本不是 LittleSkin 档案 UUID |
| 日志 `验证方式 LittleSkin（不可用）` | `client_id` 为空 |

服务端需要能出网访问 `littleskin.cn`（授权页、令牌端点、`api_root`）与 `open.littleskin.cn`（发现文档、JWKS、userinfo）。

## 6. 怎么自测

```bash
# 1) 发现文档可得（只有设备码端点，没有 authorization_endpoint 是正常的）
curl -s https://open.littleskin.cn/.well-known/openid-configuration | grep -o '"token_endpoint":"[^"]*"'

# 2) 授权页存在：未登录时应 302 到 /auth/login
curl -s -o /dev/null -D - "https://littleskin.cn/oauth/authorize?client_id=你的ID&response_type=code&redirect_uri=你的回调&scope=openid&state=abc" | grep -i '^location'

# 3) 令牌端点要求客户端认证：假 code + 假 secret 应返回 invalid_client 而不是 404
curl -s -X POST https://littleskin.cn/oauth/token \
  -d 'grant_type=authorization_code&code=fake&redirect_uri=你的回调&client_id=你的ID&client_secret=fake'

# 4) 门户侧：/api/state 里 deviceFlow 应与 flow 一致；浏览器流入口 /api/browser/start
curl -s localhost:8890/api/state | head -c 200
```

2026-12-12 已做的验证（本机）：

- 端点探测：`https://littleskin.cn/oauth/authorize` 返回 302 → `/auth/login`（授权页存在）；
  `https://open.littleskin.cn/oauth/authorize` 为 404（设备流域不提供授权页）；
  `https://littleskin.cn/oauth/token` 对假 code 返回 `invalid_client`「Client authentication failed」
  （说明是授权码流的令牌端点且要求客户端认证）；`open.*` 的 `/oauth/token` 只用于设备码流与刷新。
- 代码：授权 URL 生成（含 state、redirect_uri、scope，公开客户端带 PKCE）与 `flow` 解析
  （`code`/`device`/`auto`）已直测；测试服以 `flow=code`、`client_id=1466` 启动，日志显示
  「LittleSkin 登录方式：授权码流」，`/api/state` 返回 `deviceFlow=false`，
  `/api/browser/start`、`/api/browser/callback`（以及旧别名 `/api/microsoft/*`）均按预期跳转。

**尚未验证**：用真实 `client_secret` 在浏览器里走完 LittleSkin 授权页并回跳到门户建号。
需要服主把自己的回调地址登记进 LittleSkin 应用；第一次上线请按第 3 节走一遍，并把结果补进 [`STATUS.md`](STATUS.md)。

## 更新日志

- 2026-12-12：新增**授权码流**（`flow=code`）：新增 `/api/browser/start`、`/api/browser/callback`（`/api/microsoft/*` 保留为别名），配置新增 `flow`、`client_secret`、`redirect_uri`、`authorization_endpoint`、`token_endpoint`；`flow=auto` 时有 secret 走授权码流、无 secret 走设备码流；验证页按钮文案按 `title` 显示（不再写死 Microsoft）。
- 2026-12-12：轮询从「页面每 5 秒一查」改为**长轮询**（`/api/device/poll?wait=1`，服务端最多等 20 秒），空闲请求量降到约 3 次/分钟；`DeviceFlowStore` 增加过期清理；会话落盘持久化（`sessions.json`），`session_days` 默认 30 天。
- 2026-12-12：新增 `provider=yggdrasil_connect`（设备码流）：新增 `/api/device/start`、`/api/device/poll`；ID 令牌按 JWKS 验签（RS256/PS256/ES256）并校验 `iss`/`aud`/`exp`，从 `selectedProfile` 取角色 UUID。
