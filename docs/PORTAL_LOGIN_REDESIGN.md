# 网页登录机制重构：配对码方案

- 状态：**P1 / P2 / P3 已实施**。P1（2026-12-26）：配对码 + 口令——`/account code`、`CodeStore`、
  `POST /api/pair`（含已有账号时重设密码）、`pairing.*` 配置。P2 + P3（2026-12-27）：恢复码
  （`RecoveryCodes`、`/account recover`、`POST /api/recover`）、管理员离线重置（`/account reset <玩家名>`、
  `POST /api/reset`）、会话列表与吊销（`GET /api/sessions`、`POST /api/sessions/revoke`、
  `/api/sessions/revoke-others`）、`sessions.json` 改存 `SHA-256(token)`。**P4 的邀请码仍未做**，
  本文其余部分仍是设计口径
- 取代对象：把「LittleSkin / 微软 OAuth 验证」从**唯一入口**降为**可选绑定**
- 不变的部分：聊天室仍需登录、聊天记录单独存储、网页发言不回传游戏、不写服务端控制台日志

---

## 1. 现在为什么难用

当前注册链路（`docs/PORTAL_DESIGN.md`）是：

```
游戏内 /account create <密码>
   → 网页打开验证页
   → LittleSkin 设备码流 / 授权码流（或微软）确认「这个 UUID 属于你」
   → 建号
```

问题不在安全性，而在**每个服主都要配一遍**：

| 环节 | 现状 | 成本 |
| --- | --- | --- |
| 设备码流（`flow=device`） | 不用注册应用，但 LittleSkin 侧要求客户端可信、轮询要控频 | 玩家看到一串码要去浏览器确认，中途放弃率高 |
| 授权码流（`flow=code`） | 必须注册 OAuth 应用、填 `client_id`/`client_secret`、改回调 URL | 服主最容易在这里配错，回调拼错就是 400 |
| 微软正版 | Azure 应用注册 + 重定向 URI 白名单 | 见 `docs/MICROSOFT_LOGIN_SETUP.md`，步骤更多 |
| 离线服 / 自建外置登录 | 没有可用的 OAuth 提供方 | 直接没路可走 |

也就是说：**验证的信任根挂在「外部账号体系」上**，只要这个外部体系需要配置，部署门槛就永远在。

## 2. 换一个信任根

关键判断：彩虹市的门户只需要回答一个问题——「网页上这个人，是不是这个服里的那个玩家」。

要回答它，不必知道对方是否拥有某个微软 / LittleSkin 账号。真正可靠的信道是**游戏内**：

- 能进这个服务器，说明已经过了服务器的准入（正版校验、白名单、或者服主认可的外置登录）；
- 游戏内的私聊/命令反馈只有该玩家能看见；
- 这条信道不需要服主注册任何第三方应用。

所以方案把「外部账号归属证明」换成「**游戏内一次性信道证明**」，配置量归零：

> 玩家在游戏里敲一条命令，拿到一个短码；在网页上把这个短码敲进去，网页就把当前浏览器会话绑到他的 UUID 上。
> 之后长期用「游戏名 + 自设口令」登录，忘记口令也在游戏里重置，全程不碰任何 OAuth。

## 3. 方案总览

三个凭据，各管一段，互不替代：

| 凭据 | 形式 | 用途 | 有效期 | 存放 |
| --- | --- | --- | --- | --- |
| **配对码** | 8 位 Crockford Base32，形如 `K7QD-3M2F` | 首次注册、换机补绑、邀请入站 | 5 分钟、一次性 | 只存哈希 |
| **口令** | 玩家自设，≥ 8 位 | 日常登录 | 长期 | PBKDF2-SHA256（沿用 `PasswordHash`，210k 次） |
| **恢复码** | 12 位同款 Base32，分组显示 | 忘记口令且进不了游戏时兜底 | 长期 / 用一次即换 | 只存哈希 |

会话仍由 `SessionStore` 管（默认 30 天，`session_days`），一个 Cookie 覆盖门户所有子页面，聊天室、地图等模块共用——这部分不动。

### 3.1 首次注册

```
游戏内：/account code
  → 私聊反馈（sendFeedback(..., false)，不广播、不进日志、不写聊天记录）
    「网页登录码 K7QD-3M2F，5 分钟内有效，只显示这一次」
网页：打开 /login → 选「用游戏内登录码」
  → 输入码 + 自设口令（两次）
  → 服务端校验码未过期、未使用、未被占用 → 建号，UUID/游戏名取自码
  → 立刻发放会话 Cookie（不用再登一次）+ 一次性显示恢复码
```

要点：

- 码**绑定发起命令的 UUID**，网页侧不能指定「我要注册成谁」，因此不存在越权注册他人身份；
- 码只存 `SHA-256(code + salt)`，泄漏 `codes.json` 也无法逆推；
- 每个玩家同时最多 1 个有效码，再次 `/account code` 会作废旧码，避免"上次那个码呢"。

### 3.2 日常登录

```
网页 /login → 游戏名 + 口令 → 会话（30 天）
```

- 名字大小写不敏感；改名后由 `JoinListener` 同步 `AccountStore` 里的 `name`（现有逻辑不变），登录用新名；
- 失败计数按「账号」和「IP」双维度限制：沿用 `login_max_attempts` / `login_window_seconds`（默认 5 次 / 300 秒），另加账号级指数退避（5 次错后锁 1 分钟，10 次锁 10 分钟，20 次锁 1 小时）。

### 3.3 忘记口令

两条路，都不需要邮箱：

| 场景 | 做法 |
| --- | --- |
| 还能进游戏 | `/account reset` → 一次性重置码（同上 8 位、5 分钟）→ 网页凭码重设口令 |
| 进不了游戏 | 用恢复码登录 → 强制重设口令 → 换发新恢复码 |

管理员兜底：`/account reset <玩家名>`（权限 2）替在线玩家生成重置码，仍由玩家自己在网页完成，服主看不到新口令。

### 3.4 邀请码：给「暂时进不了游戏」的人

想用手机看聊天、但没装客户端的朋友，走邀请：

```
管理员：/caihong account invite [有效期]
  → 输出形如 INV-9T3K-0M7X 的邀请码（默认 24 小时、一次性、可设次数）
网页：邀请码 + 自设名字 + 口令 → 建号
```

- 邀请码建出来的账号 `origin=invite`，**没有 UUID**，内部标识是 `web:<随机 8 位>`；
- 名字必须未被任何游戏名占用（含大小写变体），避免与真人混淆；网页头像走名字生成的图案，不冒充皮肤头；
- 聊天气泡带「网页」标记，且这条身份**拿不到任何游戏内权限**；
- 将来此人进服，用 `/account code` 即可把该账号**升级绑定**到游戏身份（保留历史消息与口令，不重新注册）。

### 3.5 已注册的老玩家

不做数据迁移、不需要重新注册：

- `accounts.json` 里已有的 `uuid + password` 直接可用，语义不变（口令登录本来就是现成的）；
- 只是把「注册时必须过 OAuth」这一步换成「注册时必须过游戏内配对码」，老数据没有这个字段也不影响；
- 仍想用 LittleSkin 登录的人，可把 `provider` 配成 `yggdrasil_connect`；它从唯一入口变成**可选登录方式**，与口令登录并存（网页登录页多一个按钮）。

## 4. 与现有代码的对接点

| 位置 | 现状 | 需要的改动 |
| --- | --- | --- |
| `command/AccountCommand.java` | `/account create <密码>`、`/account change <旧> <新>`、`/account url` | 新增 `code`、`reset`、`reset <玩家名>`(权限 2)、`invite`(权限 2)；`create`/`change` 的网页验证段退化为「可选 OAuth 绑定」 |
| `account/AccountStore.java` | `Account(uuid, name, password, createdAt, verifiedVia, updatedAt)` | 加 `origin`、`recoveryHash`、`failCount`、`lockedUntil`；`uuid` 对邀请账号存 `web:xxxxxxxx` |
| `account/SessionStore.java` | 明文 token 落 `sessions.json` | 改为存 `SHA-256(token)` 并兼容读取旧文件；新增按账号列出/吊销会话 |
| `account/PendingStore.java` | 住网页验证中间态 | 新增 `CodeStore`（配对码/邀请码，`codes.json`），过期即清 |
| `PortalConfig.java` | `provider` 默认 `yggdrasil` | 新增 `provider: "pairing"` 作为新装默认；新增 `pairing_code_ttl_seconds`(300)、`pairing_max_attempts`(3)、`invite_ttl_hours`(24)、`min_password_length` 复用现有 |
| `PortalServer` 路由 | `/api/register`、`/api/login`、`/api/browser/*` | 新增 `/api/pair`（码+口令注册）、`/api/reset`、`/api/invite`；`/api/login` 不变 |
| 聊天室 `require_login_to_read` | 已实现 | **不动**。身份解析优先级固定为：会话 → 账号 → `uuid`/`web:` 标识 |
| 聊天室记录 | `history.jsonl` 独立存储，不打印正文 | **不动**。新流程同样不写控制台日志，配对码也不写 |

Cookie 建议顺手收紧：TLS 部署时用 `__Host-` 前缀 + `Secure`，保持 `HttpOnly`、`SameSite=Lax`（现在的会话 Cookie 已是这套思路，只是补前缀）。

### 4.1 实施时的差异（2026-12-26）

- **没有新增 `provider: "pairing"`**：登录码是独立的注册/重设通道，由 `pairing.enabled` 控制，
  三个第三方 Provider 原样保留、降为可选；`/api/state` 用 `pairing.enabled` 告诉网页端是否显示登录码表单。
- **重设密码没有单设 `/account reset`**：`/account code` 对已注册玩家同样发码，`/api/pair` 发现账号已存在
  就走「换密码 + `revokeAll` + 发新会话」。少一个命令和一段时间窗，代价是「能拿到码」就等于「能改密」——
  与设计稿的信任根一致（能进服 = 是本人）。
- **恢复码挪到 P2**：本轮不生成恢复码，忘记密码且进不了游戏的人暂时只能等管理员处理。
  （2026-12-27 已补，见 4.2）
- **配对码 3 次错即作废**：码本身不含玩家信息、错码查不到条目，因此限错落在来源 IP 上（`pairing.max_attempts` / `pairing.window_seconds`）。
- **摘要用 HMAC 而不是加盐 SHA-256**：8 位码只有 40 bit，`codes.json` 泄漏后可被离线爆破；密钥放在 `config.json` 的 `pairing.code_secret`，不在同一个文件里。

### 4.2 P2 / P3 实施时的差异（2026-12-27）

- **恢复码 12 位、`XXXX-XXXX-XXXX` 分组、长期有效、每次使用即换新**，与设计稿一致；字符集是 Crockford Base32，
  `normalize` 做容错（`O→0`、`I/L→1`、`U→V`、忽略横线与大小写），所以玩家抄错形近字符还能救回来。
- **发放时机限定在「本人刚证明过身份」的四类场合**：用配对码建号、用配对码重设口令、用恢复码找回、
  管理员重置码改密——每次都覆盖旧码。设计稿只说「建号时发放、重设时换发」，实现上把「找回后」也算进去，
  否则用恢复码找回一次就等于把自己唯一的第二把钥匙用掉了。
- **`/account reset` 采用「管理员发码、玩家自己改密」**：管理员只拿到 8 位、5 分钟、一次性的改密权，
  看不到玩家的新口令；重置码带 `Purpose.RESET` 标记，**只对已有账号生效、绝不建号**，
  与配对码（`Purpose.PAIR`，可建号）在存储层就分开，`/api/reset` 收到配对码一律 401。
- **恢复码限错复用 `pairing.max_attempts` / `pairing.window_seconds`**：按「IP + 账号名」计，避免一个人试错
  拖累整站，也避免同 IP 轮流试不同账号；不新增配置段。
- **目录里没有明文 token**：`sessions.json` 只存 `SHA-256(token)` 与对外 8 位短 id（摘要前 8 位十六进制），
  短 id 无法反推 token，所以可以放心显示在页面上；旧格式明文行在启动时被就地换成摘要并重写。
- **网页端多了三块界面**：登录页「忘记密码（恢复码 / 管理员重置码）」、恢复码一次性展示卡（`/api/pair`、
  `/api/recover`、`/api/reset` 成功都走同一个卡片，点「我已抄好」才继续）、`/sessions` 设备页与大厅「登录设备」入口。

## 5. 安全边界（必须接受的取舍）

1. **信任根是「能进服」。** 离线模式（`online-mode=false`）且无外置登录时，任何人只要知道名字就能冒名进服，那么他也能拿到该名字的配对码——这不是本方案引入的洞，而是服务器准入本身的性质。正版校验或外置登录开到哪一级，网页身份的可信度就是哪一级。文档里要写清楚，别让服主误以为门户比服务器更严格。
2. **配对码是 bearer token。** 拿到码的人就能完成注册。对策：5 分钟、一次性、单次错误 3 次即作废、同 IP 10 次/10 分钟、全站异常触发日志告警（只记次数与 IP，不记码）。
3. **恢复码 = 第二把钥匙。** 只在建号与重置时显示一次，玩家自己保存；服务端只存哈希，丢了只能走游戏内 `/account reset`。
4. **不做邮箱、不做真 2FA。** 引入 SMTP 就把「零配置」这个唯一优势抵消掉了。
5. **网页登录不授予任何游戏内权限。** 它只解锁网页；OP 仍然只能是游戏内的 OP。

## 6. 分步实施（每步可独立上线）

| 阶段 | 内容 | 上线后可观测的变化 |
| --- | --- | --- |
| P1 | ✅ 已实施（2026-12-26）：`CodeStore` + `/account code` + `/api/pair` + `pairing.enabled` | 新服主不用配 OAuth 就能开注册；没有引入 `provider=pairing`，登录码与第三方 Provider 并存，后者降为可选 |
| P2 | ✅ 已实施（2026-12-27）：`/account reset <玩家名>` + 恢复码（建号/改密/找回/重置时发放，用一次即换） + `/account recover` + `POST /api/recover`、`/api/reset` | 忘记口令不再依赖服主：玩家自己能找回，实在不行管理员发一次性重置码 |
| P3 | ✅ 已实施（2026-12-27）：`GET /api/sessions`、`POST /api/sessions/revoke`、`/revoke-others` + `sessions.json` 只存 `SHA-256(token)` | 被盗号可自助踢下线；拿到 `sessions.json` 也拿不到可冒用的 Cookie |
| P4 | 邀请码 + `/account code` 的升级绑定 | 没客户端的人也能看聊天 |

P1 完成即可把 `PORTAL_YGGDRASIL_CONNECT.md` 降级为「可选」，README 的推荐路径改为「默认配对码，需要时再配 OAuth」。

## 7. 验收命令（实施后照抄执行）

```bash
# 1) 领码（测试服控制台投递，等价于玩家敲命令）
printf 'account code\n' > /home/user/work/server/mc-in
# 2) 用码注册（门户默认 8890）
curl -si -X POST http://127.0.0.1:8890/api/pair \
  -H 'Content-Type: application/json' -H 'Origin: http://127.0.0.1:8890' \
  -d '{"code":"K7QD-3M2F","password":"12345678"}' | head -20
# 3) 会话生效后能读聊天室
curl -s -b cookies.txt http://127.0.0.1:8890/chat/api/state
# 4) 同一码二次使用必须失败
# 5) 错码 3 次后该码作废
```

## 8. 与其他方案对比

| 方案 | 服主配置 | 玩家步骤 | 离线服可用 | 主要缺点 |
| --- | --- | --- | --- | --- |
| 现状：LittleSkin 设备码流 | 无（但要 LittleSkin 侧可用） | 进网页 → 跳转 → 确认 → 回跳 | ❌ | 依赖第三方，轮询限频 |
| 现状：LittleSkin 授权码流 | 注册应用 + secret + 回调 | 同上 | ❌ | 回调最容易配错 |
| 微软正版 | Azure 应用 + 重定向白名单 | 同上 | ❌ | 步骤最多 |
| 复用门户 SSO 给别的服 | 中心服维护账号 | 一次注册，各处通用 | ✅ | 只在有多服时划算，单服增加中心依赖 |
| **本方案：配对码 + 口令 + 恢复码** | **零** | **游戏里一条命令 → 网页敲码设口令** | ✅ | 信任根等于服务器准入强度 |

多服场景下本方案仍可叠加：各服门户各自建号，若以后真要做跨服统一，把 `AccountStore` 抽成共享存储即可，不冲突。
