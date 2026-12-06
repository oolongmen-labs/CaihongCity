# 彩虹市：网页门户（caihongcity-portal）

给地图、聊天室这类需要网页的模组提供**同一个端口、同一套登录态、同一套账号**。只支持专用服务端。

门户是地图等模块的**可选前置**：没装门户时，地图仍按自己的 `8888` 页面独立工作；门户不会被写进地图的 `depends`，最多出现在 `recommends`。

- mod id：`caihongcity_portal`
- 默认端口：`8890`
- 配置：`config/caihongcity-portal/config.json`
- 账号：`config/caihongcity-portal/accounts.json`
- 网页登录有效期：默认 30 天，配置 `session_days` 可改；会话在内存，重启需重新登录
- 设计：见 [`../docs/PORTAL_DESIGN.md`](../docs/PORTAL_DESIGN.md)
- 微软正版登录完整操作说明（Azure 注册、配置、排错）：见 [`../docs/MICROSOFT_LOGIN_SETUP.md`](../docs/MICROSOFT_LOGIN_SETUP.md)

## 命令

```text
/account create <密码>
/account change <旧密码> <新密码>
```

两条命令都会生成 15 分钟有效的一次性浏览器验证链接；验证通过后操作才生效。
只能由玩家本人在聊天栏输入，控制台、命令方块、`execute as` 一律拒绝。

## 身份验证

`provider` 二选一：

- `yggdrasil`：LittleSkin / authlib-injector / 其他兼容 Yggdrasil 的登录
- `microsoft`：微软正版账号登录

### Yggdrasil

```json
"provider": "yggdrasil",
"yggdrasil": {
  "api_root": "https://littleskin.cn/api/yggdrasil",
  "title": "LittleSkin"
}
```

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

## 构建

```bash
./gradlew :caihongcity-portal:build
```
