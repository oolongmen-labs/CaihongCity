# CaihongCity

彩虹市：独立于钢云纪元的货币与城市玩法，多模块子母项目。

> 本文件为双语：上半为中文，English version below；更新日志只保留中文，放在文件最末尾。

## 模块

| 模块 | id | 职责 |
| --- | --- | --- |
| 货币 | `caihongcity-currency` | 彩虹币物品、钱包、面额与支付（可在其他整合包单独引用） |
| 地图 | `caihongcity-map` | MTR 4.0.5 附属模组：把 MTR 网页线路图整页替换为可自定义页面，含 RMP 导入与两图车站绑定，见 [`caihongcity-map/README.md`](caihongcity-map/README.md) |
| 地图 · 线路图工具（OPanel 扩展） | `caihongcity-map-opanel` | 把线路图工具作为一页挂进 OPanel 仪表板；未装 OPanel 时由地图模组的独立端口提供同一套功能 |
| 交通 | `caihongcity-transit` | 独立子模组：只管交通玩法，与地图**互不依赖**；当前为骨架，见 [`caihongcity-transit/README.md`](caihongcity-transit/README.md) |
| 网页门户 | `caihongcity-portal` | 专用服务端的统一网页入口：单端口、子页面注册、账号注册/登录/改密，供地图、聊天室等模块复用，见 [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md) |
| 聊天室 | `caihongcity-chatroom` | 网页侧聊天：游戏聊天同步到网页并落盘（最近 1024 条），网页发言不回传游戏，见 [`caihongcity-chatroom/README.md`](caihongcity-chatroom/README.md) |
| 资源助手 | `caihongcity-assets` | **仅客户端**：启动读远端 JSON 清单，玩家按键后按 SHA-1 比对本地文件，只补缺失/变更的资源（含 `mods/`，需重启生效，支持断点续传），配置可在《模组菜单》里改；配套托管工具 `tools/assets-host`，见 [`caihongcity-assets/README.md`](caihongcity-assets/README.md) |

后续模块（待建）：城市、商业。

## 彩虹币

- 物品 ID：`caihongcity:chb`（Mc 的 Identifier 强制小写，**不能**写成 `caihongcity:CHB`），代码常量名仍用 `CHB`
- 面额：阶梯 **100 / 50 / 20 / 10 / 5 / 1**，单张默认 100；面额写在物品栈 NBT `Denomination`，阶梯外的值按 0 处理
- 命名空间固定在 `caihongcity`，不借用钢云纪元的命名空间

## 与钢云纪元的兼容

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

`caihongcity-portal`（id `caihongcity_portal`）是地图、聊天室这类「要开网页」模组的**可选前置**，**只支持专用服务端**。没装门户时，地图仍按自己的 `8888` 页面独立工作；门户不会写进地图的 `depends`：

- 统一成一个网页端口（默认 `8890`）与一套登录态；各模块挂自己的子路径（`/map/`、`/chat/`），不再各开端口
- 账号先注册后登录：进服没有账号会在聊天框收到中英双语提示，输入 `/account create <密码>` 生成一次性验证链接；
  浏览器里用服务器实际使用的身份（LittleSkin / authlib-injector / 其他 Yggdrasil）验证，UUID 与游戏角色一致才建号
- 改密 `/account change <旧密码> <新密码>`，同样要浏览器二次验证；改密后该账号所有网页会话立即失效
- `/account` 只能由玩家本人在聊天栏直接输入；控制台、命令方块、`execute as` 一律拒绝
- **大厅 + 登录两页**：`/lobby`（大厅，`/` 同）用**按钮卡片**列出子页面、地图入口与「其他入口」（子页面带需登录角标，外部链接带 ↗ 新标签打开），带「前往登录」按钮；第三方模组可用 `Portal.registerLink(id, title, url[, description])` 把自己的网址挂成按钮，服主也可在配置 `links` 里手写（只接受 `http(s)://` 或站内 `/` 路径）。内置页支持按哈希智能升级：服主没改过就随版本更新，改过则保留；`/login` 是登录页。两页都可**整页替换**——首启把内置页复制到 `config/caihongcity-portal/pages/lobby.html` / `login.html`，直接改文件，刷新即生效（每次请求重读），删了回落内置页
- **需要登录的页面由模块自己决定**：门户**不默认拦截**访客，`Portal.registerModule(id, title, path, true, handler)` 的 `true` 只是大厅上的「需登录」角标；要拦的模块在处理器开头调 `Portal.ensureLogin(exchange)`，未登录就 302 到 `/login?next=<原地址>`，登录成功后自动回跳，`next` 只认站内 `/` 开头路径。所有页面共用同一个 `cc_portal` Cookie，登录态天然一致
- 账号存 `config/caihongcity-portal/accounts.json`（PBKDF2-HMAC-SHA256，随机盐）；网页登录默认 **30 天**（`session_days` 按天可改，1–365），会话落盘在 `config/caihongcity-portal/sessions.json`，**服务端重启不掉登录**；改密会立刻吊销该账号全部会话
- 登录限速、验证链接次数、页面路径等都在 `config/caihongcity-portal/config.json`：`login_max_attempts`、`login_window_seconds`、`pending_max_attempts`、`pages.lobby`、`pages.login`；老配置升级时缺失的新键会自动补写
- 验证方式三选一：`provider=yggdrasil`（LittleSkin / authlib-injector，门户代填密码）、`provider=yggdrasil_connect`（LittleSkin OAuth **设备码流**，门户不接触密码，2FA 账号也能用）、`provider=microsoft`（微软正版，Azure Web 应用 + 公网 HTTPS 回调 + client secret）；每个服主配置自己的 Azure 应用，配置步骤见 [`caihongcity-portal/README.md`](caihongcity-portal/README.md)
- 地图反代：装了 `dynmap` / `squaremap`，或装了 `MTR` 但**没装**彩虹市地图时，门户接管它们的网页，统一走 `/dynmap/`、`/squaremap/`、`/mtr/` 前缀，**不需要登录**；开关与端口在 `config/caihongcity-portal/proxy.json`（默认按已装模组自动探测，`backend` 手动指定优先级最高）。HTTP 与 SSE 全量转发，WebSocket 降级为轮询（返回 501 并提示直连后端端口）；dynmap 的 `%uXXXX` 世界名编码会在转发前转成标准 UTF-8 百分号编码。
- 设计、路由、给模块的 API 见 [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md)；微软正版登录的 Azure 配置与排错见 [`docs/MICROSOFT_LOGIN_SETUP.md`](docs/MICROSOFT_LOGIN_SETUP.md)；LittleSkin 设备码登录（各服主自备 OAuth 应用）见 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](docs/PORTAL_YGGDRASIL_CONNECT.md)

## 徽标

| 子项目 | 图标 |
| --- | --- |
| 地图 `caihongcity-map` | <img src="caihongcity-map/src/main/resources/assets/caihongcity_map/icon.png" width="72"> |
| 货币 `caihongcity-currency` | <img src="caihongcity-currency/src/main/resources/assets/caihongcity-currency/icon.png" width="72"> |
| 投影仪 `caihongcity-projector` | <img src="caihongcity-projector/src/main/resources/assets/caihongcity_projector/icon.png" width="72"> |

三枚图标同属“彩虹市市徽”视觉体系：渐变双圆环 + 彩虹拱 + 深灰城市剪影，各自加入交通（悬索桥与双轨）、货币（彩虹“彩”字金币）、投影仪（彩虹光束）元素，512×512 PNG，已写入各模块 `fabric.mod.json` 的 `icon` 字段。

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
| 货币 API | `docs/CURRENCY_API.md` | 面额阶梯、NBT `Denomination`、钱包格式、跨模组货币契约 | 改货币物品、面额、钱包或对接其他模组 |
| 地图模块 | `caihongcity-map/README.md` | 地图功能、安装、MTR 兼容、门户可选关系 | 安装/使用地图，或判断功能归属 |
| 自定义线路图 | `caihongcity-map/CUSTOMIZE.md` | 首页来源、`config.json`、换肤/整页替换/随包默认 | 改线路图页面或排查“改动没生效” |
| 地图发布文案 | `caihongcity-map/MODRINTH.md` | Modrinth 标题、摘要、分类、环境与许可文案 | 发布/更新 Modrinth 页面 |
| 官方线路图功能研判 | `docs/TRANSIT_MAP_FEATURES.md` | MTR 4.0.5 官方页面功能清单、API 形状与证据 | 还原官方功能、核对接口行为 |
| 线路图主题可行性 | `docs/TRANSIT_MAP_THEME.md` | 注入式改样式 vs 整页替换的边界与成本 | 决定主题方案、评估 CSS 能改什么 |
| RMP 导入设计 | `docs/RMP_IMPORT_DESIGN.md` | RMP JSON 契约、渲染、orphan、车站绑定与分期 | 导入/渲染 RMP，或改绑定规则 |
| 链路状态 | `docs/STATUS.md` | 十一条链路（门户/反代/地图/聊天室/交通/投影仪/货币/兼容/存档/构建/资源助手）逐环状态 + 实机测试清单 | **发版前**看还有哪些 🟡 待实机；测完往里填记录 |
| 线路图工具 / OPanel | `docs/OPANEL_TOOL_DESIGN.md` | 网页工具、OPanel 扩展、端口/密钥/登录、接口契约 | 改工具网页、OPanel 集成或权限 |
| 网页门户设计 | `docs/PORTAL_DESIGN.md` | 门户架构、路由、账号流程、给模块的 API、安全边界 | 改门户、登录、会话或子模块接入 |
| 资源助手设计 | `docs/ASSETS_HELPER_DESIGN.md` | 入口、勾选、哈希比对、增量下载、签名、硬边界 | 改资源助手，或部署清单托管 |
| 控制台汉化兼容 | `docs/SERVERLANG_COMPAT.md` | 命令文案的 key + 兜底机制、语言表放哪、覆盖与不覆盖范围、加新文案步骤、复验命令 | 装/升级 serverlang、控制台语言不对、想加新文案 |
| 资源助手测试 | `docs/ASSETS_HELPER_TESTING.md` | 服务端自测命令、12 条客户端用例、判据速查、排错表 | **发版前**、第一次部署、排查「没生效」 |
| 资源助手模块 | `caihongcity-assets/README.md` | 配置项、清单格式、使用步骤、边界 | 安装/配置客户端资源助手 |
| 资源托管工具 | `tools/assets-host/README.md` | `scan` 生成清单 / `serve` 内嵌 HTTP、目录约定、参数、安全提醒 | 在服务器上托管清单与资源文件 |
| 微软登录操作 | `docs/MICROSOFT_LOGIN_SETUP.md` | Azure 应用注册、门户配置、服务端前提、排错 | **部署微软正版登录时** |
| LittleSkin 设备码登录 | `docs/PORTAL_YGGDRASIL_CONNECT.md` | OAuth 应用注册与白名单、`yggdrasil_connect` 配置、预期效果、安全边界、排错、自测命令 | **部署 LittleSkin 登录、玩家不想把密码填进门户时** |
| 门户模块 | `caihongcity-portal/README.md` | 门户安装、命令、Yggdrasil/Microsoft 配置入口 | 安装/运维门户 |
| 聊天室模块 | `caihongcity-chatroom/README.md` | 聊天室两种模式、单向规则、配置、记录文件、接口与排错 | 部署聊天室、改记录上限或排查收发问题 |
| OPanel 扩展 | `caihongcity-map-opanel/README.md` | OPanel 扩展安装、依赖与登录态 | 安装/升级 OPanel 扩展 |
| 交通模块 | `caihongcity-transit/README.md` | 交通骨架边界、配置目录、构建 | 开发交通玩法 |
| 投影仪模块 | `caihongcity-projector/README.md` | 投影仪用法、配方、资源包图片、白名单 | 安装/使用投影仪 |
| 内置示例说明 | `caihongcity-map/src/main/resources/caihongcity_map/examples/README.md` | 内置线路图示例的文件结构与替换方式 | 修改随包默认页面 |
| 投影仪第三方许可 | `caihongcity-projector/NOTICE.md` | 上游来源、改动清单、第三方库许可 | 分发投影仪 jar 前 |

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

Rainbow City: currency and city gameplay, independent of Steelcloud Era. A multi-module parent project with sub-projects.

> Chinese version above, English version here. Changelog is kept in Chinese only, at the end of this file.

## Modules

| Module | id | Responsibility |
| --- | --- | --- |
| Currency | `caihongcity-currency` | Rainbow currency item, wallet, denominations and payments (can be referenced standalone from other modpacks) |
| Map | `caihongcity-map` | Add-on for MTR 4.0.5: replaces MTR's web map page with a customizable page, including RMP import and station binding between the two maps, see [`caihongcity-map/README.md`](caihongcity-map/README.md) |
| Map · route tool (OPanel extension) | `caihongcity-map-opanel` | Mounts the route tool as a page inside the OPanel dashboard; without OPanel the map mod serves the same tool on its own port |
| Transit | `caihongcity-transit` | Independent sub-module: transit gameplay only, **no** dependency in either direction with the map; currently a skeleton, see [`caihongcity-transit/README.md`](caihongcity-transit/README.md) |
| Web portal | `caihongcity-portal` | Single web entry for dedicated servers: one port, sub-page registration, account register/login/change-password, reused by map, chatroom and others, see [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md) |
| Chatroom | `caihongcity-chatroom` | Web-side chat: in-game chat mirrored to the web and persisted (latest 1024 lines), web messages are never sent back into the game, see [`caihongcity-chatroom/README.md`](caihongcity-chatroom/README.md) |
| Assets helper | `caihongcity-assets` | **Client-only**: reads a remote JSON manifest on start; a key press compares local files by SHA-1 and fetches only missing/changed assets (including `mods/`, effective after restart, with resume); configurable in Mod Menu; hosting tool `tools/assets-host`, see [`caihongcity-assets/README.md`](caihongcity-assets/README.md) |

Planned modules (not created yet): city, commerce.

## Rainbow currency

- Item ID: `caihongcity:chb` (Minecraft's Identifier is lowercase-only, **never** `caihongcity:CHB`); the code constant is still named `CHB`
- Denominations: **100 / 50 / 20 / 10 / 5 / 1**, a single item defaults to 100; the denomination lives in stack NBT `Denomination`, values outside the ladder are treated as 0
- Namespace is fixed to `caihongcity`; Steelcloud Era's namespace is never borrowed

## Compatibility with Steelcloud Era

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

`caihongcity-portal` (id `caihongcity_portal`) is an **optional prerequisite** for modules that need a web page (map, chatroom), and **dedicated servers only**. Without the portal the map still runs its own `8888` page; the portal is never declared in the map's `depends`:

- One web port (default `8890`) and one login state; each module mounts its own sub-path (`/map/`, `/chat/`) instead of opening ports of its own
- Accounts are registered before login: a player without an account gets a bilingual hint in chat and runs `/account create <password>` to get a one-time verification link;
  the browser verifies the identity the server actually uses (LittleSkin / authlib-injector / other Yggdrasil), and an account is only created when the UUID matches the in-game character
- Password change `/account change <old> <new>` also requires browser verification; all web sessions of that account are invalidated immediately
- `/account` can only be typed by the player in chat; console, command blocks and `execute as` are always rejected
- **Lobby and login pages**: `/lobby` (the lobby, also `/`) renders sub-pages, map entries and "other entries" as **button cards** (sub-pages carry a "login required / public" badge, external URLs open in a new tab) plus a "go to login" button; other mods can expose their own URL as a button via `Portal.registerLink(id, title, url[, description])`, and the owner can hand-write entries in the `links` config array (`http(s)://` or site-relative `/` paths only). Bundled pages upgrade themselves by content hash until the owner edits them; `/login` is the sign-in page. Both support **full-page replacement** — on first start the bundled pages are copied to `config/caihongcity-portal/pages/lobby.html` and `login.html`, edit them directly, a browser refresh picks it up (re-read on every request), and a missing file falls back to the bundled page
- **Login gating is opt-in per module**: the portal no longer blocks anonymous visitors itself; `Portal.registerModule(id, title, path, true, handler)` only marks the module as "requires login" on the lobby. A module that wants gating calls `Portal.ensureLogin(exchange)` first; anonymous visits then get a 302 to `/login?next=<original url>` and return after signing in. `next` only accepts same-site `/`-prefixed paths. Every page shares one `cc_portal` cookie, so the session is consistent everywhere
- Accounts live in `config/caihongcity-portal/accounts.json` (PBKDF2-HMAC-SHA256, random salt); web login lasts **30 days** by default (`session_days`, in days, 1–365) and sessions are persisted to `config/caihongcity-portal/sessions.json`, so **a server restart does not log players out**; changing the password revokes every session of that account immediately
- Login throttling, verification-link attempts and page paths are all in `config/caihongcity-portal/config.json`: `login_max_attempts`, `login_window_seconds`, `pending_max_attempts`, `pages.lobby`, `pages.login`; keys added in newer versions are written into an existing file automatically; `links` adds extra buttons to the lobby
- Three verification providers: `provider=yggdrasil` (LittleSkin / authlib-injector, the portal **fills in the password**), `provider=yggdrasil_connect` (LittleSkin OAuth **device authorization grant**: the portal never sees the password, and 2FA accounts work), or `provider=microsoft` (Azure Web App + public HTTPS callback + client secret); every server owner configures their own app, steps in [`caihongcity-portal/README.md`](caihongcity-portal/README.md)
- Map reverse proxy: with `dynmap` / `squaremap` installed, or with `MTR` installed but **without** the CaihongCity map, the portal takes over their pages under `/dynmap/`, `/squaremap/` and `/mtr/`, **no login required**; switches and ports are in `config/caihongcity-portal/proxy.json` (auto-detected from installed mods by default, a manual `backend` wins). HTTP and SSE are forwarded in full, WebSocket degrades to polling (501 with a hint to connect to the backend port directly); dynmap's `%uXXXX` world-name encoding is converted to standard UTF-8 percent-encoding before forwarding
- Architecture, routing and the module-facing API: [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md); Microsoft login setup and troubleshooting: [`docs/MICROSOFT_LOGIN_SETUP.md`](docs/MICROSOFT_LOGIN_SETUP.md); LittleSkin device-code login (each owner registers their own OAuth app): [`docs/PORTAL_YGGDRASIL_CONNECT.md`](docs/PORTAL_YGGDRASIL_CONNECT.md)

## Logos

| Sub-project | Icon |
| --- | --- |
| Map `caihongcity-map` | <img src="caihongcity-map/src/main/resources/assets/caihongcity_map/icon.png" width="72"> |
| Currency `caihongcity-currency` | <img src="caihongcity-currency/src/main/resources/assets/caihongcity-currency/icon.png" width="72"> |
| Projector `caihongcity-projector` | <img src="caihongcity-projector/src/main/resources/assets/caihongcity_projector/icon.png" width="72"> |

All three icons belong to one "CaihongCity city emblem" family: a gradient double ring, a rainbow arch and a dark-grey city silhouette, each adding its own motif (suspension bridge and double track for transit, a gold coin with the character 彩 for currency, a rainbow light beam for the projector). 512×512 PNGs, already wired into each module's `icon` field in `fabric.mod.json`.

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

## Route tool (web)

Moved "import a route page / bind stations between the two maps / preview the result" from local commands onto the web, admin-only:

- **With OPanel**: appears as an extension page in the OPanel sidebar (`/panel/ext/caihongcity-tool/`), login handled by OPanel, no extra port.
  Verified on a real install of **OPanel 2.2.13 + Fabric 1.20.1 (Loader 0.16.14)**: sidebar entry visible, extension page usable,
  API under `/api/extension/caihongcity-tool/…`. Note OPanel 2.2.13 requires Fabric Loader ≥ 0.16.14.
- **With OPanel but without the companion extension**: the map mod detects it, prints a WARN banner at startup (missing `caihongcity-map-opanel-*.jar`, what breaks, how to fix) and tells privileged players once on join; re-checked on every join, so the notice disappears without a restart once the jar is in place.
- **Without OPanel**: listens on `webServerPort` from `config/opanel.json` (default 3000),
  with the same access key, hash algorithm and initial key file location as OPanel (`opanel/INITIAL_ACCESS_KEY.txt`),
  so installing OPanel later can reuse the same key.
- Startup: starts listening once the server is up; the console prints the address and where the key file is.
- Key: a random 16-character string generated on first start, written in plain text to `opanel/INITIAL_ACCESS_KEY.txt`, deleted after the first login;
  if it is lost, delete `accessKey` in `config/opanel.json` and restart to regenerate (same behaviour as OPanel).
- Features: edit/roll back `index.html`, `theme.css`, `theme.js`, `rmp/render.js`, `priority.json`;
  one-to-one station binding, cleanup of many-to-one, rebuild by station name; **whole-route batch binding** (pick the route and start/end on both sides, align by index, preview then write;
  unequal lengths bind the shorter run and list the unbound stations);
  **undo / redo** the last 32 binding steps (timeline plus cursor, undo never deletes records, `Ctrl+Z` / `Ctrl+Shift+Z`);
  live preview of the finished page served by the MTR port on the right, auto-refresh within 3 seconds after saving.
- Design, API contract and milestones: [`docs/OPANEL_TOOL_DESIGN.md`](docs/OPANEL_TOOL_DESIGN.md).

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
| Link status | `docs/STATUS.md` | Eleven links (portal/proxy/map/chatroom/transit/projector/currency/compat/save/build/assets) stage by stage + live test checklist | **Before a release** to see what is still 🟡; fill in results after testing |
| Route tool / OPanel | `docs/OPANEL_TOOL_DESIGN.md` | Web tool, OPanel extension, port/key/login, API contract | Changing the tool page, OPanel integration or permissions |
| Portal design | `docs/PORTAL_DESIGN.md` | Portal architecture, routing, account flow, module API, security boundary | Changing the portal, login, sessions or module integration |
| Assets helper design | `docs/ASSETS_HELPER_DESIGN.md` | Entry points, selection, hash compare, incremental download, signing, hard boundaries | Changing the helper, or hosting the manifest |
| ServerLang compatibility | `docs/SERVERLANG_COMPAT.md` | Key + fallback mechanism for command text, where the language tables live, what is covered, how to add a message, how to re-verify | Installing/upgrading serverlang, wrong console language, adding a message |
| Assets helper testing | `docs/ASSETS_HELPER_TESTING.md` | Server-side self-check commands, 12 client cases, evidence table, troubleshooting | **Before a release**, first deployment, debugging "it did nothing" |
| Assets helper module | `caihongcity-assets/README.md` | Config keys, manifest format, usage, boundaries | Installing or configuring the client helper |
| Assets hosting tool | `tools/assets-host/README.md` | `scan` to build a manifest / `serve` embedded HTTP, layout, options, safety notes | Hosting the manifest and files on a server |
| Microsoft login setup | `docs/MICROSOFT_LOGIN_SETUP.md` | Azure app registration, portal config, server prerequisites, troubleshooting | **Deploying Microsoft login** |
| LittleSkin device-code login | `docs/PORTAL_YGGDRASIL_CONNECT.md` | OAuth app registration and whitelist, `yggdrasil_connect` config, expected behaviour, security boundary, troubleshooting, self-test commands | **Deploying LittleSkin login, or players do not want to type their password into the portal** |
| Portal module | `caihongcity-portal/README.md` | Portal install, commands, Yggdrasil/Microsoft config entry points | Installing/operating the portal |
| Chatroom module | `caihongcity-chatroom/README.md` | Two chatroom modes, one-way rule, config, history file, API and troubleshooting | Deploying the chatroom, changing the history cap, debugging send/receive |
| OPanel extension | `caihongcity-map-opanel/README.md` | Extension install, dependencies and login state | Installing/upgrading the OPanel extension |
| Transit module | `caihongcity-transit/README.md` | Skeleton boundaries, config directory, build | Developing transit gameplay |
| Projector module | `caihongcity-projector/README.md` | Projector usage, recipe, resource-pack images, whitelist | Installing/using the projector |
| Bundled sample | `caihongcity-map/src/main/resources/caihongcity_map/examples/README.md` | File layout of the bundled route page and how to replace it | Editing the bundled default page |
| Projector third-party licence | `caihongcity-projector/NOTICE.md` | Upstream source, change list, third-party library licences | Before distributing the projector jar |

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

- 2026-12-13：自定义样式改为**按模块分文件**：门户页面用 `config/caihongcity-portal/pages/custom.css`（`/custom.css`），反代的地图页单独用 `pages/maps.css`（`/maps.css`），聊天室用自己模组的 `config/caihongcity-chatroom/custom.css`（门户模式 `/chat/custom.css`、独立模式 `/custom.css`），三者互不共用。

- 2026-12-13：门户新增**样式自定义** `config/caihongcity-portal/pages/custom.css`：首启生成带注释模板、每次请求重读、写进 `</head>` 末尾，自动挂到大厅 / 登录 / 验证、反代的 dynmap / squaremap / MTR 页面与挂载的聊天室；内置页把颜色、圆角、内容宽度、头图高度抽成 CSS 变量，`<body>` 加 `cc-page-<页面>` 标识便于分页覆盖。聊天室独立模式另有 `config/caihongcity-chatroom/custom.css`。整页替换能力保留，二者可叠加。

- 2026-12-13：门户内置页统一改为**浅色主题 + 顶部头图**：新增 `/hero.jpg` 路由（可用 `config/caihongcity-portal/pages/hero.*` 覆盖，内置一张方块风占位图，91 KB），头图向下渐隐到白色、正文卡片压在渐变下沿，其余区域纯白；大厅 / 登录 / 验证三页共用同一套头图、配色与卡片规格。

- 2026-12-12：新增 [`docs/COMMANDS_REFERENCE.md`](docs/COMMANDS_REFERENCE.md) **命令总表**：`/account create|change`、`/caihong chat url`（`/chc` 别名）、`/caihongmap`（`/caihongtransit` 别名，7 个子命令 + 仅 CLI 的 `bind` 系列）、客户端 `/caihong assets[ sync]`，逐条写清端、权限、参数、效果与拒绝条件；并标注 `currency`/`projector`/`debug`/`caihong transit` 尚未实现。测试服实测 `/caihongmap help`、`/chc chat url`、未实现命令报错行为与 `pending_minutes=15`、`min_password_length=8` 默认值。

- 2026-12-12：门户**默认不拦截**「需登录」子页面的访客：`requiresLogin` 降级为大厅角标，拦截能力保留为 `Portal.ensureLogin`，由模块自行调用。

- 2026-12-12：聊天室消息带头像（登录用户按服务器登录方式取 mc-heads / LittleSkin，失败退回首字方块），未登录发言显示为「访客」且无头像；`require_login_to_read=true` 改为「访客只读」而不拦访问。

- 2026-12-12：聊天室 `require_login_to_read` 默认改为 `true`（门户模式下看聊天需先登录）；门户新增页面 API `/portal-api.js`（`CaihongPortal.addLink` 等）与 `GET /api/links`，自定义大厅页一行即可加按钮。

- 2026-12-12：门户 LittleSkin 登录新增**授权码流**（`flow=code`）：`/api/browser/start` + `/api/browser/callback`（`/api/microsoft/*` 保留别名），配置新增 `flow` / `client_secret` / `redirect_uri` / `authorization_endpoint` / `token_endpoint`，`auto` 时有 secret 走授权码流、无 secret 走设备码流；验证页按钮文案按 `title` 显示。详见 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](docs/PORTAL_YGGDRASIL_CONNECT.md)。

- 2026-12-12：对齐 **serverlang `0f0554c`**（它这次改了查找顺序、新增 `translateIn`、修了两参 `translate` 误绑）：我们的 `register(key, language, pattern)` 签名未变，代码无需改动；复验 `en_us` / `zh_cn` 双向通过、`serverlang missing` 无本模组 key。已知差异：控制台选 `zh_tw` 会落到 `en_us` 兜底（要繁体需补一张 `zh_tw.json`）。细节见 [`docs/SERVERLANG_COMPAT.md`](docs/SERVERLANG_COMPAT.md) 第 7 节。

- 2026-12-12：三个服务端模块（门户 / 聊天室 / 地图）**兼容 ServerLang（汉化控制台）**：命令回执改成 `L10n.t(key, 中文兜底, args)`，装了 ServerLang 时反射注册 `en_us` / `zh_cn` 语言表（`assets/<modid>/serverlang/*.json`），控制台按 `/serverlang set` 输出；没装则照旧显示中文。`fabric.mod.json` 只写 `recommends`，不硬依赖。踩到的坑写进 [`docs/SERVERLANG_COMPAT.md`](docs/SERVERLANG_COMPAT.md)：语言表若放 `assets/<modid>/lang/`，Fabric 专用服务端会把它并入服务器语言表，导致没装 ServerLang 也全变英文。测试服实测 `zh_cn` / `en_us` 双向通过、`serverlang missing` 无本模组 key。

- 2026-12-12：补**资源助手测试文档** [`docs/ASSETS_HELPER_TESTING.md`](docs/ASSETS_HELPER_TESTING.md)：服务端 `curl` 自测（两次 scan 哈希一致、`Range` 206、越界 404、签名验签）、12 条客户端用例（清单加载/三入口/默认勾选/落盘/SHA 一致/幂等/变更只下一条/断点续传/签名四种场景/越界拒绝/不合规仅提示/版本过滤/设置生效）、判据速查与排错表；仓库内置 `tools/assets-host/example/`（两个小文件 + 清单）供五分钟冒烟；`docs/STATUS.md` 新增第 11 条「资源助手」链路，`docs/COMMANDS.md` 记录 `/caihong assets` 为客户端命令。

- 2026-12-12：资源助手改为**清单式勾选下载**：新增「下载文件」界面（标题屏幕左下角按钮、物品栏界面左下角按钮、`/caihong assets`，`/caihong assets sync` 打开即下），每行一个复选框，默认勾选「合规 + 本地不存在」的文件，支持全选/清空/滚轮翻页；勾到不合规项给提示但不阻止下载。合规范围默认改为**所有目录 + 所有后缀**（`allowed_dirs`、`allowed_extensions` 留空即全放开，`allow_mods` 关掉只影响提示）。同时**删除 `root` 配置**：落盘根永远是当前版本文件夹，`..`/绝对路径/盘符与越界一律硬拒绝，这三条没有任何开关。

- 2026-12-12：资源助手**全部可调项进配置**（配置文件 / 《模组菜单》/ 界面设置三页，保存即生效）：下载侧 `threads`、`timeout_seconds`、`max_retries`、`retry_backoff_ms`、`proxy_url`、`backup_before_overwrite`、`backup_keep`（0/1/多份带时间戳并自动裁剪）、`cleanup_part`、`part_keep_days`；安全侧 `allowed_dirs`、`allowed_extensions`、`allow_mods`；启动侧 `startup_mode`（只拉清单 / 拉清单并比对 / 都不做，旧键 `auto_check_on_start` 自动映射）；界面侧 `open_key`（按键名直接写进配置，`K`/`F7`/`right_shift` 均可）、`show_same`、`show_skipped`、`max_rows`、`language`（中英）。新增 `Net` 统一出口（超时/UA/代理），全部界面文案走 `Lang`，不再有写死的中文。

- 2026-12-12：资源助手支持**清单签名（Ed25519）**：`tools/assets-host` 新增 `keygen`（私钥写文件、公钥打印），`scan`/`serve` 加 `--sign-key` 后产出 `manifest.json.sig`；客户端新增配置 `public_key`（配置文件或《模组菜单》设置页可改，支持整段 PEM 粘贴），非空即强制验签，`.sig` 缺失或验不过整份拒绝；签名模式下 `serve` 的清单版本号改用「文件数 + 最新 mtime」指纹，保证每次现算的字节一致。已用独立程序验证：正常清单 `verify=true`、改一字节 `false`。

- 2026-12-12：资源助手支持**断点续传**：中断后保留 `*.part`，下次按已有长度发 `Range: bytes=N-` 接着下；服务器回 206 追加、回 200（不支持 Range）从 0 重写、回 416（远端换过文件）删半成品重来；只有长度/哈希校验失败才判定需要整条重下，网络异常最多重试 3 次（0.6s/1.2s 退避）。`tools/assets-host serve` 端本就支持 `Range`，两端已可直连。

- 2026-12-12：资源助手按确认的形态落地：`path` 相对**当前游戏目录**（版本隔离开启时即 `versions/<版本>/`），清单新增 `name`（**清单名优先于 URL 名**）、`base_url`、`mc` 版本过滤；落盘加 `allowed_dirs` 白名单（默认放行 `resourcepacks/`、`shaderpacks/`、`config/`、`defaultconfigs/`、`mods/`，越界条目显示 `[禁止]`）；下载失败自动重试一次，`mods/` 有改动结束时提示重启；配置项全部可通过《模组菜单》（编译期可选依赖）或界面「设置」修改并即时保存。新增托管工具 `tools/assets-host/AssetsHost.java`（单文件零依赖）：`scan` 生成清单、`serve` 内嵌只读 HTTP（清单现算、支持 `Range` 与 `ETag`、禁目录列表）。


- 2026-12-11：门户拆出**大厅 `/lobby` 与登录 `/login`** 两个页面，均支持整页替换（`config/caihongcity-portal/pages/*.html`，改完刷新即生效，缺失回落内置页）；新增 `Portal.registerModule(id, title, path, requiresLogin, handler)` 与 `Portal.ensureLogin()`，需登录页面统一 302 到 `/login?next=` 并在登录后回跳，`next` 只认站内路径；门户新增 `login_max_attempts`、`login_window_seconds`、`pending_max_attempts`、`pages` 配置，老配置自动补写新键。实机验证：大厅 → 聊天室 → 跳登录 → 登录 → 自动回到 `/chat/`，同一 Cookie 三页一致。

- 2026-12-11：**用户可见数值全部进配置**（只走服务端配置文件，不加命令）：聊天室新增 `standalone_bind`、`nickname_max_length`、`stream_ping_seconds`、`stream_queue_size`、`sse_retry_ms`、`require_login_to_read`；门户新增登录限速与验证链接次数；老配置缺失键自动补写。

- 2026-12-11：地图模组新增 **OPanel 兼容检查**（`OpanelCompat`）：装了 OPanel 但 `opanel/extensions/` 里没有 `caihongcity-map-opanel-*.jar` 时，启动打 WARN 横幅、有权限玩家进服收到中英双语提示，每次进服重新检查。**不合并 OPanel 扩展进地图模块**（许可与类加载器隔离都不划算），继续以独立扩展 jar 分发。

- 2026-12-12：门户大厅首页改为**按钮卡片**（子页面 / 地图入口 / 其他入口），新增 `Portal.registerLink(...)` 让其他模组把自己的网址提供为首页按钮、配置新增 `links` 数组供服主手写入口（非法地址拒绝），大厅内置页支持按哈希智能升级（未修改则自动更新）。门户 README 新增「页面一览」表。
- 2026-12-12：设备码登录改**长轮询**（`/api/device/poll?wait=1`，服务端最多等 20 秒），浏览器空闲请求由约 12 次/分钟降到约 3 次/分钟；`DeviceFlowStore` 增加过期清理，玩家关页面不会把条目留在内存。网页会话改为**落盘持久化**（`config/caihongcity-portal/sessions.json`，权限 `600`），`session_days` 按天配置（默认 30，1–365），**服务端重启不再掉登录**，改密仍立即吊销该账号全部会话。`STATUS.md` 新增设备码登录 12 条测试表。
- 2026-12-12：门户新增 **LittleSkin 设备码登录** `provider=yggdrasil_connect`：服主各自注册 LittleSkin OAuth 应用并填 `client_id`，玩家在 LittleSkin 官方页面登录并选角色，门户按 OAuth 设备码流轮询，ID 令牌按 JWKS 验签（RS256/PS256/ES256，校验 `iss`/`aud`/`exp`）后从 `selectedProfile` 取 UUID 与游戏角色比对；**门户全程不接触密码**，2FA 账号也能用。新增 `/api/device/start`、`/api/device/poll`，验证页新增验证码展示与自动轮询，配置新增 `yggdrasil_connect` 块（缺键自动补写）。新增 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](docs/PORTAL_YGGDRASIL_CONNECT.md)，门户 README 合并重复章节并把变更记录移到末尾。
- 2026-12-10：新增 **链路状态文档** `docs/STATUS.md`：按「产物 → 传输 → 消费端」拆出门户、地图反代、地图/线路图、聊天室、交通、投影仪、货币、跨仓库兼容、存档、构建共 10 条链路，逐环标 ✅/🟡/🟠/⛔，附 P0/P1/P2 实机清单与实测记录表；README 文档索引已加链接。同时统一文档机制：**更新日志固定放文档末尾**，只保留最近 20 条，多出的归档到 `docs/CHANGELOG_ARCHIVE.md`。

- 2026-12-10：门户新增 **地图反代**：`dynmap`、`squaremap`、以及未装彩虹市地图时的 `MTR` 原版网页统一由门户端口以 `/dynmap/`、`/squaremap/`、`/mtr/` 前缀对外，无需登录；配置见 `config/caihongcity-portal/proxy.json`，WebSocket 降级为轮询，门户首页新增「地图入口」。

- 2026-12-09：新增 **彩虹市：聊天室**（`caihongcity-chatroom`，id `caihongcity_chatroom`）：游戏内玩家聊天实时同步到网页并落盘（`config/caihongcity-chatroom/history.jsonl`，只留最近 1024 条），网页发言**不回传**游戏、不写服务端日志；装了门户时挂在门户 `/chat/` 并复用门户账号（可选前置），没装则自带 `8891` 端口用昵称登录；两种模式都允许匿名只读。

- 2026-12-07：清理历史分支 `feat/texture-parity`（与 main 无共同祖先的旧快照，内容已被 main 取代）。
  其中唯一未进 main 的文件 `docs/VERSIONING.md` 已补到 main 并登记进文档索引；分支本身已删除。

- - 2026-12-06：**修复投影仪挖了不掉 / 加载器口径统一**。
  `caihongcity-projector:projector` 硬度 20 却既不要求工具、也不在任何 `mineable` 标签里，徒手挖等于白挖；
  现在加 `requiresCorrectToolForDrops()` 并登记 `data/minecraft/tags/blocks/mineable/pickaxe.json`（任意镐，不设等级门槛），
  掉落表 `data/caihongcity_projector/loot_tables/blocks/projector.json` 原本正确、未改。
  同时五个模块的 `fabricloader` 下界与 `gradle.properties` 的 `loader_version` 统一为 **0.16.10**（原 0.15.0 / 0.15.11 混杂），与钢云纪元、BottleCapMod 对齐，一个 loader 版本即可装齐三个模组。

- 2026-12-06：`caihongcity-map` 的 MTR 依赖从 `>=4.0.5` 收窄为 `>=4.0.5 <4.1.0`：`WebserverMixin` 打的是 MTR 内部类
  `org.mtr.core.servlet.Webserver#addServlet`（`defaultRequire: 1`），大版本换了内部结构就是启动崩服，不如让加载器前置报「依赖不满足」。
  同时把该 mixin 的 `@Mixin(targets = "...")` 改成 `@Mixin(value = Webserver.class, remap = false)`，消除「public 类应写在 value」的编译告警，行为不变。

- 2026-12-06：建立文档索引：根 README 只做总索引，跨模块/契约/运维文档放 `docs/`，模块安装与使用放各模块 README；新增/移动文档须同步索引与“什么时候看”。

- 2026-12-06：门户加入 **Microsoft 正版登录**（授权码 + PKCE + Web 回调）与可选前置说明；新增 **彩虹市：网页门户**（`caihongcity-portal`，id `caihongcity_portal`，端口 8890）：专用服务端限定、
  统一网页宿主与子页面注册、`/account create|change` + 浏览器 Yggdrasil 验证、PBKDF2 账号存储、登录会话与 CSRF/Origin 校验；
  拦截 `execute` 冒充；微软验证走 Azure Web 应用授权码 + PKCE + HTTPS 回调，每个服主配置自己的 client id/secret。见 [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md)。

- 2026-12-06：模组拆分：原「彩虹市：交通」整体改名为 **彩虹市：地图**（`caihongcity-map`，mod id `caihongcity_map`，配置 `config/caihongcity-map/`，OPanel 扩展改名 `caihongcity-map-opanel`，扩展 id 与页面地址不变）；新建独立骨架 **彩虹市：交通**（`caihongcity-transit`，id `caihongcity_transit`，不依赖地图）。
