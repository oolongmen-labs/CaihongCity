# 链路状态与实机测试清单

这份文档回答两件事：

1. **各条链路现在做到哪了**——按「产物 → 传输/服务 → 消费端」拆开，每一环标注状态与证据。
2. **哪些必须真人客户端测**——服务端能验证的（构建、命令、端口、日志、HTTP 200）不重复列。

状态口径：

| 标记 | 含义 |
|---|---|
| ✅ 已实现 | 代码完整，且服务端/测试服已跑过（命令、端口、日志、HTTP 响应） |
| 🟡 待实机 | 代码完整，只能靠客户端玩家验证（渲染、GUI、交互、包往返） |
| 🟠 部分 | 主体可用，但明确少了某一段 |
| ⛔ 未实现 | 只在文档/讨论里出现过 |

> 约定：每次功能改动，除了 README 的「变更记录」，这里的状态列也要跟着改；新增链路补一行，测完把 🟡 改 ✅ 并在「证据」里写实测环境。

---

## 一、链路状态

### 1. 网页门户：宿主与账号

```
玩家进服 ──[无账号提示]──> /account create <密码> ──> 一次性验证链接
                                                        │
浏览器 ──[验证身份]──> 门户建号/登录 ──> 会话 Cookie（默认 30 天）
```

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 部署形态自洽（只有网页端 / 只有模组 / 双端齐全） | ✅ 实测 | 只有网页端：四页 200、`/api/state` 与 `POST /api/login` 回 `503 no_backend`「没有配置登录功能」、`/dynmap/` 404 文本；只有模组：`/`、`/login`、`/chat/` 404 而 `/api/state`、`/chat/api/state` 200，无副作用；双端齐全：`/api/state` 200、`POST /api/pair` 401（无效码）、`POST /api/login` 401（错密码）、`/dynmap/` 200 |
| 单端口宿主（默认 `8890`） | ✅ 已实现 | `com.sun.net.httpserver` 单实例；门户与内置聊天室共用，测试服 `ss -ltn` 只见 8890 |
| 子模块注册与路由（`/map/`、`/chat/`） | ✅ 已实现 | `Portal.match()` 前缀分发；`/api/state` 返回已挂模块 |
| 注册（主路径）：游戏内登录码 | ✅ 实测 | `/account code` 发 8 位码（300 秒、一次性、每玩家一个、只私聊）→ `POST /api/pair` 建号并当场发 Cookie；`accounts.json` 里 `verified_via=pairing`；同一码二次使用 401 |
| 注册（可选）：`/account create` 一次性验证链接 | ✅ 已实现 | 账号存 `config/caihongcity-portal/accounts.json`（PBKDF2-HMAC-SHA256 + 随机盐）；启用登录码后降为可选 |
| 重设密码：同一个码 | ✅ 实测 | 账号已存在时 `/api/pair` 走 `changePassword` + `revokeAll(uuid)`，返回 `mode=reset`；实测旧密码 401、旧会话 Cookie `loggedIn:false`、新密码 200 |
| 登录码限错 | ✅ 实测 | 同 IP 错码 3 次后第 4 次 429（`pairing.max_attempts` / `pairing.window_seconds`） |
| 恢复码：长期凭据 + 每用一次即换新 | ✅ 实测 | 建号/改密/找回/管理员重置成功时下发 12 位码并只显示一次；`POST /api/recover {name,code,password}` 改密 + `revokeAll` + 换发新码。实测：12 位码带小写与无横线容错通过、错码与不存在账号同回 401 同文案、旧码再用 401、`accounts.json` 只存 `HMAC-SHA256(secret,"recovery:"+码)` |
| 管理员离线重置：`/account reset <玩家名>` | ✅ 实测 | 权限 2 发 8 位 5 分钟一次性 `RESET` 码（控制台 `account reset 空降玩家` 直接可用，中文名不需引号）；`POST /api/reset` 只对已有账号改密、**不建号**，用登录码冒充 401，成功后吊销全部会话并换发恢复码 |
| 会话管理：列表 / 踢单台 / 踢其它 | ✅ 实测 | `sessions.json` 只存 `SHA-256(token)` + 8 位短 id（旧明文启动时自动迁移，登录态保持）；`GET /api/sessions`、`POST /api/sessions/revoke {id}`、`/revoke-others`；踢掉另一台后其 Cookie 立即 401，踢当前这台被拒；网页端 `/sessions` 显示 `Chrome · Linux（当前这台）` 与 `浏览器 · iOS`，点「退出这台」后剩 1 台 |
| 改密：`/account change` + 会话全失效 | ✅ 已实现 | 启用登录码时游戏内直接生效并吊销全部会话；关闭时才走浏览器验证 |
| 只允许玩家本人在聊天栏输入 | ✅ 实测 | 四道：`execute`/`function` 包装（实测控制台 `execute run account code` 被拒并 WARN）→ 必须有玩家实体（实测控制台被拒）→ 名字必须等于角色名（挡 `execute as`）→ 必须有真实客户端连接（挡 FakePlayer） |
| 同源检查兼容网页端反代 | ✅ 实测 | 接受 `Host` / `X-Forwarded-Host` / `public_url` 三者之一；经 Node 宿主（3130）带 `Origin` 的 `POST /api/login`、`/api/pair` 200，伪造 `Origin` 仍 403 |
| 身份验证：Yggdrasil | 🟡 待实机 | LittleSkin / authlib-injector 需真实账号跑一次 |
| 身份验证：Microsoft 正版 | 🟡 待实机 | Azure 应用 + 公网 HTTPS 回调，见 `docs/MICROSOFT_LOGIN_SETUP.md` |
| 身份验证：LittleSkin 设备码流（`yggdrasil_connect`） | 🟡 部分实测 | 代码路径已用本地假 OIDC 跑通（start→pending→done，UUID 从 `selectedProfile` 取到）；真实 LittleSkin 端点已验（假 client 返回 `invalid_client`）；**缺真实 OAuth 应用走完整授权页**，见 `docs/PORTAL_YGGDRASIL_CONNECT.md` |
| 设备码流 ID 令牌验签（RS256/PS256/ES256） | ✅ 已自测 | 自签令牌验证通过；篡改 payload、`aud` 不符、`exp` 过期均被拒 |
| 模块自选登录拦截（`Portal.ensureLogin`） | ✅ 已实现 | 门户**不默认拦截**访客；模块在处理器开头调用时写 `Location: /login?next=<原地址>`，登录后回跳原页面 |
| 登录态全局共用 | ✅ 已实现 | 一个会话 Cookie 贯穿大厅、聊天室、地图工具等所有门户子页面，不各建一套 |
| 会话有效期可配（`session_days`，默认 30 天） | ✅ 已实现 | Cookie `Max-Age` 与服务端 `expiresAt` 同源，1–365 天；到期必须重新登录 |
| 会话落盘、重启不掉登录 | ✅ 实测 | `config/caihongcity-portal/sessions.json`（`600`，只存摘要）；2026-12-27 实测：旧格式明文 token 的服务端重启后文件被重写为摘要，原 Cookie 仍然有效（`/api/state` 登录态保持） |
| 服务端硬编码数值进配置 | ✅ 已实现 | 端口、会话天数、验证链接有效期、聊天记录上限等均在 `config/caihongcity-portal/config.json` 与各模块配置里 |
| 首页入口数据（`/api/state` 的 `modules`/`maps`/`links`） | ✅ 已实现 | 模组只出数据，渲染在网页端；实测 `modules` 含 `chat`、`maps` 含 dynmap/squaremap/mtr |
| 第三方模组提供网址 → 首页按钮 | ✅ 已实现 | `Portal.registerLink(id,title,url[,description])`；只收 `http(s)://` 或站内 `/` 路径，`javascript:`/`//host`/相对路径被拒并 WARN；同 id 后注册覆盖；服主也可在配置 `links` 手写 |
| 页面与样式 | ➡️ 已迁出 | 模组端已无 HTML/CSS；`/`、`/login`、`/verify`、`/chat/` 在模组端口一律 404，页面由 `CaihongCity-Website` 的 Node 宿主托管（实测 200） |

### 2. 地图反代：门户统一接管端口

```
浏览器 /dynmap/  ┐
浏览器 /squaremap/├─[门户 8890 反代]─> 后端（8123 / 8088 / 8888），无需登录
浏览器 /mtr/     ┘
```

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 目标探测与配置（`config/caihongcity-portal/proxy.json`） | ✅ 已实现 | 按已装模组自动探测；`backend` 手填优先 |
| dynmap 端口读取（`dynmap/configuration.txt` → `webserver-port`） | ✅ 已实现 | 测试服 8123 |
| squaremap 端口读取（`squaremap/config.yml` → `web.internal-webserver.port`） | ✅ 已实现 | 测试服 8088（8080 被其它服务占用） |
| MTR 原版地图（`config/mtr.json` → `server.webserverPort`） | ✅ 已实现 | 仅当装了 `mtr` 且**未装** `caihongcity_map` 时启用 |
| HTML 改写（补 `<base>` + 绝对路径前缀） | ✅ 已实现 | 三个前缀 base 分别为 `/dynmap/`、`/squaremap/`、`/mtr/` |
| 静态资源 / 瓦片 / 配置 / SSE 流式转发 | ✅ 已实现 | 全量 200；squaremap 地图瓦片正常渲染 |
| `%uXXXX` 世界名编码（dynmap 用 JS `escape()` 拼瓦片） | ✅ 已实现 | 转发前转标准 UTF-8 百分号编码，否则瓦片请求全被打回 400 |
| WebSocket 降级为轮询 | 🟠 部分 | 命中 `Upgrade: websocket` 返回 501 并提示可直连后端；玩家位置刷新频率下降 |
| 4xx 日志（`反代 <method> <url> → <status>`） | ✅ 已实现 | 排查地图空白先看这一行 |
| 地图出图（dynmap 全量渲染后） | 🟡 待实机 | 需 `dynmap fullrender <世界名>` 出瓦片后由人确认 |

### 3. 地图模块与线路图网页

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 接管 MTR 线路图网页（`caihongcity_map`） | ✅ 已实现 | 首页来源、`config.json`、换肤/整页替换见 `caihongcity-map/CUSTOMIZE.md` |
| 内嵌浏览器/OPanel 打开线路图 | 🟡 待实机 | 客户端内网页渲染需人看 |
| RMP 导入与渲染 | 🟠 部分 | 契约与分期见 `docs/RMP_IMPORT_DESIGN.md` |
| 主题（注入式改样式 / 整页替换） | 🟠 部分 | 边界见 `docs/TRANSIT_MAP_THEME.md` |
| 线路图工具监听与访问控制 | ✅ 已实现（待实机） | 工具固定绑 `0.0.0.0`，端口读 `tool.port`（默认 8899）；本机回环始终放行，其他 IP 需 `/caihongmap tool allow` 授权，7 天，存 `config/caihongcity-map/tool-access.json`；未授权 `/` 说明页、`/api/tool/*` 403 |
| 网页编辑文件（样式/页面） | ✅ 已移除 | `PageStore`、`/files` 读写、`login.html`、登录会话全删；用户直接放 `map/theme/` 或覆盖 `map/index.html` |
| OPanel 里的线路图查看 | ✅ 已实现（待实机） | 扩展只做只读页，嵌入 `:8888/caihong/index.html`；不注册路由、不依赖主模组类；工具本身不再兼容 OPanel |
| OPanel 装了但扩展缺失时的提示 | ✅ 已实现 | `OpanelCompat.missing()`：只对权限 ≥2 的玩家发提示；缺了只影响面板里的查看入口 |

### 4. 聊天接口（并入门户，`/chat/api/*`）

```
游戏聊天 ──> history.jsonl（最近 history_size 条，默认 1000）──> 网页 8890/chat/api/*
           └─> 控制台/游戏内显示不受影响（不拦截原版聊天）

网页发言 ──> history.jsonl ──> 逐个 sendMessage 给「发言当时在线」的玩家（进客户端聊天框）
                          └─> 不进服务器控制台（刻意不用 broadcast）
                          └─> 其余网页用户走 SSE 实时收到
```

聊天接口在 `caihongcity-portal` 的 `com.caihongcity.portal.chat` 包内，跟网页接口共用 8890 一个端口，没有独立进程、没有自己的监听。数据与配置仍留在 `config/caihongcity-chatroom/`（老服数据不动）；页面由网页端仓库托管。

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 并入门户、共用 8890 | ✅ 实测 | 合并后测试服 `ss -ltn` 只有 8890；启动日志 `门户已注册子模块 chat → /chat/`；`8891` 无监听 |
| `/chat/api/*` | ✅ 实测 | `/chat/api/state`、`/chat/api/messages?since=0`、`/chat/api/stream` 均 200；`/chat/` 与 `/chat/custom.css` 在模组端口 404（页面归网页端） |
| 游戏 → 网页镜像并落盘 | ✅ 已实现 | `config/caihongcity-chatroom/history.jsonl`，只留最近 `history_size` 条（默认 1000） |
| 网页发言 → 在线玩家 | ✅ 已实现（客户端显示待实机） | 存档后逐个 `player.sendMessage("[网页] <名字> 内容")`，不用 `broadcast`；测试服无人在线，只能验「调用不报错 + 控制台零命中」 |
| 网页发言不进控制台 | ✅ 实测 | 灌 120+ 条网页消息后 `grep -c` 消息正文在 `sl-chat*.log` 里为 0 |
| 记录上限裁剪 | ✅ 实测 | 临时把 `history_size` 设 30 起服：`stored=30`，再灌 120 条后 `stored=30`、`history.jsonl` 回落 30 行；`/caihong chat reload` 明确提示「改记录上限需重启」 |
| 分页 `?before=&limit=` | ✅ 实测 | `?limit=5` 回 5 条且 `hasEarlier=true`；`?before=5&limit=3` 回 #2–#4；`?since=` 增量仍可用 |
| 配置即时重读 | ✅ 实测 | `/caihong chat reload` 后 `cooldown_ms` 300→1000、`allow_guest_send` 开→关立即生效 |
| 游客发言开关 | ✅ 实测 | 关：`/chat/api/send` 403「访客发言已关闭，登录后才能发言」、输入框禁用；开：游客 200 落盘 `uuid` 为空 |
| 复用门户账号 | ✅ 已实现 | 身份取 `Portal.session(exchange)`；不再有昵称登录与 `8891` 独立模式 |
| 匿名只读 | ✅ 已实现 | 看历史永远不需要登录；`allow_guest_send=false` 时访客只读（`require_login_to_read` 已废弃，启动时迁移） |
| 控制台命令 `/caihong chat …` | ✅ 实测 | `url` / `stats` 回显正确（合并后修掉了 `%d` 占位符不替换的问题），`delete` 需权限 2 |
| 引用 `replyTo` | ✅ 实测 | 测试服：带 `replyTo` 的发言返回条目带 `replyTo`；`replyTo:9999`（不存在）静默降级为普通消息，返回 200 且不带 `replyTo` |
| 重复抑制 / 限流 | ✅ 实测 | 同内容连发第二条回「刚刚已经发过同样的内容」；换内容立刻回「发得太快了，稍等一下」（判断顺序：重复优先于限流） |
| 撤回（软删除 + 广播） | ✅ 实测 | 控制台 `caihong chat delete 1` → 网页 #1 正文变「该消息已被撤回」、引用它的 #2 引用块同步变灰；`history.jsonl` 追加 `{"op":"delete"}` |
| 经网页端反代提交 | ✅ 实测 | `ChatWeb.sameOrigin` 认 `Host`/`X-Forwarded-Host`/`public_url`；修前经 3142 的 `POST /chat/api/send` 一律 403「跨站请求被拒绝」，修后 200 |
| 网页端交互（引用条、@ 高亮、撤回样式、未读、断线横幅、字数） | ✅ 实测 | Chromium + CDP 真操作（测试服 8890 + 网页端 3142）：未读 1→2 与点击回底、杀网页宿主后断线横幅出现并在重启后自动恢复 |
| 标签底色 · 玩家头像平均 | ✅ 实测 | 服务端按 `avatar_url` 拉头像、`ImageIO` 求不透明像素平均色；测试用左黑右白 64×64 → `#7F7F7F`（白字），结果落 `config/caihongcity-chatroom/tag-colors.json`，重启不再重拉 |
| 标签底色 · 游客按 IP | ✅ 实测 | `127.0.0.1 → 222223`、`X-Forwarded-For: 123.45.67.89 → 4F657B`、`200.200.200.200 → EAEAEA`；发消息时写进记录 `tag_color`，之后 IP 变化不影响旧消息 |
| 标签文字黑白 | ✅ 实测 | 亮度 `0.299R+0.587G+0.114B` 与 `0x88` 比较：`#4F657B`（96）与 `#7F7F7F`（127）白字、`#EAEAEA`（234）黑字，浏览器 `getComputedStyle` 取到的 `color` 一致 |
| 在线 / 离线翻面 | ✅ 代码路径实测（真机待实机） | `/chat/api/state` 的 `onlineUuids` + SSE 命名事件 `presence`（连上即推一条，此后名单变化才推）；无玩家上线时名单恒空，网页端用调试钩子 `#debug` 手动注入名单验证翻面：注 `9bc15356…` 后 #286 从「离线」变「在线」，清空后回到「离线」；真实上下线的推送要等有人进服 |
| 网页端本地缓存 | ✅ 实测 | `localStorage` 的 `cc-chat-cache-v1` 最多 2000 条；服务端把 `history_size` 收到 30 条后刷新页面，本地仍显示 155 条（1–284 中的已见部分），顺序正确、无重复 |
| 上滑分页 + 有序插入 | ✅ 实测 | 空缓存首屏 60 条，滚到顶连翻两页 60→120→155（服务端最早 #130），全程 `seq` 严格升序、无重复，翻到头显示「已经是最早的消息了」；滚动位置按 `scrollHeight` 差值补偿，读者不会跳走 |
| 手机窄屏、真实皮肤头像 | 🟡 待实机 | 需要真人客户端/真机确认渲染与头像加载 |

### 5. 交通模块（骨架）

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 模块与配置目录 | ✅ 已实现 | `caihongcity-transit`，配置在 `config/caihongcity-transit/` |
| 线路/车站/调度玩法 | ⛔ 未实现 | 只到骨架 |
| 与 MTR / OPanel 对接 | ⛔ 未实现 | 待线路玩法落地 |

### 6. 货币（彩虹币）—— 2026-12-27 起为展品态

> 钢云纪元取消货币兼容、彩虹市要改成数据化抽象货币，本链路不再是「货币系统」，只剩物品展示。

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 面值 API / 跨模组契约 | ⛔ 已删除 | `api/CurrencyApi`、`compat/SteelCloudCompat`、`FirstJoinGrant` 全部移除 |
| 物品与钱包（展品） | ✅ 已实现 | 测试服日志 `CaihongCity currency in exhibit mode …`、`Done (…)`；`summon caihongcity:chb` / `caihongcity:wallet` 成功 |
| NBT 兼容（`Denomination` / `Contents`） | ✅ 已实现 | `data get entity` 读回写入值完全一致，旧存档无需迁移 |
| 贴图与 CustomModelData | 🟡 待实机 | 各面额视觉验收（未变） |

### 7. 跨仓库兼容（钢云纪元 / 瓶盖模组）

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| loader 口径统一（`>=0.16.10`） | ✅ 已实现 | 三个仓库一致 |
| 材料/价格/白名单跨模组登记 | ✅ 已实现 | 钢云侧 `PriceTableExtension` 等接口 |
| 三套货币互不兑换 | ✅ 已实现 | 彩虹币 / 辉夜石 / 绿宝石隔离 |

### 8. 存档与配置迁移

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 旧配置目录自动迁移 | ✅ 已实现 | 见 `caihongcity-map` 迁移逻辑 |
| 测试版存档兼容 | ⛔ 不做 | 0.x 任意改布局 |
| 正式版之后向前兼容 | ⛔ 未开始 | 正式版落地时才写版本字段 |

### 9. 构建与交付

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 多模块 Gradle 构建（`remapJar`） | ✅ 已实现 | `JAVA_HOME=<jdk17> ./gradlew :<module>:remapJar` |
| 模块 jar 可直接丢进 `mods/` | ✅ 已实现 | 测试服实测加载 |
| 门户为可选前置（不写 `depends`） | ✅ 已实现 | 没装门户时各模块退回自己端口 |

### 10. 控制台汉化（ServerLang 兼容）

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 三个服务端模块的命令文案改 key + 兜底 | ✅ 已实现 | 门户 14 条、聊天室 4 条（并入门户后同包注册）、地图 2 条 |
| 反射注册语言表（不硬依赖） | ✅ 已实现 | `fabric.mod.json` 只写 `recommends`；未装时返回 0 |
| 未装 ServerLang 回退中文 | ✅ 实测 | 测试服控制台 `caihong chat url` → `聊天室：http://localhost:8890/chat/` |
| 装 ServerLang 切 `en_us` / `zh_cn` | ✅ 实测 | `Chatroom: http://…` 与 `聊天室：http://…` 双向通过 |
| `serverlang missing` 不含本模组 key | ✅ 实测 | 切语言后 `No missing translation keys recorded since startup.` |
| 对齐 serverlang `ff5927b`（API 0.2：包名 `com.lamian.*`、删歧义 `translate`、新增 `registerAll`） | ✅ 已复验 | 三个模块启动日志 `已向 ServerLang（API 0.2）注册 28 / 2 / 4 条…`，`/serverlang set en_us` 后 `caihong chat url` → `Chatroom: http://…` |
| 旧版 serverlang（`0f0554c`，`io.github.railwayloverlm.*`，无 `registerAll`） | ✅ 已实测 | 换回旧 jar 后日志为 `已向 ServerLang（API 0.1）注册 28 条…`，逐 key 注册分支生效，输出仍正确 |
| 新版 serverlang 的 Architectury 硬依赖 | ℹ️ 外部 | 装 0.2 起的 serverlang 必须同时装 Architectury API 9.2.14，否则 Loader 拒绝启动；我们仍只 `recommends` |
| 日志行（`LOGGER.info`）跟随控制台语言 | ⛔ 不做 | ServerLang 只钩命令输出链，SLF4J 日志不在其范围 |
| 玩家客户端显示英文 | ⛔ 不做 | 玩家一般不装服务端模组，按兜底显示中文，与原行为一致 |

> 详细说明与复验命令见 [`SERVERLANG_COMPAT.md`](SERVERLANG_COMPAT.md)。

---

## 二、实机测试清单

> 只列客户端才能验证的项；服务端已验的（构建、端口、HTTP 响应、日志）不重复。

### P0 不测就可能坏 / 影响核心体验

**门户**
- [ ] `/account create` 链接在浏览器打开、验证后能登录
- [ ] 登录后刷新页面会话仍在，30 天有效
- [ ] 改密后旧标签页被踢出

**地图反代**
- [ ] `/dynmap/` 瓦片出图（先 `dynmap fullrender <世界名>`）
- [ ] `/squaremap/` 世界切换、玩家面板
- [ ] `/mtr/` 打开后线路图可见（未装彩虹市地图时）
- [ ] 未登录可直接访问三个前缀

**聊天室**
- [ ] 游戏里发言 1 秒内出现在网页
- [ ] Enter 发送、滚动到底部跟随
- [ ] 手机窄屏不横向溢出

### 设备码登录（`provider=yggdrasil_connect`）

前置：服主自己的 LittleSkin OAuth 应用 + 设备码流白名单，`client_id` 已填入配置。

| # | 操作 | 预期 |
|---|---|---|
| D1 | 启动服务器 | 日志 `验证方式 LittleSkin（可用）`；`config.json` 出现 `yggdrasil_connect` 整块（缺键自动补） |
| D2 | 未填 `client_id` 时执行 `/account create` | 聊天框提示没配置验证方式，不生成链接 |
| D3 | 填错 `client_id` 后打开验证链接 | 页面提示「LittleSkin 不认这个 OAuth 应用（Client was not found or not whitelisted）」 |
| D4 | 正常填 `client_id`，打开验证链接 | 页面出现 8 位验证码 + 「前往 LittleSkin 授权」按钮，**没有密码输入框** |
| D5 | 点按钮跳 LittleSkin，登录并勾选授权、选中本角色 | 回到门户后 ≤20 秒自动变「验证成功」，无需刷新 |
| D6 | 授权时故意选另一个角色 | 提示「授权的 LittleSkin 角色与游戏角色不匹配」，链接作废（计入 5 次机会） |
| D7 | 设备码页面停留超过 300 秒再授权 | 页面提示「验证码已过期，请刷新页面重新获取」 |
| D8 | 授权页点取消 | 页面提示「你取消了授权」，链接作废 |
| D9 | 断网 10 秒再恢复 | 页面显示「x 秒后重试」并自动恢复轮询 |
| D10 | 用 `/account change` 走同一流程 | 改密成功，旧会话立即失效，需重新登录 |
| D11 | 浏览器 Network 面板观察空闲期 | 约每 20 秒一个 `/api/device/poll?wait=1` 请求（不是每 5 秒） |
| D12 | 登录后重启服务端，刷新页面 | 仍是登录状态（`sessions.json` 生效） |
| D13 | `flow=code` 启动 | 日志「LittleSkin 登录方式：授权码流」；`/api/state` 里 `deviceFlow=false`；验证页是按钮而不是验证码框 |
| D14 | 授权码流点「使用 LittleSkin 账号登录」 | 302 到 `littleskin.cn/oauth/authorize`，带 `client_id`、`redirect_uri`、`state`、`scope` |
| D15 | 在 LittleSkin 页登录并选本角色 | 回调 `/api/browser/callback?code=…&state=…`，门户自动换令牌并显示「验证成功」 |
| D16 | 回调地址与应用里登记的不一致 | 门户提示「登录请求已过期或不是本站发起的」或授权页报回调不合法 |

### P1 边界与回归

- [ ] 只装门户不装地图：首页不出现「地图入口」
- [ ] 装了彩虹市地图时 `/mtr/` 不出现（避免两套地图打架）
- [ ] 后端端口改掉后重启，反代跟着走（不用改门户配置）
- [ ] 后端没起来时页面显示 502 提示页而不是白屏
- [ ] WebSocket 被降级后，玩家位置仍会刷新（轮询）
- [ ] 客户端内嵌网页（OPanel）打开线路图正常

### P2 顺手看

- [ ] 彩虹币各面额贴图与钱包界面
- [ ] 中文世界名（如「蛋市」）在三个地图页都能正常出图
- [ ] 玩家执行 `/account`、`/caihong chat url` 看到中文（兜底生效）；控制台装 ServerLang 后切英文仍正常

---

## 三、实测记录（测完往这里填）

| 日期 | 环境（模块 / 是否门户 / 是否彩虹市地图） | 结果 | 备注 |
|---|---|---|---|
| 2026-12-10 | 测试服：门户 + dynmap 3.7 + squaremap 1.2 + MTR 4.0.5，无彩虹市地图 | 通过 | 三个前缀 200；squaremap 出图；dynmap 待全量渲染 |
| 2026-12-12 | 测试服：门户 + 聊天室 + 地图 + serverlang 0f0554c | 通过 | `/lobby`、`/login`、302 回跳、`/chat/` 页面均 200；控制台 `zh_cn`/`en_us` 双语通过 |
| 2026-12-12 | 测试服：门户 + 聊天室 + 三张地图 | 通过 | 大厅渲染 5 个按钮（聊天室、Dynmap、Squaremap、MTR、外部「线路图工具」）；配置 `links` 中 `javascript:` 项被拒绝并 WARN；旧版 `pages/lobby.html` 被识别为未修改并自动升级；「退出登录」在未登录时正确隐藏 |
| 2026-12-12 | 门户长轮询 + 会话持久化（类级自测 + 测试服启动） | 通过 | 会话写盘/重启读回/吊销/过期过滤均正确；设备码过期条目被清理；测试服 `provider=yggdrasil` 启动正常、`/api/device/poll` 立即返回不挂起；MTR loot table 报错与本次无关 |
| 2026-12-12 | 测试服：门户 `provider=yggdrasil_connect`（假 `client_id`） | 部分通过 | `/api/state` 返回 `provider.id=yggdrasil_connect`、`deviceFlow=true`；`/verify` 页面含设备码界面；无有效 token 时 `/api/device/start` 返回「链接无效或已过期」。真实授权页未测（无真实 OAuth 应用） |
| 2026-12-26 | 测试服：游戏内登录码端到端 | 通过 | 控制台 `account code` / `execute run account code` 均被拒；伪造码（按 `code_secret` 算 HMAC 写入 `codes.json`）→ `/api/pair` 200 `mode=create` + Cookie 有效 + `/api/state` 登录态 + `/chat/api/state` 200；重放同码 401；错码 3 次后 429；新码 `mode=reset`、旧密码 401、旧会话失效、新密码 200；经网页端 3130 提交同样 200 |
| 2026-12-26 | 测试服：网页接口（去页面）+ 网页端 3120 | 通过 | 模组端 `/`、`/login`、`/verify`、`/chat/`、`/custom.css`、`/portal-api.js` 全 404；`/api/state`、`/chat/api/state`、`/chat/api/messages` 200；`/dynmap/` 反代 200；经网页端 3120 访问页面、`/api/state`、`/chat/api/state`、`/dynmap/`、`/healthz` 均 200 |
| 2026-12-26 | 测试服：门户（含内置聊天室）+ 地图 + 三张地图反代 + serverlang 0.2 | 通过 | 只装 `caihongcity-portal` 一个彩虹市网页模组：`ss -ltn` 只见 8890（8891 无监听），`/`、`/chat/`、`/chat/api/state`、`/chat/api/messages?since=0`、`/chat/custom.css` 均 200；`/api/state` 的 `modules` 含 `chat`；未登录 `POST /chat/api/send` 返回 403；控制台 `caihong chat url` / `stats` 回显正确（修掉 `%d` 不替换） |
| 2026-12-27 | 测试服：网页接口 8890 + 网页端 3142（Chromium CDP） | 通过 | 聊天双向、不进控制台：网页发言存档并逐个 `sendMessage` 给在线玩家（当时 0 人，只能验「不报错 + 日志零命中」）；游客关 403 / 开 200；`?limit=5`、`?before=5&limit=3` 分页与 `hasEarlier` 正确；`history_size=30` 起服灌 120 条仍剩 30 条；`/caihong chat reload` 即时改冷却与访客开关；网页端空缓存首屏 60 → 连续上滑 120 → 155 无重复升序，服务端裁掉后本地缓存仍完整、顺序正确 |
| 2026-12-27 | 测试服：网页接口 8890 + 网页端 3142（Chromium CDP） | 通过 | 身份色标签：玩家 `#7F7F7F`（左黑右白头像）、游客 `#4F657B` / `#EAEAEA` / `#222223`，文字黑白按亮度切换；`tag-colors.json` 落盘；SSE 连上首条 `event: presence`；`#debug` 钩子手动注入在线名单验证「在线↔离线」翻面 |
| 2026-12-27 | 测试服：网页接口 8890 + 网页端 3143/3144（纯网页端，Chromium CDP） | 通过 | 三条离线提示语：登录页按「登录」弹自制弹窗「服务器未配置游戏接口，请联系服务器管理员解决」；3143（`--guest-send on`）聊天页「您只能通过访客身份发言」、3144（`off`）「您无法发言，只能查看历史信息」，两态输入框均 `disabled` |
| 2026-12-27 | 测试服：线路图工具 8899 + 示例页 8888（Chromium CDP） | 通过 | 原生控件清零：工具页 8 个下拉由自带 `searchify` 接管（`ccUI.sel` 0 个）、4 处确认弹自制框；示例页 5 个原生下拉全部换肤、浅色菜单 `rgb(255,255,255)`、选中写回 `#rmpStyleSel.value`；两页无脚本报错 |
| 2026-12-27 | 测试服：货币模块清空为展品态（仅 `caihongcity-currency` 新装） | 通过 | 起服日志 `CaihongCity currency in exhibit mode: chb=caihongcity:chb wallet=caihongcity:wallet ladder=[100, 50, 20, 10, 5, 1] (no economy API, no cross-mod compatibility, no first-join grant)`、`Done (…)!`、无异常；控制台 `summon` 出 `caihongcity:chb`（`tag:{Denomination:50b,CustomModelData:50}` 解析为 50）与 `caihongcity:wallet`（`Contents:[{currency:"caihongcity:chb",id:"caihongcity:chb",denom:100,count:5}]`）均成功，`data get entity` 读回与写入一致 |
