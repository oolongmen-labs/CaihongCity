# CaihongCity

彩虹市：创造模式城建整合包的多模块子母项目（货币模块已于 2026-12-27 清空为展品态）。

> 本文件为双语：上半为中文，English version below；更新日志只保留中文，放在文件最末尾。

## 模块

| 模块 | id | 职责 |
| --- | --- | --- |
| 货币 | `caihongcity-currency` | **展品态（2026-12-27 清空）**：只留彩虹币与钱包两个物品、贴图与提示框，让旧存档照常可用；不再提供货币 API、不与其它模组互通、不再发启动资金。彩虹币后续改为数据化抽象货币，见 [`docs/CURRENCY_API.md`](docs/CURRENCY_API.md) 顶部的作废说明 |
| 地图 | `caihongcity-map` | MTR 4.0.5 附属模组：把 MTR 网页线路图整页替换为可自定义页面，含 RMP 导入与两图车站绑定，见 [`caihongcity-map/README.md`](caihongcity-map/README.md) |
| 地图 · 线路图工具（OPanel 扩展） | `caihongcity-map-opanel` | 把线路图工具作为一页挂进 OPanel 仪表板；未装 OPanel 时由地图模组的独立端口提供同一套功能 |
| 交通 | `caihongcity-transit` | 独立子模组：只管交通玩法，与地图**互不依赖**；当前为骨架，见 [`caihongcity-transit/README.md`](caihongcity-transit/README.md) |
| 网页接口 | `caihongcity-portal` | 专用服务端的**网页数据后端**：单端口 8890，只出 `/api/*` 与 `/chat/api/*`（账号、会话、聊天记录、SSE），并反代 dynmap / squaremap / MTR；**模组内不带任何页面**，界面与样式在 [`CaihongCity-Website`](https://github.com/oolongmen-labs/CaihongCity-Website)，见 [`caihongcity-portal/README.md`](caihongcity-portal/README.md)、[`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md) |

后续模块（待建）：城市、商业。

## 彩虹币

> **已作废（2026-12-27）**：钢云纪元取消了与彩虹市的货币兼容，彩虹市本身是创造模式城建整合包，彩虹币将改成「抽象数据」而不是物品。因此货币模块已清空：删掉面值 API（`api/CurrencyApi`）、钢云兼容层（`compat/SteelCloudCompat`）、开局发放（`FirstJoinGrant` / `GrantedPlayersState`）。下面这段保留原文，只作历史参考；现存物品与钱包仅作**展品**，旧存档照常能开能取。

- 物品 ID：`caihongcity:chb`（Mc 的 Identifier 强制小写，**不能**写成 `caihongcity:CHB`），代码常量名仍用 `CHB`
- 面额：阶梯 **100 / 50 / 20 / 10 / 5 / 1**，单张默认 100；面额写在物品栈 NBT `Denomination`，阶梯外的值按 0 处理
- 命名空间固定在 `caihongcity`，不借用钢云纪元的命名空间

## 与钢云纪元的兼容

> **已取消（2026-12-27）**：这一节描述的互通已随货币模块清空一起移除，下方内容仅作历史参考。

- 两边共用物品 id `caihongcity:chb`：装了 `caihongcity-currency`，钢云纪元不再重复注册彩虹币；彩虹市注册前也会先查注册表，已被注册就直接复用
- 面额阶梯、NBT 键（`Denomination`）与钢云 `RainbowCurrency` 逐值一致；新增面额必须两边同时改
- 钱包条目格式与钢云 `SteelWalletItem` 一致（`Contents: [{currency, id, denom, count}]`），两个钱包可同时存在、内容语义一致
- 开局发放：首次进服 1 个钱包 + 50 张 100 面额（合计 5000），幂等记在存档；装钢云纪元时让位给钢云发放，不发两份
- 功能对齐钢云纪元：钱包右键打开 9×3 箱格界面（格子直接拖放、实时写回 NBT）、彩虹币/钱包物品提示框显示面额与内容物、彩虹币按面额分级贴图（越高越深）、创造标签页列出全部 6 种面额
- 初始化顺序不保证：钢云先跑会读不到物品而跳过 CurrencySpec 注册。彩虹市为此在初始化末尾与 `SERVER_STARTING` 各补注册一次（`compat/SteelCloudCompat`，反射调用钢云公开 API，已存在则跳过）

## 地图

`caihongcity-map` 是给 MTR 4.0.5（Fabric 1.20.1）做的附属模组，不是 fork：

- 访问 `http://<服务器>:8888/` 即由自定义页面接管，其余 MTR 网页资源与 API 不受影响
- **装好即用**：不放任何文件时首页默认就是内置的彩虹市页面；`config/caihongcity-map/config.json` 的 `default_page` 可切回 MTR 原版页
- 启动时自动生成自定义指引（`map/README.md`、`map/CUSTOMIZE.md`）与内置页面源文件（`map/examples/index.html`），并在控制台打印地址、当前来源与文件路径
- 附带二维 SVG 线路图示例：四档线型可见性、换乘样式、深浅色、维度切换、搜索、站点面板（到站/经过线路）、线路面板
- **不依赖 WebGL**，没有 GPU 的机器也能正常显示
- 自定义方式（换肤 / 整页替换 / 改随包默认）见 [`caihongcity-map/CUSTOMIZE.md`](caihongcity-map/CUSTOMIZE.md)
- 当前尚未实现：玩家层、方向规划；4.0.5 只有 8 种线路类型（无 bus，bus 为 4.1 预留）

## 交通（骨架）

`caihongcity-transit` 从原「彩虹市：交通」里拆出来，**不依赖地图**，地图也不依赖它：

- 只保留 `ModInitializer` 入口与独立配置目录 `config/caihongcity-transit/`，装不装都不影响地图
- 玩法（列车运行、票务、换乘等）后续按玩家操作链路逐条实现，先在模块内落地再接数据
- 文件名不再冲突：地图是 `caihongcity-map-<ver>.jar`，交通是 `caihongcity-transit-<ver>.jar`

> 旧版 `caihongcity-transit-0.1.0.jar`（拆分前）实际是地图：升级时删掉旧 jar，装 `caihongcity-map`。
> 首次启动会把旧配置目录（含 `map/`）整体迁到 `config/caihongcity-map/`，绑定、页面、历史一步不丢；
> `/caihongtransit` 命令保留为 `/caihongmap` 的别名。拆分后的新交通是独立骨架，配置在 `config/caihongcity-transit/`。

## 网页门户

`caihongcity-portal`（id `caihongcity_portal`）是「网页接口」：**只出数据、不带页面**，页面与样式在 [`CaihongCity-Website`](https://github.com/oolongmen-labs/CaihongCity-Website) 里由 Node 宿主托管，并通过 `/api/*` 反代回来。它是地图这类「要开网页」模组的**可选前置**，**只支持专用服务端**。没装网页接口时，地图仍按自己的 `8888` 页面独立工作；它不会写进地图的 `depends`：

- 统一成一个后端端口（默认 `8890`）与一套登录态；接口按前缀分（`/api/*`、`/chat/api/*`），页面按路径分（`/`、`/login`、`/verify`、`/chat/`）但都归网页端
- 账号先注册后登录：进服没有账号会在聊天框收到中英双语提示，输入 `/account create <密码>` 生成一次性验证链接；
  浏览器里用服务器实际使用的身份（LittleSkin / authlib-injector / 其他 Yggdrasil）验证，UUID 与游戏角色一致才建号
- 改密 `/account change <旧密码> <新密码>`，同样要浏览器二次验证；改密后该账号所有网页会话立即失效
- `/account` 只能由玩家本人在聊天栏直接输入；控制台、命令方块、`execute as` 一律拒绝
- **首页入口由数据驱动**：模组不渲染页面，只在 `/api/state` 里给 `modules`（子页面与是否需登录）、`maps`（地图前缀）、`links`（其他入口）；第三方模组可用 `Portal.registerLink(id, title, url[, description])` 挂入口，服主也可在配置 `links` 里手写（只接受 `http(s)://` 或站内 `/` 路径）。大厅、登录、验证、聊天四个页面由网页端仓库渲染
- **需要登录的页面由模块自己决定**：门户**不默认拦截**访客，`Portal.registerModule(id, title, path, true, handler)` 的 `true` 只是大厅上的「需登录」角标；要拦的模块在处理器开头调 `Portal.ensureLogin(exchange)`，未登录就 302 到 `/login?next=<原地址>`，登录成功后自动回跳，`next` 只认站内 `/` 开头路径。所有页面共用同一个 `cc_portal` Cookie，登录态天然一致
- 账号存 `config/caihongcity-portal/accounts.json`（PBKDF2-HMAC-SHA256，随机盐）；网页登录默认 **30 天**（`session_days` 按天可改，1–365），会话落盘在 `config/caihongcity-portal/sessions.json`，**服务端重启不掉登录**；改密会立刻吊销该账号全部会话
- 登录限速、验证链接次数、端口与 `public_url` 都在 `config/caihongcity-portal/config.json`：`login_max_attempts`、`login_window_seconds`、`pending_max_attempts`、`port`、`public_url`（填**网页端**对外地址）；老配置升级时缺失的新键会自动补写，`pages.*` 已废弃、留着不读
- 验证方式三选一：`provider=yggdrasil`（LittleSkin / authlib-injector，门户代填密码）、`provider=yggdrasil_connect`（LittleSkin OAuth **设备码流**，门户不接触密码，2FA 账号也能用）、`provider=microsoft`（微软正版，Azure Web 应用 + 公网 HTTPS 回调 + client secret）；每个服主配置自己的 Azure 应用，配置步骤见 [`caihongcity-portal/README.md`](caihongcity-portal/README.md)
- 地图反代：装了 `dynmap` / `squaremap`，或装了 `MTR` 但**没装**彩虹市地图时，门户接管它们的网页，统一走 `/dynmap/`、`/squaremap/`、`/mtr/` 前缀，**不需要登录**；开关与端口在 `config/caihongcity-portal/proxy.json`（默认按已装模组自动探测，`backend` 手动指定优先级最高）。HTTP 与 SSE 全量转发，WebSocket 降级为轮询（返回 501 并提示直连后端端口）；dynmap 的 `%uXXXX` 世界名编码会在转发前转成标准 UTF-8 百分号编码。
- 设计、路由、给模块的 API 见 [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md)；微软正版登录的 Azure 配置与排错见 [`docs/MICROSOFT_LOGIN_SETUP.md`](docs/MICROSOFT_LOGIN_SETUP.md)；LittleSkin 设备码登录（各服主自备 OAuth 应用）见 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](docs/PORTAL_YGGDRASIL_CONNECT.md)；不想逐个配 OAuth 的解法则见设计稿 [`docs/PORTAL_LOGIN_REDESIGN.md`](docs/PORTAL_LOGIN_REDESIGN.md)（配对码，未实施）

## 徽标

| 子项目 | 图标 |
| --- | --- |
| 地图 `caihongcity-map` | <img src="caihongcity-map/src/main/resources/assets/caihongcity_map/icon.png" width="72"> |
| 货币 `caihongcity-currency` | <img src="caihongcity-currency/src/main/resources/assets/caihongcity-currency/icon.png" width="72"> |

两枚图标同属“彩虹市市徽”视觉体系：渐变双圆环 + 彩虹拱 + 深灰城市剪影，各自加入交通（悬索桥与双轨）、货币（彩虹“彩”字金币）元素，512×512 PNG，已写入各模块 `fabric.mod.json` 的 `icon` 字段。

## 构建

```bash
./gradlew build
./gradlew :caihongcity-currency:build
./gradlew :caihongcity-map:build
./gradlew :caihongcity-map-opanel:build
./gradlew :caihongcity-transit:build
./gradlew :caihongcity-portal:build
```

JDK 17；wrapper 用 Gradle 8.10 官方分发源。

产物在 `<模块>/build/libs/caihongcity-<模块>-0.1.0.jar`，**这些 jar 直接入库**：`.gitignore` 只忽略 `build/` 下的编译中间件、`*-sources.jar` 与 `*-shadow.jar`，`build/libs/*.jar` 会被跟踪，改完代码构建一次并提交即可，GitHub 上随时能下到最新可用的 jar。

## 线路图工具（网页端）

把「导入线路图网页 / 两图车站绑定 / 成品预览」从本地命令搬到网页上，只对管理员开放：

- **装了 OPanel**：作为扩展页出现在 OPanel 侧边栏（`/panel/ext/caihongcity-tool/`），登录态由 OPanel 把关，不额外占端口。
  已用 **OPanel 2.2.13 + Fabric 1.20.1（Loader 0.16.14）** 真机安装验证：侧边栏可见、扩展页可用、
  接口走 `/api/extension/caihongcity-tool/…`。注意 OPanel 2.2.13 要求 Fabric Loader ≥ 0.16.14。
- **装了 OPanel 但没放兼容扩展**：地图模组会认出来，启动时打 WARN 横幅（缺少 `caihongcity-map-opanel-*.jar`、后果、怎么补），有权限的玩家进服时收到一次中英双语提示；每次进服重新检查，装完不用重启就消失。
- **没装 OPanel**：独立监听 `config/opanel.json` 的 `webServerPort`（默认 3000），
  密钥、哈希算法、初始密钥文件位置全部与 OPanel 一致（`opanel/INITIAL_ACCESS_KEY.txt`），
  因此之后安装 OPanel 可以直接沿用同一把密钥。
- 启动：服务端启动完成后自动监听；控制台也会打印地址与「密钥文件在哪」。
- 密钥：首次启动生成 16 位随机串，明文写到 `opanel/INITIAL_ACCESS_KEY.txt`，登录一次后自动删除；
  忘记密钥时删掉 `config/opanel.json` 里的 `accessKey` 重启即可重新生成（与 OPanel 行为一致）。
- 功能：编辑/回滚 `index.html`、`theme.css`、`theme.js`、`rmp/render.js`、`priority.json`；
  车站一对一绑定、清理多对一、按站名重建；**按交路整条批量绑定**（两侧各选交路与起点/终点，按下标对位，先预览后写入；
  长度不等时按较短一段绑完、其余不绑并列出站名）；
  **撤回 / 重做**最近 32 步绑定操作（时间线 + 游标，撤回不删记录，`Ctrl+Z` / `Ctrl+Shift+Z`）；
  右侧直接预览 MTR 端口上的成品页面，保存后 3 秒内自动刷新。
- 设计、接口契约与里程碑见 [`docs/OPANEL_TOOL_DESIGN.md`](docs/OPANEL_TOOL_DESIGN.md)。

## 文档索引

文档分两层存放，根目录只保留这一份 `README.md` 做总索引：

- **跨模块 / 契约 / 运维**：放 `docs/`
- **模块安装与使用**：放各模块根目录的 `README.md`；会随模组分发的自定义说明放模块内固定文件（如 `caihongcity-map/CUSTOMIZE.md`）

新增、移动或删除文档时，必须同步改本表，并写清**什么时候该看它**。

| 文档 | 位置 | 用途 | 什么时候看 |
| --- | --- | --- | --- |
| 本文件 | `README.md` | 项目总览：模块、功能、构建、兼容关系、变更记录 | 第一次进仓库 |
| 版本号规则 | `docs/VERSIONING.md` | 母项目与子项目共用版本号的格式、递增与跨仓库契约 | 发版、改版本号或判断是否算不兼容改动 |
| 命令总表 | `docs/COMMANDS_REFERENCE.md` | **已经实现**的每条命令：端（客户端/服务端）、权限、参数、执行后的效果、被拒的情况 | 想知道「有没有命令」「这条命令到底干什么」 |
| 命令规范 | `docs/COMMANDS.md` | `/caihong <module>` 命名规则、现有命令、`/account` 例外 | 新增/修改命令之前 |
| 货币 API（**已作废**） | `docs/CURRENCY_API.md` | 面额阶梯、NBT `Denomination`、钱包格式、跨模组货币契约 | 只在查货币系统历史时看；现为展品态，无对外契约 |
| 地图模块 | `caihongcity-map/README.md` | 地图功能、安装、MTR 兼容、门户可选关系 | 安装/使用地图，或判断功能归属 |
| 自定义线路图 | `caihongcity-map/CUSTOMIZE.md` | 首页来源、`config.json`、换肤/整页替换/随包默认 | 改线路图页面或排查“改动没生效” |
| 地图发布文案 | `caihongcity-map/MODRINTH.md` | Modrinth 标题、摘要、分类、环境与许可文案 | 发布/更新 Modrinth 页面 |
| 官方线路图功能研判 | `docs/TRANSIT_MAP_FEATURES.md` | MTR 4.0.5 官方页面功能清单、API 形状与证据 | 还原官方功能、核对接口行为 |
| 线路图主题可行性 | `docs/TRANSIT_MAP_THEME.md` | 注入式改样式 vs 整页替换的边界与成本 | 决定主题方案、评估 CSS 能改什么 |
| RMP 导入设计 | `docs/RMP_IMPORT_DESIGN.md` | RMP JSON 契约、渲染、orphan、车站绑定与分期 | 导入/渲染 RMP，或改绑定规则 |
| 链路状态 | `docs/STATUS.md` | 九条链路（门户/反代/地图/聊天室（门户内置）/交通/货币/兼容/存档/构建）逐环状态 + 实机测试清单 | **发版前**看还有哪些 🟡 待实机；测完往里填记录 |
| 线路图工具 / OPanel | `docs/OPANEL_TOOL_DESIGN.md` | 网页工具、OPanel 扩展、端口/密钥/登录、接口契约 | 改工具网页、OPanel 集成或权限 |
| 网页门户设计 | `docs/PORTAL_DESIGN.md` | 门户架构、路由、账号流程、给模块的 API、安全边界 | 改门户、登录、会话或子模块接入 |
| 网页登录重构（设计稿） | `docs/PORTAL_LOGIN_REDESIGN.md` | 配对码 + 口令 + 恢复码的完整流程、与现有账号/会话的对接点、安全边界、分步实施与验收命令 | **不想给每个服主配 OAuth、又要有登录**时看 |
| 控制台汉化兼容 | `docs/SERVERLANG_COMPAT.md` | 命令文案的 key + 兜底机制、语言表放哪、覆盖与不覆盖范围、加新文案步骤、复验命令 | 装/升级 serverlang、控制台语言不对、想加新文案 |
| 微软登录操作 | `docs/MICROSOFT_LOGIN_SETUP.md` | Azure 应用注册、门户配置、服务端前提、排错 | **部署微软正版登录时** |
| LittleSkin 设备码登录 | `docs/PORTAL_YGGDRASIL_CONNECT.md` | OAuth 应用注册与白名单、`yggdrasil_connect` 配置、预期效果、安全边界、排错、自测命令 | **部署 LittleSkin 登录、玩家不想把密码填进门户时** |
| 网页接口模块 | `caihongcity-portal/README.md` | 接口清单、安装、命令、Yggdrasil/Microsoft 配置入口；聊天接口的双向规则（都不进控制台）、配置、分页、记录文件与排错 | 部署后端、改聊天记录上限或排查收发问题 |
| OPanel 扩展 | `caihongcity-map-opanel/README.md` | OPanel 扩展安装、依赖与登录态 | 安装/升级 OPanel 扩展 |
| 交通模块 | `caihongcity-transit/README.md` | 交通骨架边界、配置目录、构建 | 开发交通玩法 |
| 内置示例说明 | `caihongcity-map/src/main/resources/caihongcity_map/examples/README.md` | 内置线路图示例的文件结构与替换方式 | 修改随包默认页面 |

**推荐阅读顺序**：`README` → `COMMANDS` → 对应模块 README → 改契约前看对应 `docs/` 设计 → 部署门户看 `MICROSOFT_LOGIN_SETUP` / `PORTAL_YGGDRASIL_CONNECT`。

**维护约定**：

- 根目录只放这一份 `README.md` 做索引，不新开“临时说明.md”。
- 一个主题一个文档；跨模块契约放 `docs/`，模块安装/使用放模块 README。
- 文档内容变更与代码同一次提交；README 的「变更记录」补一句。
- 新增文档必须同时补本表，写明用途和“什么时候看”。
- **更新日志（变更记录）固定放在文档末尾**，不插在正文中间；新条目加在最上面。
- 变更记录只保留**最近 20 条**，多出的整段移到 [`docs/CHANGELOG_ARCHIVE.md`](docs/CHANGELOG_ARCHIVE.md)（按年份分段），由维护者或 AI 定期清理。

## 许可

- 仓库其余部分：**MIT**，见 [`LICENSE`](LICENSE)。
- `caihongcity-map-opanel` 子项目：**GPL-3.0**（因链接 GPL-3.0 的 `opanel-api`），
  见 [`caihongcity-map-opanel/LICENSE`](caihongcity-map-opanel/LICENSE)。仅覆盖该目录产出的扩展 jar。

---

# CaihongCity (English)

Rainbow City: a multi-module parent project for a creative-mode city-building modpack (the currency module was cleared to exhibit-only on 2026-12-27).

> Chinese version above, English version here. Changelog is kept in Chinese only, at the end of this file.

## Modules

| Module | id | Responsibility |
| --- | --- | --- |
| Currency | `caihongcity-currency` | **Exhibit only (cleared 2026-12-27)**: keeps just the rainbow coin and wallet items, textures and tooltips so old saves still work; no currency API, no cross-mod compatibility, no starting-funds grant. The currency will become abstract data later, see the deprecation notice at the top of [`docs/CURRENCY_API.md`](docs/CURRENCY_API.md) |
| Map | `caihongcity-map` | Add-on for MTR 4.0.5: replaces MTR's web map page with a customizable page, including RMP import and station binding between the two maps, see [`caihongcity-map/README.md`](caihongcity-map/README.md) |
| Map · route tool (OPanel extension) | `caihongcity-map-opanel` | Mounts the route tool as a page inside the OPanel dashboard; without OPanel the map mod serves the same tool on its own port |
| Transit | `caihongcity-transit` | Independent sub-module: transit gameplay only, **no** dependency in either direction with the map; currently a skeleton, see [`caihongcity-transit/README.md`](caihongcity-transit/README.md) |
| Web API | `caihongcity-portal` | **Web data backend** for dedicated servers: one port (8890) serving only `/api/*` and `/chat/api/*` (accounts, sessions, chat history, SSE) plus a reverse proxy for dynmap / squaremap / MTR; the mod ships **no pages at all** — UI and styles live in [`CaihongCity-Website`](https://github.com/oolongmen-labs/CaihongCity-Website), see [`caihongcity-portal/README.md`](caihongcity-portal/README.md) and [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md) |

Planned modules (not created yet): city, commerce.

## Rainbow currency

> **Deprecated (2026-12-27)**: Steelcloud Era dropped currency compatibility, and CaihongCity is a creative-mode city-building pack, so the rainbow currency will become abstract data instead of an item. The module has been cleared: the denomination API (`api/CurrencyApi`), the Steelcloud compatibility layer (`compat/SteelCloudCompat`) and the first-join grant (`FirstJoinGrant` / `GrantedPlayersState`) are gone. The text below is kept for history only; the remaining items and wallet are **exhibits** and old saves keep working.

- Item ID: `caihongcity:chb` (Minecraft's Identifier is lowercase-only, **never** `caihongcity:CHB`); the code constant is still named `CHB`
- Denominations: **100 / 50 / 20 / 10 / 5 / 1**, a single item defaults to 100; the denomination lives in stack NBT `Denomination`, values outside the ladder are treated as 0
- Namespace is fixed to `caihongcity`; Steelcloud Era's namespace is never borrowed

## Compatibility with Steelcloud Era

> **Removed (2026-12-27)**: the interoperability described here went away with the cleared currency module; the text below is historical.

- Both sides share item id `caihongcity:chb`: with `caihongcity-currency` installed, Steelcloud Era skips registering the currency; CaihongCity also checks the registry first and reuses an existing registration
- Denomination ladder, NBT key (`Denomination`) and Steelcloud's `RainbowCurrency` match value for value; a new denomination must be changed on both sides
- Wallet entry format matches Steelcloud's `SteelWalletItem` (`Contents: [{currency, id, denom, count}]`), so both wallets can coexist with identical semantics
- First-join grant: one wallet + 50×100 (= 5000) on first join, idempotent and recorded in the save; when Steelcloud Era is installed the grant is left to Steelcloud, never issued twice
- Features aligned with Steelcloud Era: wallet opens a 9×3 chest-like grid on right click (drag and drop, written back to NBT immediately), currency and wallet tooltips show denomination and contents, currency textures are tiered by denomination (higher = darker), the creative tab lists all 6 denominations
- Init order is not guaranteed: if Steelcloud runs first it may not see the item and skip `CurrencySpec` registration. CaihongCity therefore registers again at the end of init and on `SERVER_STARTING` (`compat/SteelCloudCompat`, reflecting into Steelcloud's public API, skipping when present)

## Map

`caihongcity-map` is an add-on for MTR 4.0.5 (Fabric 1.20.1), not a fork:

- Visiting `http://<server>:8888/` is taken over by the custom page; other MTR web assets and APIs are untouched
- **Works out of the box**: with no files added the landing page is already the built-in CaihongCity page; `default_page` in `config/caihongcity-map/config.json` switches back to MTR's original page
- On startup it generates a customization guide (`map/README.md`, `map/CUSTOMIZE.md`) and the built-in page sources (`map/examples/index.html`), and prints the address, the current source and the file paths to the console
- Ships a 2D SVG route map sample: four visibility tiers, transfer styling, light/dark themes, dimension switching, search, station panel (arrivals / lines served) and line panel
- **No WebGL required**, so machines without a GPU still render it
- Customization (reskin / full page replacement / bundled default) is documented in [`caihongcity-map/CUSTOMIZE.md`](caihongcity-map/CUSTOMIZE.md)
- Not implemented yet: player layer and direction planning; MTR 4.0.5 has only 8 line types (no bus, bus is reserved for 4.1)

## Transit (skeleton)

`caihongcity-transit` was split out of the former "CaihongCity: Transit", and **neither side depends on the other**:

- Only a `ModInitializer` entry and its own config directory `config/caihongcity-transit/`; installing it or not does not affect the map
- Gameplay (train operation, ticketing, transfers, …) will be implemented link by link along the player's operation chain, inside the module first, then wired to data
- File names no longer collide: the map is `caihongcity-map-<ver>.jar`, transit is `caihongcity-transit-<ver>.jar`

> The old `caihongcity-transit-0.1.0.jar` (before the split) is actually the map: delete it when upgrading and install `caihongcity-map`.
> On first start the old config directory (including `map/`) is migrated to `config/caihongcity-map/`, keeping bindings, pages and history intact;
> the `/caihongtransit` command remains as an alias of `/caihongmap`. The new transit module is a standalone skeleton with config in `config/caihongcity-transit/`.

## Web portal

`caihongcity-portal` (id `caihongcity_portal`) is the **web API**: data only, **no pages at all**. Pages and styles live in [`CaihongCity-Website`](https://github.com/oolongmen-labs/CaihongCity-Website), served by a Node host that reverse-proxies `/api/*` back here. It is an **optional prerequisite** for modules that need a web page (map), and **dedicated servers only**. Without it the map still runs its own `8888` page; it is never declared in the map's `depends`:

- One backend port (default `8890`) and one login state; APIs are split by prefix (`/api/*`, `/chat/api/*`), pages (`/`, `/login`, `/verify`, `/chat/`) all belong to the website
- Accounts are registered before login: a player without an account gets a bilingual hint in chat and runs `/account create <password>` to get a one-time verification link;
  the browser verifies the identity the server actually uses (LittleSkin / authlib-injector / other Yggdrasil), and an account is only created when the UUID matches the in-game character
- Password change `/account change <old> <new>` also requires browser verification; all web sessions of that account are invalidated immediately
- `/account` can only be typed by the player in chat; console, command blocks and `execute as` are always rejected
- **Entries are data, not markup**: the mod renders nothing, it only exposes `modules` (sub-pages and whether login is required), `maps` (map prefixes) and `links` (other entries) in `/api/state`; other mods add entries via `Portal.registerLink(id, title, url[, description])`, owners can hand-write the `links` config array (`http(s)://` or site-relative `/` only). Lobby, login, verify and chat pages are rendered by the website repo
- **Login gating is opt-in per module**: the portal no longer blocks anonymous visitors itself; `Portal.registerModule(id, title, path, true, handler)` only marks the module as "requires login" on the lobby. A module that wants gating calls `Portal.ensureLogin(exchange)` first; anonymous visits then get a 302 to `/login?next=<original url>` and return after signing in. `next` only accepts same-site `/`-prefixed paths. Every page shares one `cc_portal` cookie, so the session is consistent everywhere
- Accounts live in `config/caihongcity-portal/accounts.json` (PBKDF2-HMAC-SHA256, random salt); web login lasts **30 days** by default (`session_days`, in days, 1–365) and sessions are persisted to `config/caihongcity-portal/sessions.json`, so **a server restart does not log players out**; changing the password revokes every session of that account immediately
- Login throttling, verification-link attempts, port and `public_url` live in `config/caihongcity-portal/config.json`: `login_max_attempts`, `login_window_seconds`, `pending_max_attempts`, `port`, `public_url` (the **website's** public address); keys added in newer versions are written into an existing file automatically, and the old `pages.*` keys are ignored
- Three verification providers: `provider=yggdrasil` (LittleSkin / authlib-injector, the portal **fills in the password**), `provider=yggdrasil_connect` (LittleSkin OAuth **device authorization grant**: the portal never sees the password, and 2FA accounts work), or `provider=microsoft` (Azure Web App + public HTTPS callback + client secret); every server owner configures their own app, steps in [`caihongcity-portal/README.md`](caihongcity-portal/README.md)
- Map reverse proxy: with `dynmap` / `squaremap` installed, or with `MTR` installed but **without** the CaihongCity map, the portal takes over their pages under `/dynmap/`, `/squaremap/` and `/mtr/`, **no login required**; switches and ports are in `config/caihongcity-portal/proxy.json` (auto-detected from installed mods by default, a manual `backend` wins). HTTP and SSE are forwarded in full, WebSocket degrades to polling (501 with a hint to connect to the backend port directly); dynmap's `%uXXXX` world-name encoding is converted to standard UTF-8 percent-encoding before forwarding
- Architecture, routing and the module-facing API: [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md); Microsoft login setup and troubleshooting: [`docs/MICROSOFT_LOGIN_SETUP.md`](docs/MICROSOFT_LOGIN_SETUP.md); LittleSkin device-code login (each owner registers their own OAuth app): [`docs/PORTAL_YGGDRASIL_CONNECT.md`](docs/PORTAL_YGGDRASIL_CONNECT.md); the zero-config alternative is drafted in [`docs/PORTAL_LOGIN_REDESIGN.md`](docs/PORTAL_LOGIN_REDESIGN.md) (pairing code, not implemented)

## Logos

| Sub-project | Icon |
| --- | --- |
| Map `caihongcity-map` | <img src="caihongcity-map/src/main/resources/assets/caihongcity_map/icon.png" width="72"> |
| Currency `caihongcity-currency` | <img src="caihongcity-currency/src/main/resources/assets/caihongcity-currency/icon.png" width="72"> |

Both icons belong to one "CaihongCity city emblem" family: a gradient double ring, a rainbow arch and a dark-grey city silhouette, each adding its own motif (suspension bridge and double track for transit, a gold coin with the character 彩 for currency). 512×512 PNGs, already wired into each module's `icon` field in `fabric.mod.json`.

## Build

```bash
./gradlew build
./gradlew :caihongcity-currency:build
./gradlew :caihongcity-map:build
./gradlew :caihongcity-map-opanel:build
./gradlew :caihongcity-transit:build
./gradlew :caihongcity-portal:build
```

JDK 17; the wrapper uses the official Gradle 8.10 distribution.

Outputs land in `<module>/build/libs/caihongcity-<module>-0.1.0.jar`. **These jars are committed**: only the compiler intermediates plus `*-sources.jar` / `*-shadow.jar` stay ignored, so `build/libs/*.jar` is tracked and the repo always carries the latest downloadable jars.

## Route tool (web)

Importing a standard route map and maintaining station bindings stays on the server, but the web tool is now
gated by **client IP** instead of a password:

- **Listening**: always `0.0.0.0` on `tool.port` from `config/caihongcity-map/config.json` (default **8899**).
  Independent of OPanel; both can run side by side.
- **Access**: loopback is always allowed; any other address must be authorised by a player running
  `/caihongmap tool allow` in game, which stores that player's current connection IP in
  `config/caihongcity-map/tool-access.json` for **7 days** (`/caihongmap tool whitelist` lists them).
  Unauthorised: `/` shows an explanatory page, `/api/tool/*` returns 403. No login, no key, no session cookie.
- **No file editing**: the old `index.html` / `theme.css` / `theme.js` / `rmp/render.js` / `priority.json`
  editor is gone. Put files into `config/caihongcity-map/map/` yourself; the 8888 page picks them up on the next request.
- **Viewing still works with OPanel**: `caihongcity-map-opanel` is a read-only viewer page
  (`/panel/ext/caihongcity-tool/`) that embeds `http://<host>:<mtrPort>/caihong/index.html`;
  it registers no backend routes and does not touch map-mod classes. Verified on OPanel 2.2.13 (Loader ≥ 0.16.14).
- **Still in the tool page**: one-to-one binding, dedupe, rebuild by station name, whole-route batch binding
  (pick route + start/end on both sides, align by index, preview then write), undo/redo timeline (32 steps),
  searchable dropdowns, and a live preview iframe that refreshes when the revision changes.
- Design, API contract and verification commands: [`docs/OPANEL_TOOL_DESIGN.md`](docs/OPANEL_TOOL_DESIGN.md).

## Documentation index

Docs live on two levels; the repository root keeps only this `README.md` as the master index:

- **Cross-module / contracts / operations**: `docs/`
- **Module install and usage**: each module's own `README.md`; customization docs that ship with the mod go into a fixed file inside the module (e.g. `caihongcity-map/CUSTOMIZE.md`)

Whenever a doc is added, moved or deleted, this table must be updated with **when to read it**.

| Doc | Location | Purpose | When to read |
| --- | --- | --- | --- |
| This file | `README.md` | Project overview: modules, features, build, compatibility, changelog | First time in the repo |
| Versioning rules | `docs/VERSIONING.md` | Shared version format for parent and sub-projects, increments, cross-repo contract | Releasing, bumping versions, judging a breaking change |
| Command reference | `docs/COMMANDS_REFERENCE.md` | Every command that actually exists: side, permission, arguments, effects, rejection cases | Checking whether a command exists and what it does |
| Command spec | `docs/COMMANDS.md` | `/caihong <module>` naming, existing commands, the `/account` exception | Before adding or changing a command |
| Currency API | `docs/CURRENCY_API.md` | Denomination ladder, NBT `Denomination`, wallet format, cross-mod currency contract | Changing currency items, denominations, wallet, or integrating other mods |
| Map module | `caihongcity-map/README.md` | Map features, install, MTR compatibility, optional portal relationship | Installing/using the map, or deciding where a feature belongs |
| Custom route page | `caihongcity-map/CUSTOMIZE.md` | Page sources, `config.json`, reskin / full replacement / bundled default | Editing the route page or debugging "my change did nothing" |
| Map release copy | `caihongcity-map/MODRINTH.md` | Modrinth title, summary, categories, environment and licence text | Publishing or updating the Modrinth page |
| Official map feature study | `docs/TRANSIT_MAP_FEATURES.md` | MTR 4.0.5 official page feature list, API shapes and evidence | Rebuilding official features, checking API behaviour |
| Map theme feasibility | `docs/TRANSIT_MAP_THEME.md` | Injected restyling vs full page replacement: boundaries and cost | Choosing a theme approach, judging what CSS can change |
| RMP import design | `docs/RMP_IMPORT_DESIGN.md` | RMP JSON contract, rendering, orphans, station binding, phases | Importing/rendering RMP, or changing binding rules |
| Link status | `docs/STATUS.md` | Nine links (portal/proxy/map/chatroom/transit/currency/compat/save/build) stage by stage + live test checklist | **Before a release** to see what is still 🟡; fill in results after testing |
| Route tool / OPanel | `docs/OPANEL_TOOL_DESIGN.md` | Web tool, OPanel extension, port/key/login, API contract | Changing the tool page, OPanel integration or permissions |
| Portal design | `docs/PORTAL_DESIGN.md` | Portal architecture, routing, account flow, module API, security boundary | Changing the portal, login, sessions or module integration |
| Portal login redesign (draft) | `docs/PORTAL_LOGIN_REDESIGN.md` | Full pairing-code + password + recovery-code flow, hooks into the existing account/session code, security boundary, phased rollout, acceptance commands | **You want login without making every owner register an OAuth app** |
| ServerLang compatibility | `docs/SERVERLANG_COMPAT.md` | Key + fallback mechanism for command text, where the language tables live, what is covered, how to add a message, how to re-verify | Installing/upgrading serverlang, wrong console language, adding a message |
| Microsoft login setup | `docs/MICROSOFT_LOGIN_SETUP.md` | Azure app registration, portal config, server prerequisites, troubleshooting | **Deploying Microsoft login** |
| LittleSkin device-code login | `docs/PORTAL_YGGDRASIL_CONNECT.md` | OAuth app registration and whitelist, `yggdrasil_connect` config, expected behaviour, security boundary, troubleshooting, self-test commands | **Deploying LittleSkin login, or players do not want to type their password into the portal** |
| Web API module | `caihongcity-portal/README.md` | API list, install, commands, Yggdrasil/Microsoft config entry points; chat API one-way rule, config, history file and troubleshooting | Deploying the backend, changing the chat history cap, debugging send/receive |
| OPanel extension | `caihongcity-map-opanel/README.md` | Extension install, dependencies and login state | Installing/upgrading the OPanel extension |
| Transit module | `caihongcity-transit/README.md` | Skeleton boundaries, config directory, build | Developing transit gameplay |
| Bundled sample | `caihongcity-map/src/main/resources/caihongcity_map/examples/README.md` | File layout of the bundled route page and how to replace it | Editing the bundled default page |

**Recommended reading order**: `README` → `COMMANDS` → the relevant module README → the matching `docs/` design before changing a contract → `MICROSOFT_LOGIN_SETUP` / `PORTAL_YGGDRASIL_CONNECT` when deploying the portal.

**Maintenance rules**:

- Only this one `README.md` sits at the root as the index; no ad-hoc "notes.md" files.
- One topic per doc; cross-module contracts go to `docs/`, module install/usage goes to the module README.
- Doc changes ship in the same commit as the code; add a line to the README changelog.
- A new doc must be registered in this table with its purpose and when to read it.
- **The changelog always sits at the end of the document**, never in the middle; newest entry first.
- The changelog keeps only the **latest 20 entries**; older ones move to [`docs/CHANGELOG_ARCHIVE.md`](docs/CHANGELOG_ARCHIVE.md) (split by year), cleaned up periodically by the maintainer or an AI.

## Licence

- The rest of the repository: **MIT**, see [`LICENSE`](LICENSE).
- The `caihongcity-map-opanel` sub-project: **GPL-3.0** (because it links the GPL-3.0 `opanel-api`),
  see [`caihongcity-map-opanel/LICENSE`](caihongcity-map-opanel/LICENSE). It covers only the extension jar produced from that directory.

## Changelog

The changelog is kept in Chinese only, in the last section of this file.

---

## 变更记录（仅中文）

- 2026-12-27：**货币模块清空为「展品态」**（钢云纪元已取消与彩虹市的货币兼容；彩虹市是创造模式城建整合包，彩虹币将改成抽象数据而非物品）。删除 `api/CurrencyApi`（对外面值契约）、`compat/SteelCloudCompat`（含 `SERVER_STARTING` 补注册）、`FirstJoinGrant` / `GrantedPlayersState`（开局发放），`fabric.mod.json` 去掉 `suggests: steelcloud-core`；面额读写内联为模块私有的 `Denominations`（不再是 API，也不写任何跨模组契约），物品、钱包、贴图模型、创造标签页与提示框**原样保留**，钱包 `Contents` 与 `Denomination` 的 NBT 一个字节没动、旧存档无需迁移，玩家提示框新增一行「展品」说明。文档按「保留原文、标注已作废」处理：`docs/CURRENCY_API.md` 顶部加作废说明，README 与 COMMANDS 的货币段落加提示。实测（测试服，仅 `caihongcity-currency` 新装）：起服日志 `CaihongCity currency in exhibit mode: chb=caihongcity:chb wallet=caihongcity:wallet ladder=[100, 50, 20, 10, 5, 1] (no economy API, no cross-mod compatibility, no first-join grant)`、`Done (…)!`、无异常；控制台 `summon` 出 `caihongcity:chb`（带 `Denomination:50/CustomModelData:50`）与 `caihongcity:wallet`（带 `Contents:[{currency,id,denom:100,count:5}]`）均成功，`data get entity` 读回的 NBT 与写入一致。

- 2026-12-27：**模组端线路图两页去掉原生 `confirm` 与原生下拉**。`caihongcity_map/tool/index.html` 与 `caihongcity_map/examples/index.html` 内联了一份与网页仓库同源的 `ui/cc-ui.js`（两端各一份，注释里写明改的时候一起改）：4 处「清理多对一 / 按站名重建 / 按预览绑定整条交路 / 回到第 N 步」和示例页 1 处「按站名重建线路图绑定」全部改成 `await ccUI.confirm(...)`（所在函数同时改 `async`），弹窗是自制的深/浅色对话框，键盘与点遮罩都能用。工具页原本已有一套自带搜索框的自定义下拉（`.sf-*`），因此给它的 `select` 打上 `data-cc-skip`，不再让组件叠一层；示例页的 `#dim`、`.tsel`、`#rmpStyleSel` 这些仍是原生下拉，交给组件换肤——原生 `select` 留在 DOM 里当数据源，`.value` 与 `change` 监听照旧。配色只认页面自己声明的主题（工具页标 `<html data-cc-theme="light">`，示例页自带 `data-theme`），不继承正文色变量，避免深色页借到浅色正文色。实测（测试服 8899，Chromium + CDP）：工具页下拉 8 个全部由 `searchify` 接管、`ccUI.sel` 0 个且无脚本报错，点「清理多对一」弹出浅色自制确认框、文案逐字一致、点「取消」不改数据；示例页 5 个原生下拉全部换成自制按钮（标签与宽度跟原生一致），「车站样式」展开的菜单底色 `rgb(255,255,255)`、文字 `rgb(27,36,52)`，选中项写回 `#rmpStyleSel.value`，「按站名重建」同样弹自制确认框。

- 2026-12-27：**聊天消息带身份色标签**（`在线 / 离线 / 游客`，为网页加辨识度）。玩家标签底色 = **头像各像素颜色的平均值**（服务端按 `avatar_url` 异步拉头像、`ImageIO` 现算，跳过透明像素；取不到时用 UUID 推出的稳定色），结果缓存在 `config/caihongcity-chatroom/tag-colors.json`；游客底色 = **来源 IPv4 后三段各加 `0x22`**（`123.45.67.89 → 2D4359 + 222222 = 4F657B`，超 255 钳位，非 IPv4 退化成地址稳定色），发消息时算好写进记录的 `tag_color`，以后 IP 变了颜色不跟着变。标签文字按亮度 `0.299R+0.587G+0.114B` 与 `0x88` 比较取黑/白。`/chat/api/state` 增 `onlineUuids`、SSE 增命名事件 `presence`（每 2 秒比一次名单，变了才推），网页据此把标签在「在线 / 离线」之间翻面；每条消息 JSON 增 `tagColor`。实测：本机 `127.0.0.1` → `#222223`、`123.45.67.89` → `#4F657B`、`200.200.200.200` → `#EAEAEA`（黑字）；左黑右白头像 → `#7F7F7F`（白字）并落盘；网页端底色、文字色、在线↔离线翻面均正确。
- 2026-12-27：**聊天改成双向、且都绕开控制台**（纠正此前「网页发言不回传游戏」的错误表述）。**网页发言**存档后逐个 `player.sendMessage("[网页] <名字> 内容")` 给发言**当时在线**的每名玩家，刻意不用 `broadcast`（那会顺手写控制台）；**游戏内发言**照旧进网页与 `history.jsonl`，控制台与原版聊天显示不受影响。记录上限默认 1024→**1000**，`require_login_to_read` 换成语义更直接的 `allow_guest_send`（默认 `false`：开启后未登录访客也能以「访客」身份发言；老键反读一次后删除），启动时顺带清掉作废的 `standalone_port` / `standalone_bind` / `nickname_*`。新增 `GET /chat/api/messages?before=<seq>&limit=<n>` 往前翻页与 `hasEarlier`，`/chat/api/state` 增 `stored` / `pageSize` / `allowGuestSend`；新增 `/caihong chat reload`（权限 2）即时重读配置，配置改为每次用时取当前实例，`max_length` / `cooldown_ms` / `allow_guest_send` / 头像不重启即生效（`history_size` 仍需重启）。网页端新增本地缓存（`localStorage`，最多 2000 条，服务端裁掉的旧消息在本地仍在）、按 `seq` 有序插入、上滑分页（`?before=` 一页 60 条、滚动位置补偿）、游客发言开关联动文案。顺带删死代码（`mode` 字段、`sendFromWeb` 四参重载、缓存配置的字段）并修掉新文案里的 `%d` 占位。实测：游客关 403 / 开 200 且**控制台零命中**；`?limit=5` 与 `?before=5&limit=3` 分页正确；`history_size=30` 下灌 120 条仍只剩 30 条；网页端 60→120→155 连续上滑无重复、顺序正确，服务端裁掉后本地缓存仍完整显示。
- 2026-12-27：**登录补齐恢复码、管理员离线重置与设备管理（P2+P3）**。恢复码 12 位、长期有效、每用一次即换新，只在「本人刚证明过身份」时发放（登录码建号/改密、恢复码找回、管理员重置后）；接口 `POST /api/recover {name,code,password}` 改密并吊销全部会话。新增 `/account recover`（玩家本人重发恢复码）与 `/account reset <玩家名>`（权限 2，发 8 位 5 分钟一次性重置码，玩家走 `POST /api/reset` 改密、**不建号**）；`/account reset` 的玩家名改用整行参数解析，`/account reset 空降玩家` 不再需要引号。`SessionStore` 改为**只存 `SHA-256(token)`** + 对外 8 位短 id，新增 `GET /api/sessions`、`POST /api/sessions/revoke`、`/api/sessions/revoke-others`，旧明文 `sessions.json` 启动自动迁移；`/api/pair` 与两个找回接口都会返回一次性 `recoveryCode`。网页端新增「忘记密码（恢复码 / 管理员重置码）」、恢复码一次性展示卡、`/sessions` 设备页与大厅「登录设备」入口。实测（8890 + 3142）：明文会话被哈希化且登录态保持；控制台 `account reset 空降玩家` → `/api/reset` 改密成功并换发恢复码，用登录码冒充重置码 401；`/api/recover` 错码 401、12 位码容错通过、旧码立即失效；设备页列出 2 台、踢掉另一台后其 Cookie 立即 401、踢当前这台被拒。
- 2026-12-27：**聊天室功能补齐**（后端在模组、交互在网页端）。服务端：`/chat/api/send` 支持 `replyTo`（目标不存在/已撤回时降级为普通消息）、同作者 3 秒重复内容判为重发（判断移到限流之前）、`/caihong chat delete <seq>` 软删除并实时广播；`ChatWeb.sameOrigin` 改为认 `Host`/`X-Forwarded-Host`/`public_url`，修掉经网页端反代时 `POST /chat/api/send` 一律 403 的老问题。网页端 `chatroom/index.html` 重写：引用（点消息右侧 ↩、引用块可点回原处、目标被撤回后引用块自动变灰）、`@名前高亮`（点名字把 `@某人` 插进输入框）、撤回样式、未读计数与「回到最新」、断线横幅 + SSE 自动重连与轮询兜底、字数计数，全部 `textContent` 渲染防注入；同时删掉早就失效的「填昵称」独立模式弹窗与 `api/nick` 死代码。实测（测试服 8890 + 网页端 3142，Chromium CDP 真操作）：引用摘要正确、重复/限流两种原因分别命中、`replyTo:9999` 降级、撤回后引用块同步、未读计数 1→2 与点击回底、杀网页宿主后断线横幅出现且重启后自动恢复。
- 2026-12-27：**登录的三种部署形态对齐**（模组端零改动，只补文档与网页端的降级提示）。只有网页端时页面照常打开，`/api/*`、`/chat/api/*` 回 `503 no_backend`「没有配置登录功能」，登录页收表单改说明卡、大厅顶部同步提示；只装模组时不报错、`/api/*` 与 `/chat/api/*` 正常、`/`、`/login`、`/chat/` 仍 404（`/account code` 能发码但没人能提交，属「没有任何效果」而非故障）；双端齐全时才真正可登录。网页端识别「配了后端但模组没跑」（`backend_unreachable`）与「网页端没配后端」（`no_backend`）两种码，分别说「登录服务没有启动」与「没有配置登录功能」。实测（`vm`，测试服 8890）：`--backend off` 下四页 200、`/api/state` 与 `POST /api/login` 503 `no_backend`、`/dynmap/` 404 文本；后端指向未启动的 8890 时 503 `backend_unreachable`；模组起来后 `/api/state` 200、`POST /api/pair` 401、`POST /api/login` 401、`/dynmap/` 200；只访问 8890 时 `/` `/login` `/chat/` 均 404 而 `/api/state` `/chat/api/state` 200。
- 2026-12-26：**登录不再必须先配第三方验证**：新增游戏内登录码 `/account code` + `POST /api/pair`。玩家在聊天栏领一个 8 位码（5 分钟、一次性、只私聊给他本人），网页登录页「用游戏内登录码」里提交码并设密码即建号；已有账号时同一个动作就是重设密码（旧密码与全部旧会话立即失效）。码只存 HMAC 摘要（`pairing.code_secret`），`pairing.enabled` 可整体关掉。`/account change` 在启用登录码时改为游戏内直接生效；`/account create` 降级为可选。**防冒充**四道检查：`execute`/`function` 包装、必须有玩家实体、命令源名字必须等于角色名、必须有真实客户端连接（挡假玩家）——控制台实测被拒。顺带修掉经网页端反代时 `Origin` 与后端 `Host` 不一致导致所有 POST 403 的问题（同源检查接受 `X-Forwarded-Host` 与 `public_url`）。
- 2026-12-26：**模组端删掉网页界面，改名为「彩虹市：网页接口」**。`caihongcity-portal` 现在只出数据：删掉 `caihongcity_portal/web/*`、`caihongcity_chatroom/web/*`（`lobby.html`、`login.html`、`verify.html`、`custom.css`、`maps.css`、`hero.jpg`、`portal-api.js`、聊天 `index.html` 与 `custom.css`）以及全部页面路由、`HtmlInject`、`renderPage`/`dataJson`、`/hero.jpg`、`/custom.css`、`/maps.css`、`/portal-api.js`、聊天页与 `/chat/custom.css`；`PortalConfig` 去掉 `pages.*` 与首启写出内置页的逻辑，`ChatroomConfig` 去掉 `nickname_*`，`ChatWeb` 只留 `/chat/api/*`，反代改为纯透传（不再给地图页注入样式）。`public_url` 语义改为**网页端的对外地址**。页面与样式由 [`CaihongCity-Website`](https://github.com/oolongmen-labs/CaihongCity-Website) 的 Node 宿主托管，数据同步暂不做（网页端仍走 `/api/*` 拉取）。测试服实测：模组端 `/`、`/login`、`/verify`、`/chat/`、`/custom.css`、`/portal-api.js` 全部 404，`/api/state`、`/chat/api/state`、`/chat/api/messages` 200，`/dynmap/` 反代 200；经网页端 3120 端口访问时页面、接口、`/dynmap/` 均 200。
- 2026-12-26：**聊天室并入门户**，两模块合成一个模组、一个端口。`caihongcity-chatroom` 的 8 个类迁到 `caihongcity-portal` 的 `com.caihongcity.portal.chat`，`CaihongPortal` 在门户初始化后调用 `ChatroomModule.init()`；`/chat/` 改由 `Portal.registerModule("chat", "聊天室", "/chat/", false, handler)` 注册，身份取 `Portal.session(exchange)`。删掉独立模式宿主 `StandaloneServer` 与 `standalone_port` / `standalone_bind` / `nickname_*` 配置读写，`8891` 不再监听；配置与 `history.jsonl` 仍在 `config/caihongcity-chatroom/`，老服数据与记录不动（老配置里的这几个键留着也不报错）。模组显示名改为「彩虹市：网页门户（含聊天室）」，id 仍是 `caihongcity_portal`，`settings.gradle` 去掉 `caihongcity-chatroom`，旧模块目录与 jar 一起删除，新 jar 仍入库。顺带修掉 `/caihong chat stats` 控制台 `%d` 不替换的问题（语言表统一 `%s`，并补齐 `stats` / `delete.*` 文案共 4 条）。测试服实测：`ss -ltn` 只剩 8890，`/chat/`、`/chat/api/state`、`/chat/api/messages?since=0` 均 200，`8891` 无监听。文档同步：本文件模块表与文档索引、`docs/PORTAL_DESIGN.md`、`docs/COMMANDS_REFERENCE.md`、`docs/STATUS.md`、`caihongcity-portal/README.md`。
- 2026-12-26：**删除投影仪模块** `caihongcity-projector`（方块、配方、渲染、GIF/WebP 解码、白名单与 `NOTICE.md` 一并移除，jar 同步出库）。该模块的命令（`/caihong projector set|get|clear|list`）此前只在 `COMMANDS.md` 里规划、从未注册，因此不涉及命令下线；旧存档里的投影仪方块会按原版「未知方块」处理。同步清理：`settings.gradle`、README 模块表与图标表（「三枚图标」改两枚）、`docs/COMMANDS.md`、`docs/COMMANDS_REFERENCE.md`、`docs/STATUS.md`（链路 11 条 → 9 条并重编号）。
- 2026-12-26：**资源助手迁出为独立仓库** [oolongmen-labs/AssetSmith](https://github.com/oolongmen-labs/AssetSmith)（公开，MIT），改名为 **AssetSmith（资源铁匠）**：mod id `caihongcity_assets` → `assetsmith`、包名 `com.caihongcity.assets` → `net.oolongmen.assetsmith`、配置目录 `config/assetsmith/`、客户端命令 `/assetsmith [sync]`、产物 `assetsmith-0.1.0.jar`；示例清单 `examples/` 与清单托管工具 `tools/assets-host/` 随模块迁走，默认清单地址改指新仓库 raw，`docs/ASSETS_HELPER_DESIGN.md` 与 `docs/ASSETS_HELPER_TESTING.md` 一并迁出。本仓库不再包含该模块的代码、jar 与文档，README 模块表/图标表/文档索引、`docs/COMMANDS_REFERENCE.md`、`docs/STATUS.md`（删除「资源助手」链路）已同步；老玩家换装新 jar 即可，旧 jar 与新模组不同 id、不会共存。
- 2026-12-26：新增**网页登录重构设计稿** [`docs/PORTAL_LOGIN_REDESIGN.md`](docs/PORTAL_LOGIN_REDESIGN.md)（**只有设计，未改代码**）。思路是把信任根从「外部账号体系」换成「游戏内一次性信道」：`/account code` 发 8 位 Crockford Base32 配对码（5 分钟、一次性、只存哈希、只私聊给本人），网页凭码设口令完成注册并当场发会话；日常用「游戏名 + 口令」登录，忘记口令走 `/account reset`（游戏内生成重置码）或一次性**恢复码**，全程不需要邮箱与 OAuth；进不了游戏的人由管理员 `/caihong account invite` 发邀请码，建出 `web:` 身份（无游戏权限、不冒充皮肤头，日后可用配对码升级绑定）。文档同时给出与现有 `AccountStore`/`SessionStore`/`PasswordHash`/`PortalConfig` 的对接点（新增 `provider: pairing`、`CodeStore`、`sessions.json` 改存 token 哈希）、安全边界（信任根等于服务器准入强度、短码限流与作废规则）、P1–P4 分步上线与 curl 验收命令。聊天室「需登录 / 记录单独存储不写控制台日志」两条约束不变。
- 2026-12-20：资源助手**修入口按钮被挡**：标题屏/物品栏的「资源助手」按钮原先放在 `height-26`，底边压住原版左下角 `height-10` 那行客户端版本号；改为 `height-46`（`EntryPoints.entryY`，20 高按钮底边落在 `height-26`，留 16 px）。新增**示例文件目录** `caihongcity-assets/examples/`（`manifest.json` + `README.md`）：`manifest_url` 留空时客户端自动读取它（`AssetsConfig.DEFAULT_MANIFEST_URL`，raw main），里面是一条真实可下的 Modrinth 资源包 `Stay True Amendments 1.20.1-v3`（`resourcepacks/Stay_True_Amendment3.zip`，41730 B，sha1 `09e821cb…de23f`），新装即可跑通「拉清单 → 比对 → 下载」全链路；填了自己的链接就以你的为准，设置页留空时显示占位「留空＝使用内置示例清单」。日志改为 `使用内置示例清单` 并打印实际地址。
- 2026-12-14：线路图工具重新划边界。**删掉全部「自定义网页」工具**：工具页的「自定义文件 / 编辑」两栏、`GET/PUT /files`、`POST /files/restore`、`PageStore` 与 `login.html` 一并移除，样式与页面改成用户直接把 `theme.css` / `theme.js` 放进 `map/theme/`、或覆盖 `map/index.html`（8888 首页照旧自动注入，静态服务不变）。**导入标准线路图改为 IP 白名单**：工具固定绑 `0.0.0.0`、端口读 `tool.port`（默认 8899），本机回环始终放行，其他 IP 需玩家在游戏内执行 `/caihongmap tool allow`（写入该玩家当前连接 IP，固定 7 天，存 `config/caihongcity-map/tool-access.json`；另加 `tool whitelist` 查看）；未授权时 `/` 返回说明页、`/api/tool/*` 返回 403。**工具不再兼容 OPanel**：删除 `ToolHost` 反射门面、`OpanelConfig`、密钥登录与会话 cookie，`ToolBootstrap` 不再让位端口；`caihongcity-map-opanel` 只保留**查看**——扩展只注册一个 `@Extension` 入口 + `web/index.html` 只读页，嵌入 `http://<host>:<mtrPort>/caihong/index.html`（端口可在页面改），不再依赖 Javalin 与主模组类。文档同步：`CUSTOMIZE.md` 工具章节重写、`docs/OPANEL_TOOL_DESIGN.md` 按新边界重写、`docs/COMMANDS_REFERENCE.md` 与 `docs/RMP_IMPORT_DESIGN.md` 补 `tool allow`。
- 2026-12-13：模块 jar 入库。`.gitignore` 从「整体忽略 `build/`」改为「只放行 `build/libs/*.jar`」，`*-sources.jar`、`*-shadow.jar` 与编译中间件仍不入库；首次提交 7 个模块 jar（portal / chatroom / map / map-opanel / transit / currency / projector），以后每次构建完顺手提交。
- 2026-12-13：三个服务端模块重做**与 ServerLang 0.2 的兼容**（上游 `ff5927b` 是破坏性变更：包名 `io.github.railwayloverlm.serverlang.api` → `com.lamian.serverlang.api`、删掉有歧义的两参 `translate`、`API_VERSION` 升到 `0.2`、构建改 Architectury 双端）。`L10n` 改为按候选列表找 API 类（新包名优先、旧包名兜底），优先用新增的 `registerAll(language, map)` 一次注册整张表、老版本自动退回逐 key `register`；启动日志打印 `API_VERSION`，注册后再用 `hasTranslation` 自检一次。测试服实测新版注册 28 / 2 / 4 条、`/serverlang set en_us` 后输出英文；换回旧版 jar 同样通过。注意新版 serverlang 硬依赖 Architectury API 9.2.14。
- 2026-12-13：自定义样式改为**按模块分文件**：门户页面用 `config/caihongcity-portal/pages/custom.css`（`/custom.css`），反代的地图页单独用 `pages/maps.css`（`/maps.css`），聊天室用自己模组的 `config/caihongcity-chatroom/custom.css`（门户模式 `/chat/custom.css`、独立模式 `/custom.css`），三者互不共用。
- 2026-12-13：门户新增**样式自定义** `config/caihongcity-portal/pages/custom.css`：首启生成带注释模板、每次请求重读、写进 `</head>` 末尾，自动挂到大厅 / 登录 / 验证、反代的 dynmap / squaremap / MTR 页面与挂载的聊天室；内置页把颜色、圆角、内容宽度、头图高度抽成 CSS 变量，`<body>` 加 `cc-page-<页面>` 标识便于分页覆盖。聊天室独立模式另有 `config/caihongcity-chatroom/custom.css`。整页替换能力保留，二者可叠加。
- 2026-12-13：门户内置页统一改为**浅色主题 + 顶部头图**：新增 `/hero.jpg` 路由（可用 `config/caihongcity-portal/pages/hero.*` 覆盖，内置一张方块风占位图，91 KB），头图向下渐隐到白色、正文卡片压在渐变下沿，其余区域纯白；大厅 / 登录 / 验证三页共用同一套头图、配色与卡片规格。
