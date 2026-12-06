# 微软正版登录操作说明

本文是 `caihongcity-portal` 的运维配置手册，面向服务器服主/管理员。
目标：让玩家用**微软正版账号**完成网页账号的注册与改密验证。

> 一句话流程：服主注册一个 Azure Web 应用 → 把 `client_id`、`client_secret`、HTTPS 回调地址填进门户配置 → 玩家在网页点“使用 Microsoft 账号登录” → 门户用 Minecraft 档案 UUID 与游戏角色比对。

---

## 1. 前提条件

### 玩家侧

- 拥有 Minecraft Java 正版。
- 微软账号下已创建 Minecraft 档案（用官方启动器登录过一次即可）。
- 该微软账号就是这个游戏角色对应的正版账号。

### 服主侧

- 一个 Azure 应用注册（免费），拿到：
  - `client_id`：应用程序(客户端) ID，可以公开。
  - `client_secret`：客户端密码值，**只能放在服务器上，不能进仓库、不能发群、不能随模组分发**。
- 一个公网 HTTPS 域名，例如 `https://map.example.com`。
- Azure 中登记的回调地址必须与门户配置完全一致：

  ```text
  https://map.example.com/api/microsoft/callback
  ```

  本机测试可以先用：

  ```text
  http://localhost:8890/api/microsoft/callback
  ```

### 服务端侧

- `server.properties` 中 `online-mode=true`；或者前面有代理，且转发给服务端的玩家 UUID 仍是 Mojang UUID。
- 服务器能出网访问：
  - `login.microsoftonline.com`
  - `user.auth.xboxlive.com`
  - `xsts.auth.xboxlive.com`
  - `api.minecraftservices.com`
- 门户的 `public_url` 填玩家浏览器能访问的 HTTPS 地址。

> 离线模式（`online-mode=false` 且没有正版 UUID 转发）下，游戏角色 UUID 不是 Mojang UUID，微软验证一定失败。这不是配置能绕过的。

---

## 2. 为什么门户要 client secret，PCL2/HMCL 不要

PCL2、HMCL 是**桌面启动器**，属于 OAuth 的“公共客户端”，无法安全保存 secret，所以改用：

- **HMCL**：授权码 + PKCE，在本机 `localhost:29111–29115` 开临时 HTTP 服务接收回调；client id 打在 jar 里，也支持设备码。
- **PCL2**：设备码流程，显示 user code，让玩家在浏览器登录，然后轮询 token；client id 构建时注入。

它们的回调落在**玩家自己的电脑**上，不能用于服务器门户。

门户是运行在服务器上的 **Web 应用（机密客户端）**，回调必须落在服务器域名上，因此使用：

- 授权码 + PKCE（S256）
- 公网 HTTPS 回调
- `client_secret` 只在服务端保存

---

## 3. 网页登录有效期

默认 **30 天**，配置项：

```json
"session_days": 30
```

范围 1–365。

注意：会话目前只存在内存中，**服务端重启后会要求重新登录**。30 天只保证“不重启”期间有效；如果需要跨重启保持一个月，需要把会话落盘（当前版本未实现）。

---

## 4. 是每个服主都要配置吗

是。**每个服主/每个域名配置一次**，不是全项目共用一次。

原因：

- 每个服的回调域名不同，Azure 重定向 URI 不能通配。
- `client_secret` 不能随模组分发，也不能让其他服主共用。

补充：

- 同一个服主拥有多个域名时，可以共用一个 Azure 应用，在 Azure 里登记多个重定向 URI；secret 仍然只放在自己的服务器上。
- 玩家不需要任何 Azure 配置，只需要在网页点登录。

如果希望“所有服主完全不配置”，需要额外的中心 broker 服务或共享公共客户端 + 设备码；这两种方案各有安全与运维代价，当前不采用。

---

## 5. 注册 Azure 应用

1. 打开 <https://portal.azure.com>。
2. 进入 **Microsoft Entra ID** → **应用注册** → **新注册**。
3. 名称随意，例如 `CaihongCity Portal`。
4. 受支持的账户类型选 **仅个人 Microsoft 账户**（对应 `tenant=consumers`）。
5. 重定向 URI：
   - 平台选 **Web**
   - 填 `https://你的域名/api/microsoft/callback`
6. 点“注册”。
7. 在应用概览页复制 **应用程序(客户端) ID**，即 `client_id`。
8. 进入 **证书和密码** → **新客户端密码**：
   - 说明随意，例如 `portal`
   - 有效期按需选择
   - 创建后立刻复制“值”（不是“密码 ID”），即 `client_secret`
9. 不需要额外添加 Microsoft Graph 权限。登录时请求的是 `XboxLive.signin offline_access`。

### 回调地址注意事项

- 协议、域名、端口、路径、结尾斜杠都必须完全一致。
- 生产环境必须是 HTTPS。
- 本机测试可以用 `http://localhost:8890/api/microsoft/callback`，但只适合本机调试。

---

## 6. 配置门户

编辑：

```text
config/caihongcity-portal/config.json
```

完整示例：

```json
{
  "port": 8890,
  "bind": "0.0.0.0",
  "public_url": "https://map.example.com",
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
    "redirect_uri": "https://map.example.com/api/microsoft/callback",
    "tenant": "consumers"
  }
}
```

字段说明：

| 字段 | 说明 |
| --- | --- |
| `provider` | 填 `microsoft` 才启用微软登录；填 `yggdrasil` 则走 LittleSkin 等 |
| `public_url` | 玩家浏览器访问门户的根地址，必须是 HTTPS |
| `session_days` | 网页登录有效天数，默认 30 |
| `microsoft.client_id` | Azure 应用程序(客户端) ID |
| `microsoft.client_secret` | Azure 客户端密码“值” |
| `microsoft.redirect_uri` | 必须与 Azure 重定向 URI 完全一致；省略时自动用 `public_url + /api/microsoft/callback` |
| `microsoft.tenant` | 个人微软账号固定 `consumers` |

### 不把 secret 写进配置文件

可以把 `client_secret` 留空，改用环境变量（优先级高于配置文件）：

```bash
export CAIHONG_MICROSOFT_CLIENT_SECRET='你的客户端密码值'
```

启动服务的脚本里设置即可。不要把 secret 提交到 Git、发到群里或写进截图。

---

## 7. 启动与验证

1. 重启服务器。
2. 日志应出现类似：

   ```text
   彩虹市：网页门户已加载，配置 ...，端口 8890，验证方式 Microsoft（可用）
   ```

3. 玩家进服，若无网页账号，会收到中英双语提示。
4. 玩家执行：

   ```text
   /account create <网页密码>
   ```

5. 打开聊天里的链接，应看到 **使用 Microsoft 账号登录**。
6. 跳转微软官方页面登录，回到门户后显示验证成功。
7. 之后用“游戏名 + 网页密码”登录门户。

改密：

```text
/account change <旧密码> <新密码>
```

同样需要微软验证；改密成功后该账号所有网页会话立即失效。

---

## 8. 常见错误

| 现象 | 原因/处理 |
| --- | --- |
| `AADSTS50011` / 回调地址不一致 | Azure 重定向 URI 与 `redirect_uri` 不完全一致，逐字符核对 |
| `invalid_client` | `client_id` 或 `client_secret` 错，或 secret 已过期 |
| `invalid_grant` | 授权码过期/重复使用，重新点登录 |
| `XErr 2148916233` | 微软账号还没有 Xbox 档案，先用官方启动器登录一次 Minecraft |
| `XErr 2148916238` | 未成年账号需要家长在 Microsoft 家庭组批准 |
| `XErr 2148916235` | 账号所在地区不支持 Xbox Live |
| “没有 Minecraft Java 版” | 该微软账号没有 Java 版授权/档案 |
| “验证的微软账号与游戏角色不匹配” | 登录的不是该角色对应的正版账号，或服务器不是正版 UUID |
| 启动日志提示“没有开启 online-mode” | 改 `online-mode=true`，或让代理转发正版 UUID |
| 点击登录后提示“登录请求已过期” | state 超过 10 分钟或重复使用，回游戏重新执行命令 |

---

## 9. 安全边界

- 门户不接触微软密码。
- 门户不保存微软 access token / refresh token；只保留验证结果与 Minecraft UUID。
- `client_secret` 只放服务端配置或环境变量，不写日志、不进 jar。
- OAuth `state` 一次性、10 分钟过期；PKCE 使用 S256。
- 验证通过后仍会用 Minecraft 档案 UUID 与游戏角色 UUID 比对，不是“登录微软就放行”。

---

## 10. 门户与地图的关系

门户是地图等网页模块的**可选前置**，不是硬依赖：

- `caihongcity-map` 的 `fabric.mod.json` 只把门户写进 `recommends`，不写 `depends`。
- 没装门户时，地图仍按自己的 `8888` 页面独立工作。
- 装了门户时，门户提供统一登录与入口；地图页面迁入 `/map/` 仍在后续工作中。

---

## 11. 相关文档

- 门户设计与路由：[`PORTAL_DESIGN.md`](PORTAL_DESIGN.md)
- 门户模块说明：[`../caihongcity-portal/README.md`](../caihongcity-portal/README.md)
- 命令说明：[`COMMANDS.md`](COMMANDS.md)
