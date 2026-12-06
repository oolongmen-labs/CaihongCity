# 彩虹市：网页门户（caihongcity-portal）

专用服务端的前置模组，给地图、聊天室这类需要网页的模块提供**同一个端口、同一套登录态、同一套账号**。

- 模块目录：`caihongcity-portal`
- mod id：`caihongcity_portal`
- 环境：`server`（`fabric.mod.json`），运行时再检查 `server.isDedicated()`
- 默认端口：`8890`
- 配置：`config/caihongcity-portal/config.json`
- 账号：`config/caihongcity-portal/accounts.json`

## 1. 为什么需要它

地图原来接管 MTR 的 8888，聊天室如果再做一套登录就变成「每个模块一个端口、一套账号、一次登录」。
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
- `BrowserVerificationProvider`：跳转第三方官方页面登录，当前实现 `MicrosoftProvider`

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
| `/` | 门户首页：登录表单 / 当前账号 / 模块入口 | 否 |
| `/verify?token=…` | 注册/改密验证页 | 否（凭一次性 token） |
| `/api/state` | 当前会话、Provider、模块列表 | 否 |
| `/api/login` | 账号名 + 密码登录，下发 `cc_portal` cookie | 否 |
| `/api/logout` | 退出 | 否 |
| `/api/pending?token=` | 查询待验证请求的角色名与类型 | 凭 token |
| `/api/verify` | 提交第三方账号密码完成验证（仅密码型 Provider） | 凭 token |
| `/api/microsoft/start?token=` | 发起微软授权跳转 | 凭 token |
| `/api/microsoft/callback` | 微软 OAuth 回调，完成验证 | 凭一次性 state |
| `/map/…` | 地图模块（后续迁入；未装门户时地图仍用 8888） | 由模块决定 |
| `/chat/…` | 聊天室模块（后续） | 由模块决定 |

地图迁入时，门户还需要把页面里用到的 `/mtr/api/*` 反代到 MTR 自己的 `8888`。

## 7. 给子模块的 API

```java
// 注册一个子页面；handler 里的 session 可能为 null（匿名访问）
Portal.registerModule("map", "彩虹市地图", "/map/", (exchange, session) -> {
    if (session == null) {
        // 模块自己决定要不要登录
        redirect(exchange, Portal.loginUrl("/map/"));
        return;
    }
    // session.uuid() / session.name()
});

// 当前请求的登录会话
SessionStore.Session session = Portal.session(exchange);
```

门户统一渲染导航与登录状态；模块不需要自己读 cookie、也不需要自己实现登录页。

## 8. 安全措施

- Cookie：`HttpOnly`、`SameSite=Lax`、`Path=/`；`public_url` 为 HTTPS 时追加 `Secure`
- 所有 POST 校验 `Origin` 与 `Host` 一致
- 登录失败按 `IP + 账号名` 限速：5 次 / 5 分钟
- 验证 token：24 字节随机、一次性、15 分钟、最多 5 次尝试
- 响应头：`X-Content-Type-Options: nosniff`、`Referrer-Policy: no-referrer`、`X-Frame-Options: SAMEORIGIN`
- `CommandGuard` 记录顶层命令文本，`/account` 在 `execute` / `function` 下直接拒绝，避免 `execute as` 冒充

## 9. 当前边界

- 只支持专用服务端；集成服务器 / LAN 不启动网页，也不会注册注册入口
- Microsoft 验证需要服主自己的 Azure 应用（client id / secret / 回调域名）；没配置时该 Provider 不可用
- Yggdrasil 服必须真的用 Yggdrasil 登录（authlib-injector / LittleSkin）；微软服必须 `online-mode=true` 或代理转发正版 UUID。离线模式下游戏 UUID 与验证档案不同，验证会拒绝
- 地图尚未迁入 `/map/`，聊天室尚未重建；门户对地图是可选前置，地图现在仍按自己的 8888 页面独立工作
- 会话不落盘，重启后需重新登录
