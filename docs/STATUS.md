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
| 单端口宿主（默认 `8890`） | ✅ 已实现 | `com.sun.net.httpserver` 单实例；测试服 `ss -ltn` 见 8890 |
| 子模块注册与路由（`/map/`、`/chat/`） | ✅ 已实现 | `Portal.match()` 前缀分发；`/api/state` 返回已挂模块 |
| 注册：`/account create` 一次性验证链接 | ✅ 已实现 | 账号存 `config/caihongcity-portal/accounts.json`（PBKDF2-HMAC-SHA256 + 随机盐） |
| 改密：`/account change` + 会话全失效 | ✅ 已实现 | 改密后旧 Cookie 直接失效 |
| 只允许玩家本人在聊天栏输入 | ✅ 已实现 | 控制台 / 命令方块 / `execute as` 一律拒绝 |
| 身份验证：Yggdrasil | 🟡 待实机 | LittleSkin / authlib-injector 需真实账号跑一次 |
| 身份验证：Microsoft 正版 | 🟡 待实机 | Azure 应用 + 公网 HTTPS 回调，见 `docs/MICROSOFT_LOGIN_SETUP.md` |
| 身份验证：LittleSkin 设备码流（`yggdrasil_connect`） | 🟡 部分实测 | 代码路径已用本地假 OIDC 跑通（start→pending→done，UUID 从 `selectedProfile` 取到）；真实 LittleSkin 端点已验（假 client 返回 `invalid_client`）；**缺真实 OAuth 应用走完整授权页**，见 `docs/PORTAL_YGGDRASIL_CONNECT.md` |
| 设备码流 ID 令牌验签（RS256/PS256/ES256） | ✅ 已自测 | 自签令牌验证通过；篡改 payload、`aud` 不符、`exp` 过期均被拒 |
| 大厅页 `/lobby`（`/` 也指向大厅）整页可替换 | ✅ 已实现 | `PortalConfig` 的 `pages.lobby`；模板 `caihongcity_portal/web/lobby.html`；大厅列出已挂子页面与地图入口，带「前往登录」按钮 |
| 登录页 `/login` 整页可替换 | ✅ 已实现 | `pages.login`；样式与文案全在模板里，换文件即可改 |
| 模块自选登录拦截（`Portal.ensureLogin`） | ✅ 已实现 | 门户**不默认拦截**访客；模块在处理器开头调用时写 `Location: /login?next=<原地址>`，登录后回跳原页面 |
| 登录态全局共用 | ✅ 已实现 | 一个会话 Cookie 贯穿大厅、聊天室、地图工具等所有门户子页面，不各建一套 |
| 会话有效期可配（`session_days`，默认 30 天） | ✅ 已实现 | Cookie `Max-Age` 与服务端 `expiresAt` 同源，1–365 天；到期必须重新登录 |
| 会话落盘、重启不掉登录 | 🟡 部分实测 | `config/caihongcity-portal/sessions.json`（`600`）；类级自测通过（写盘/重启读回/吊销/过期过滤），**未在真实登录后重启服务端验证** |
| 服务端硬编码数值进配置 | ✅ 已实现 | 端口、会话天数、验证链接有效期、聊天记录上限等均在 `config/caihongcity-portal/config.json` 与各模块配置里 |
| 首页按钮：子页面 / 地图入口 / 其他入口 | ✅ 已实现 | 大厅按 `modules`/`maps`/`links` 渲染按钮卡片；子页面带需登录角标，外部链接新标签打开；实机见过 5 个入口（聊天室 + 3 地图 + 1 外部） |
| 第三方模组提供网址 → 首页按钮 | ✅ 已实现 | `Portal.registerLink(id,title,url[,description])`；只收 `http(s)://` 或站内 `/` 路径，`javascript:`/`//host`/相对路径被拒并 WARN；同 id 后注册覆盖；服主也可在配置 `links` 手写 |
| 内置页按哈希智能升级 | ✅ 已自测 | 首次写 `pages/.<名>.bundled`；未改过自动升级（测试服日志「已升级到新版」），改过则保留并提示；旧版大厅页哈希在兼容白名单里 |
| 大厅/登录页视觉与窄屏表现 | 🟡 待实机 | 已交付模板与截图验证过一遍，仍需真机看字号、按钮位置与手机宽度 |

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

### 4. 聊天室

```
游戏聊天 ──[单向]──> history.jsonl（最近 1024 条）──> 网页 /chat/
网页发言 ──[不回传]──> 仅网页可见，不写服务端日志
```

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 游戏 → 网页镜像并落盘 | ✅ 已实现 | `config/caihongcity-chatroom/history.jsonl`，只留最近 1024 条 |
| 网页发言不回传游戏 | ✅ 已实现 | 单向是硬规则，非开关 |
| 装门户挂 `/chat/` 并复用账号 | ✅ 已实现 | 未装门户时自带 `8891`，昵称登录 |
| 匿名只读 | ✅ 已实现 | 两种模式都允许 |
| 页面样式、Enter 发送、滚动跟随、手机窄屏 | 🟡 待实机 | 已交付 jar，浏览器体验待用户确认 |

### 5. 交通模块（骨架）

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 模块与配置目录 | ✅ 已实现 | `caihongcity-transit`，配置在 `config/caihongcity-transit/` |
| 线路/车站/调度玩法 | ⛔ 未实现 | 只到骨架 |
| 与 MTR / OPanel 对接 | ⛔ 未实现 | 待线路玩法落地 |

### 6. 投影仪

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 方块注册、配方、白名单 | ✅ 已实现 | 见 `caihongcity-projector/README.md` |
| 挖掘掉落（`requiresCorrectToolForDrops` + 镐标签） | ✅ 已实现 | 已修复并推送 `main` |
| 资源包图片与渲染表现 | 🟡 待实机 | 客户端视觉验收 |
| 第三方许可（`NOTICE.md`） | ✅ 已实现 | 分发 jar 前必看 |

### 7. 货币（彩虹币）

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 面额阶梯 + NBT `Denomination` | ✅ 已实现 | 见 `docs/CURRENCY_API.md` |
| 钱包格式与跨模组契约 | ✅ 已实现 | 钢云纪元复用同一套 |
| 与钢云纪元互认（`registerOrReuse`） | ✅ 已实现 | 两边都不重复注册 |
| 贴图与 CustomModelData | 🟡 待实机 | 各面额视觉验收 |

### 8. 跨仓库兼容（钢云纪元 / 瓶盖模组）

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| loader 口径统一（`>=0.16.10`） | ✅ 已实现 | 三个仓库一致 |
| 材料/价格/白名单跨模组登记 | ✅ 已实现 | 钢云侧 `PriceTableExtension` 等接口 |
| 三套货币互不兑换 | ✅ 已实现 | 彩虹币 / 辉夜石 / 绿宝石隔离 |

### 9. 存档与配置迁移

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 旧配置目录自动迁移 | ✅ 已实现 | 见 `caihongcity-map` 迁移逻辑 |
| 测试版存档兼容 | ⛔ 不做 | 0.x 任意改布局 |
| 正式版之后向前兼容 | ⛔ 未开始 | 正式版落地时才写版本字段 |

### 10. 构建与交付

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 多模块 Gradle 构建（`remapJar`） | ✅ 已实现 | `JAVA_HOME=<jdk17> ./gradlew :<module>:remapJar` |
| 模块 jar 可直接丢进 `mods/` | ✅ 已实现 | 测试服实测加载 |
| 门户为可选前置（不写 `depends`） | ✅ 已实现 | 没装门户时各模块退回自己端口 |

### 11. 资源助手（客户端补资源）

```
清单 URL ──[HTTPS]──> 客户端拉 JSON（+ .sig 验签）──> 比对本地 SHA-1 ──> 玩家勾选 ──> 增量下载
                                                      └─ 落盘必须在本版本文件夹内（硬边界）
```

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 托管工具 `scan` 生成清单 | ✅ 已实现 | `tools/assets-host` 单文件 JDK17；两次 `scan` 的 sha1 一致（自测） |
| `serve` 只读 HTTP（`Range` / `ETag` / 禁目录列表） | ✅ 已实现 | `curl -r 0-9` 返回 206、`/../priv.key` 返回 404（自测） |
| Ed25519 签名与验签 | ✅ 已实现 | `keygen` → `--sign-key` → 独立程序验签 `true`，篡改一字节 `false`（自测） |
| 客户端拉清单与验签 | 🟡 待实机 | 需真人进游戏看日志 `清单签名校验通过` / `签名校验失败，拒绝使用` |
| 三个入口（标题 / 物品栏 / `/caihong assets`） | 🟡 待实机 | 按钮用 `ScreenEvents.AFTER_INIT`，无 Mixin；**入口按钮已抬到 `height-46`**，避开标题屏左下角 `height-10` 的版本号那行，遮挡需人看 |
| 默认示例清单（`manifest_url` 留空时） | ✅ 已实现 | 兜底地址 = 仓库 `caihongcity-assets/examples/manifest.json`；示例条目指向 Modrinth 资源包，已 `curl` 实测可下载且 sha1 与清单一致 |
| 勾选列表与默认勾选 | 🟡 待实机 | 默认＝合规且本地缺失；滚轮翻页手感需人看 |
| 增量下载与落盘位置 | 🟡 待实机 | 判据：文件落在 `versions/<版本>/` 对应路径，`sha1sum` 与清单一致 |
| 断点续传 | 🟡 待实机 | 判据：杀进程后留 `.part`，重开日志出现 `从 N 字节处续传` |
| 越界硬拒绝 | 🟡 待实机 | 判据：`../evil.txt` 整份拒绝；磁盘外层不出现任何新文件 |
| 不合规仅提示 | 🟡 待实机 | 关掉 `allow_mods` 后 `mods/*.jar` 标 ⚠ 但仍可下载 |

> 逐条用例、预期与排错见 [`ASSETS_HELPER_TESTING.md`](ASSETS_HELPER_TESTING.md)。

### 12. 控制台汉化（ServerLang 兼容）

| 环节 | 状态 | 说明 / 证据 |
|---|---|---|
| 三个服务端模块的命令文案改 key + 兜底 | ✅ 已实现 | 门户 14 条、聊天室 1 条、地图 2 条 |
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

- [ ] 投影仪放置、资源包图片显示、破坏掉落
- [ ] 彩虹币各面额贴图与钱包界面
- [ ] 中文世界名（如「蛋市」）在三个地图页都能正常出图
- [ ] 资源助手：清单加载、勾选下载、断点续传、越界拒绝（详见 `ASSETS_HELPER_TESTING.md`）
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
| | | | |