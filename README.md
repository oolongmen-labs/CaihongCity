# CaihongCity

彩虹市：独立于钢云纪元的货币与城市玩法，多模块子母项目。

## 模块

| 模块 | id | 职责 |
| --- | --- | --- |
| 货币 | `caihongcity-currency` | 彩虹币物品、钱包、面额与支付（可在其他整合包单独引用） |
| 地图 | `caihongcity-map` | MTR 4.0.5 附属模组：把 MTR 网页线路图整页替换为可自定义页面，含 RMP 导入与两图车站绑定，见 [`caihongcity-map/README.md`](caihongcity-map/README.md) |
| 地图 · 线路图工具（OPanel 扩展） | `caihongcity-map-opanel` | 把线路图工具作为一页挂进 OPanel 仪表板；未装 OPanel 时由地图模组的独立端口提供同一套功能 |
| 交通 | `caihongcity-transit` | 独立子模组：只管交通玩法，与地图**互不依赖**；当前为骨架，见 [`caihongcity-transit/README.md`](caihongcity-transit/README.md) |
| 网页门户 | `caihongcity-portal` | 专用服务端的统一网页入口：单端口、子页面注册、账号注册/登录/改密，供地图、聊天室等模块复用，见 [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md) |
| 聊天室 | `caihongcity-chatroom` | 网页侧聊天：游戏聊天同步到网页并落盘（最近 1024 条），网页发言不回传游戏，见 [`caihongcity-chatroom/README.md`](caihongcity-chatroom/README.md) |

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
- 门户**不强制**子模块登录：只提供 `Portal.session()` 与 `/login`，模块自己决定页面是否要求登录
- 账号存 `config/caihongcity-portal/accounts.json`（PBKDF2-HMAC-SHA256，随机盐）；网页登录默认 **30 天**（`session_days` 可改），会话只在内存，重启需重新登录
- 验证方式二选一：`provider=yggdrasil`（LittleSkin / authlib-injector）或 `provider=microsoft`（微软正版，Azure Web 应用 + 公网 HTTPS 回调 + client secret）；每个服主配置自己的 Azure 应用，配置步骤见 [`caihongcity-portal/README.md`](caihongcity-portal/README.md)
- 地图反代：装了 `dynmap` / `squaremap`，或装了 `MTR` 但**没装**彩虹市地图时，门户接管它们的网页，统一走 `/dynmap/`、`/squaremap/`、`/mtr/` 前缀，**不需要登录**；开关与端口在 `config/caihongcity-portal/proxy.json`（默认按已装模组自动探测，`backend` 手动指定优先级最高）。HTTP 与 SSE 全量转发，WebSocket 降级为轮询（返回 501 并提示直连后端端口）；dynmap 的 `%uXXXX` 世界名编码会在转发前转成标准 UTF-8 百分号编码。
- 设计、路由、给模块的 API 见 [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md)；微软正版登录的 Azure 配置与排错见 [`docs/MICROSOFT_LOGIN_SETUP.md`](docs/MICROSOFT_LOGIN_SETUP.md)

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
| 命令规范 | `docs/COMMANDS.md` | `/caihong <module>` 命名规则、现有命令、`/account` 例外 | 新增/修改命令之前 |
| 货币 API | `docs/CURRENCY_API.md` | 面额阶梯、NBT `Denomination`、钱包格式、跨模组货币契约 | 改货币物品、面额、钱包或对接其他模组 |
| 地图模块 | `caihongcity-map/README.md` | 地图功能、安装、MTR 兼容、门户可选关系 | 安装/使用地图，或判断功能归属 |
| 自定义线路图 | `caihongcity-map/CUSTOMIZE.md` | 首页来源、`config.json`、换肤/整页替换/随包默认 | 改线路图页面或排查“改动没生效” |
| 地图发布文案 | `caihongcity-map/MODRINTH.md` | Modrinth 标题、摘要、分类、环境与许可文案 | 发布/更新 Modrinth 页面 |
| 官方线路图功能研判 | `docs/TRANSIT_MAP_FEATURES.md` | MTR 4.0.5 官方页面功能清单、API 形状与证据 | 还原官方功能、核对接口行为 |
| 线路图主题可行性 | `docs/TRANSIT_MAP_THEME.md` | 注入式改样式 vs 整页替换的边界与成本 | 决定主题方案、评估 CSS 能改什么 |
| RMP 导入设计 | `docs/RMP_IMPORT_DESIGN.md` | RMP JSON 契约、渲染、orphan、车站绑定与分期 | 导入/渲染 RMP，或改绑定规则 |
| 线路图工具 / OPanel | `docs/OPANEL_TOOL_DESIGN.md` | 网页工具、OPanel 扩展、端口/密钥/登录、接口契约 | 改工具网页、OPanel 集成或权限 |
| 网页门户设计 | `docs/PORTAL_DESIGN.md` | 门户架构、路由、账号流程、给模块的 API、安全边界 | 改门户、登录、会话或子模块接入 |
| 微软登录操作 | `docs/MICROSOFT_LOGIN_SETUP.md` | Azure 应用注册、门户配置、服务端前提、排错 | **部署微软正版登录时** |
| 门户模块 | `caihongcity-portal/README.md` | 门户安装、命令、Yggdrasil/Microsoft 配置入口 | 安装/运维门户 |
| 聊天室模块 | `caihongcity-chatroom/README.md` | 聊天室两种模式、单向规则、配置、记录文件、接口与排错 | 部署聊天室、改记录上限或排查收发问题 |
| OPanel 扩展 | `caihongcity-map-opanel/README.md` | OPanel 扩展安装、依赖与登录态 | 安装/升级 OPanel 扩展 |
| 交通模块 | `caihongcity-transit/README.md` | 交通骨架边界、配置目录、构建 | 开发交通玩法 |
| 投影仪模块 | `caihongcity-projector/README.md` | 投影仪用法、配方、资源包图片、白名单 | 安装/使用投影仪 |
| 内置示例说明 | `caihongcity-map/src/main/resources/caihongcity_map/examples/README.md` | 内置线路图示例的文件结构与替换方式 | 修改随包默认页面 |
| 投影仪第三方许可 | `caihongcity-projector/NOTICE.md` | 上游来源、改动清单、第三方库许可 | 分发投影仪 jar 前 |

**推荐阅读顺序**：`README` → `COMMANDS` → 对应模块 README → 改契约前看对应 `docs/` 设计 → 部署门户看 `MICROSOFT_LOGIN_SETUP`。

**维护约定**：

- 根目录只放这一份 `README.md` 做索引，不新开“临时说明.md”。
- 一个主题一个文档；跨模块契约放 `docs/`，模块安装/使用放模块 README。
- 文档内容变更与代码同一次提交；README 的「变更记录」补一句。
- 新增文档必须同时补本表，写明用途和“什么时候看”。

## 许可

- 仓库其余部分：**MIT**，见 [`LICENSE`](LICENSE)。
- `caihongcity-map-opanel` 子项目：**GPL-3.0**（因链接 GPL-3.0 的 `opanel-api`），
  见 [`caihongcity-map-opanel/LICENSE`](caihongcity-map-opanel/LICENSE)。仅覆盖该目录产出的扩展 jar。

## 变更记录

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
- 2026-12-06：首启自动迁移 `config/caihongcity-transit/` → `config/caihongcity-map/`（仅当旧目录含 `map/`，避免误搬新交通的配置；重命名失败退化为递归复制，保留旧目录不删）。
- 2026-12-06：线路图页搜索按「为什么看不见」区分：种类被关掉的站**仍能搜到**，打开时自动打开相关种类并标提示；
  被铁路仪表板「在线路图上隐藏」的站不再出现在搜索结果里（两种混合时以能否恢复显示为准）。
- 2026-12-06：图例元素（`legend: true` 或 `legend.json` 的 keys，减去 `disable`）彻底退出绑定候选：
  「线路图车站」下拉与「按站名重建」都不再出现图例节点（实测 116 → 104，13 个里 1 个已被 `disable` 放回）。
- 2026-12-06：线路图页可见性彻底改成**两档**——「全览」（整张线网完整落在可见范围内，只显示最高优先级车站）
  与「局部」（线网超出可见范围，只实时计算/绘制视口内元素），删除所有「全量可见性计算」与旧的 `bands` 比例分档；
  缩放范围改为「最小＝整张图刚好占屏幕高/宽 2/3、最大＝精确 `maxZoom`（默认 6）」，滚轮/按钮/接口统一走同一套上下限；
  每次进入页面自动用「适中」比例（全览比例 × 1.6）；`window.CaihongMap` 补齐视图/缩放/可见性/维度/玩家等接口，
  并提供 `window.M` 别名（固定维护在 `caihongcity-map/CUSTOMIZE.md`）。
- 2026-12-06：交路绑定不再因「RMP 段比 MTR 段长」拒绝：按较短一段对位绑完，剩下的不绑定并在预览里列出站名。
- 2026-12-06：线路图工具扩展在 **OPanel 2.2.13** 上真机装通：修正扩展类加载器看不到模组类的问题（沿类加载器链 + Fabric 模组路径兜底），
  修正扩展页在 `/panel/ext/…` 与 `/api/extension-res/…` 下的接口基址识别；实测侧边栏入口、状态接口 `host: ready`、绑定/时间线接口均正常。
- 2026-12-06：新增 `caihongcity-map-opanel` 子项目（GPL-3.0）与线路图工具网页化设计 [`docs/OPANEL_TOOL_DESIGN.md`](docs/OPANEL_TOOL_DESIGN.md)；确定与 OPanel 2.2.x 的兼容方式（扩展页 + 独立端口二选一），仓库其余部分转为 MIT。
- 2026-12-06：绑定历史改成**时间线 + 游标**：撤回只是把光标往回挪（不删记录），可 `重做`（`Ctrl+Shift+Z` / `Ctrl+Y`），
  也能在「绑定时间线」里跳到任意一步；只有在撤回状态下做新操作时才丢弃光标之后的记录。快捷键 `Ctrl+Z` 撤回。
- 2026-12-06：交路绑定支持**自选起点与终点**（默认取交路首末站、绑到终点即止），RMP 段比 MTR 段长时直接报「绑定失败」
  并给出中文原因，MTR 段更长时列出不会被绑定的站名；两个页面（线路图页 8888 / 工具页 3000）的**所有下拉菜单都带搜索框**；
  线路图页的可见性计算收敛为「跨档位边界整体算一次 + 每帧只算视口内车站」，缩放时不再全量重算。
- 2026-12-06：绑定新增「按交路整条批量绑定」与「撤回（保留 32 条）」：RMP 侧按 `lineCode`+`color` 检测线路并拆成正/反向交路，MTR 侧用 `routes`；两侧各选起点后按下标逐站对位，预览通过后一次写入，可整条撤回。
- 2026-12-06：线路图工具 M1/M2 完成：独立端口（`config/opanel.json` 的 `webServerPort`）、OPanel 同款密钥与哈希（内置 jBCrypt）、文件编辑/备份/回滚、车站一对一绑定、成品预览与自动刷新；`tool workbench`（8899）由新工具取代。
- 2026-12-04：交通新增线路图工具（独立程序，不新建 Gradle 模块）：`doctor` / `import-page` / `import-rmp` / `tool`，控制台 `/caihongtransit` 与离线 `java -jar` 共用同一份代码；工具随模组 jar 分发并在首启释放到 `config/caihongcity-map/tools/`；支持导入 RMP 线路图（归一化 + 样式支持清单 + 校验）。设计见 `docs/RMP_IMPORT_DESIGN.md`。
- 2026-12-04：交通默认使用内置页面（无自定义页时不再回落 MTR 原版页），新增 `config.json` 开关与启动时的指引/源文件自动生成 + 控制台提示。
- 2026-12-04：三个子项目补齐模组图标（`assets/*/icon.png`，512×512，参考彩虹市市徽），写入 `fabric.mod.json`；交通新增中英双语发布文案 `caihongcity-map/MODRINTH.md`。

- 2026-12-03：新增交通模块 `caihongcity-map`（接管 MTR 线路图网页）；落地二维线路图基础版页面；新增自定义说明 `caihongcity-map/CUSTOMIZE.md`。
- 2026-12-03：根 README 补上交通模块条目与本节的简介。
