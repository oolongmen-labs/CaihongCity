# LittleSkin 设备码登录（`provider=yggdrasil_connect`）

门户的第三种身份验证方式：走 LittleSkin 的 **OAuth 2.0 设备代码流**（RFC 8628，LittleSkin 称之为
Yggdrasil Connect）。玩家的密码只输入在 LittleSkin 官方页面，**门户完全不接触密码**；
门户拿到的是 LittleSkin 签发、可验签的 ID 令牌，里面的 `selectedProfile` 就是玩家在授权页挑的那个角色。

适用场景：服主不想让玩家把 LittleSkin 密码填进自己的门户（尤其是门户还跑在 HTTP 上），
或者玩家开了两步验证（2FA）——密码代填方案在这种情况下会直接失败，设备码流不会。

| | `yggdrasil`（密码代填） | `yggdrasil_connect`（本文） | `microsoft` |
| --- | --- | --- | --- |
| 门户是否接触密码 | 是（表单 → 转发给 `/authserver/authenticate`） | **否** | 否 |
| 玩家开 2FA 能否用 | 不能 | **能** | 能 |
| 服主要准备什么 | `api_root` | `api_root` + **自己注册的 OAuth 应用 `client_id`** | Azure 应用 + secret |
| 角色选择 | 取登录返回的 `selectedProfile`（可能不是正在玩的角色） | **玩家在授权页自己选** | 固定为该账号档案 |
| 浏览器要求 | 门户页面内输入 | 跳 LittleSkin 官方页面 | 跳微软官方页面 |

## 1. 服主侧准备：注册 OAuth 应用

1. 用服主自己的 LittleSkin 账号登录 <https://littleskin.cn>，进入**开发者 / 应用管理**，新建一个 OAuth 应用。
   - 应用名随意，例如 `彩虹市门户`。
   - 应用类型选**公开客户端 / Public client**（设备码流不需要 `client_secret`，也不要把 secret 写进门户配置）。
2. 记下 **Client ID**，这就是配置里的 `yggdrasil_connect.client_id`。
3. **申请开通设备码流（Device Authorization Grant）**。LittleSkin 目前对设备码流有白名单：
   未开通的应用调用 `/oauth/device_code` 会直接返回

   ```json
   {"error":"invalid_client","error_description":"Client was not found or not whitelisted"}
   ```

   这一条是本文档里唯一无法由模组替你完成的步骤；门户会把这条错误原样翻成中文提示，见第 5 节。
4. 申请的作用域（scope）固定为 `openid Yggdrasil.PlayerProfiles.Select`：
   - `openid`：要 ID 令牌；
   - `Yggdrasil.PlayerProfiles.Select`：让玩家在授权页**选角色**，令牌里才会带 `selectedProfile`。
   - 注意 `PlayerProfiles.Select` 与 `PlayerProfiles.Read` **互斥**，同时申请会返回 `invalid_scope`。

## 2. 门户配置

`config/caihongcity-portal/config.json`：

```json
{
  "provider": "yggdrasil_connect",
  "yggdrasil": {
    "api_root": "https://littleskin.cn/api/yggdrasil",
    "title": "LittleSkin"
  },
  "yggdrasil_connect": {
    "client_id": "你注册应用的 Client ID",
    "title": "LittleSkin",
    "discovery_url": "https://open.littleskin.cn/.well-known/openid-configuration",
    "scopes": "openid Yggdrasil.PlayerProfiles.Select"
  }
}
```

- 升级后首次启动会把整个 `yggdrasil_connect` 块补写进文件（缺哪个键补哪个），所以先启动一次、再填 `client_id` 也行。
- `client_id` 为空 = 这种方式不可用：日志显示「验证方式 LittleSkin（不可用）」，游戏内 `/account` 会直接提示没配置。
- `discovery_url` 默认就是 LittleSkin 的 OIDC 发现文档；换成其他兼容实现时，只要该地址提供
  `device_authorization_endpoint`、`token_endpoint`、`jwks_uri` 即可。
- `title` 只影响页面上显示的名字。

## 3. 预期效果（玩家视角）

1. 玩家在游戏聊天栏执行 `/account create <密码>`，拿到一次性链接（15 分钟、默认 5 次机会）。
2. 打开链接，页面显示：**游戏角色名 + 要做的操作 + 一个 8 位验证码**（形如 `ABCD-EFGH`）和
   「前往 LittleSkin 授权（已带上验证码）」按钮。页面上没有任何密码输入框。
3. 点按钮跳到 `https://open.littleskin.cn/oauth/link?user_code=...`：玩家在 LittleSkin 官方页面登录、
   勾选授权、**选中自己正在玩的这个角色**。
4. 授权完成后回到门户页面：页面用**长轮询**（`/api/device/poll?wait=1`，服务端最多等 20 秒）等结果，
   一有结果立刻显示「验证成功」，不需要手动刷新；空闲时约每 20 秒才发一个请求。此时网页账号已建好（或密码已改），可以去 `/login` 用账号名 + 刚才设的密码登录。
5. 如果玩家授权时选的是**另一个角色**，门户会拒绝并作废这条链接，提示「授权的 LittleSkin 角色与游戏角色不匹配」——
   和密码方案同一套 UUID 比对，没有放宽。

## 3.1 轮询机制与开销

- **内存**：每条设备码只是几个字符串加时间戳，几十个人同时验证也只有几 KB；真正省的是请求数，不是内存。
  玩家关掉页面后会留下条目，所以 `DeviceFlowStore` 在每次新增时清掉过期的设备码（默认 300 秒），过期的条目也不会被读到。
- **浏览器 → 门户**：`wait=1` 长轮询，服务端最多等 20 秒；空闲时约 **3 次/分钟**（原来是 12 次/分钟）。
  只有网络出错才退避（3 秒起，最长 15 秒），避免和服务端一起狂刷。
- **门户 → LittleSkin**：这是 RFC 8628 的硬性要求，最小间隔由对方返回的 `interval`（LittleSkin 目前是 5 秒）决定，
  不能再快；长轮询只减少了浏览器这一侧的请求，不会绕过对方的限速。同一个设备码同时只允许一个请求打远端，
  页面重试也不会并发轮询。
- 长轮询占的是一个请求线程（最多 20 秒），`com.sun.net.httpserver` 用的是可缓存线程池；
  几十人同时验证属于几十个线程，普通服够用。

## 4. 安全边界

- 门户不接收、不转发、不记录 LittleSkin 密码；注册页里那个密码是给**门户网页账号**用的，与 LittleSkin 无关。
- ID 令牌必须**验签通过**才会被采信：公钥只从发现文档给出的 `jwks_uri` 取，支持 RS256 / PS256 / ES256；
  同时校验 `iss`（必须是发现文档里的 issuer）、`aud`（必须是本站的 `client_id`）、`exp` / `nbf`（60 秒时钟容差）。
  令牌自带的任何密钥来源（`jku` 之类）一律不认。
- access token / ID 令牌只用于本次验证，验完即弃，不落盘、不写日志；`device_code` 只存在内存里。
- UUID 与游戏角色对不上就 `pending.fail()`（计入 5 次机会），不会建号。
- `client_id` 是公开信息，可以进配置文件；**不需要** `client_secret`，门户也没有为这种模式提供 secret 配置项。

## 5. 排错

| 现象 | 原因 / 处理 |
| --- | --- |
| 页面提示「LittleSkin 不认这个 OAuth 应用（Client was not found or not whitelisted）」 | `client_id` 写错，或应用还没申请设备码流白名单 |
| 「认证服务器没有提供设备码流端点」 | `discovery_url` 指向的不是 LittleSkin 的 OIDC 文档，或对方实现不支持设备码流 |
| 「LittleSkin 拒绝了请求（invalid_scope）」 | `scopes` 里同时写了 `PlayerProfiles.Select` 和 `PlayerProfiles.Read` |
| 「授权成功了，但令牌里没有角色信息」 | 应用没申请 `Yggdrasil.PlayerProfiles.Select`，玩家授权时没有角色可选 |
| 页面一直是「等待授权中」 | 玩家还没在 LittleSkin 页面点确认；或设备码已过期（默认 300 秒），刷新页面重新获取 |
| 页面提示「x 秒后重试」 | 网络抖动导致长轮询断开，页面在退避重试；连续出现请检查门户与服务端连通性 |
| 「授权的 LittleSkin 角色与游戏角色不匹配」 | 玩家选了别的角色；或服务器是离线模式且没装 authlib-injector，游戏 UUID 根本不是 LittleSkin 档案 UUID |
| 日志 `验证方式 LittleSkin（不可用）` | `yggdrasil_connect.client_id` 为空 |

服务端需要能出网访问：`open.littleskin.cn`（发现文档、设备码、令牌、JWKS）、`littleskin.cn`（`api_root` 元数据）。

## 6. 怎么自测

```bash
# 1) 发现文档可得，且带设备码端点
curl -s https://open.littleskin.cn/.well-known/openid-configuration | grep -o 'device_authorization_endpoint[^,]*'

# 2) 用假 client_id 探端点：应返回 invalid_client（说明端点与参数形状对）
curl -s -X POST https://open.littleskin.cn/oauth/device_code \
  -d 'client_id=dummy&scope=openid Yggdrasil.PlayerProfiles.Select'

# 3) 配好真实 client_id 后，游戏内 /account create <密码>，打开链接按第 3 节走一遍
```

2026-12-12 已做的验证（本机，无真实 OAuth 应用）：

- 真实 LittleSkin 端点：发现文档正常；`/oauth/device_code` 用假 `client_id` 返回
  `invalid_client`「Client was not found or not whitelisted」，门户把这条错误翻成了中文提示。
- 用本地假 OIDC 服务器跑通完整代码路径：`start()` → 轮询返回 `authorization_pending` → 再轮询 `DONE`，
  从自签 RS256 的 `id_token.selectedProfile` 正确取到角色 UUID。
- 验签自测：RS256 / ES256 通过；篡改 payload、`aud` 不符、`exp` 过期均被拒绝。
- HTTP 层：`/api/state` 返回 `provider.id=yggdrasil_connect`、`deviceFlow=true`；`/verify` 页面带设备码界面；
  无有效 token 时 `/api/device/start` 返回「链接无效或已过期」。

**尚未验证**：用真实 `client_id` 在浏览器里走完 LittleSkin 授权页（需要服主自己的应用与白名单）。
第一次上线时请按第 3 节完整走一遍，并把结果补进 [`STATUS.md`](STATUS.md)。

## 更新日志

- 2026-12-12：轮询从「页面每 5 秒一查」改为**长轮询**（`/api/device/poll?wait=1`，服务端最多等 20 秒），空闲请求量降到约 3 次/分钟；`DeviceFlowStore` 增加过期清理，避免玩家关页面后条目留在内存；会话改为落盘持久化（`sessions.json`），`session_days` 默认 30 天、重启不掉登录。
- 2026-12-12：新增 `provider=yggdrasil_connect`（LittleSkin OAuth 设备代码流）：门户不接触密码；
  新增 `/api/device/start`、`/api/device/poll` 两个端点；ID 令牌按 JWKS 验签（RS256/PS256/ES256）并校验
  `iss`/`aud`/`exp`；验证页新增验证码与自动轮询界面；配置新增 `yggdrasil_connect` 块（缺键自动补写）。