# 彩虹市：地图（caihongcity-map）

<p align="left"><img src="src/main/resources/assets/caihongcity_map/icon.png" alt="icon" width="96"></p>

彩虹市整合包的地图子项目。当前唯一功能：**把 MTR 的网页线路图换成可自定义的外观**。

装好即生效：**没有放任何自定义文件时，首页默认就是模组内置的彩虹市页面**，不再回落到 MTR 原版页面。

不是 fork，是 MTR 的附属模组（addon）；MTR 版本锁 `4.0.5`（Fabric 1.20.1）。

门户 `caihongcity-portal` 是**可选前置**，不是硬依赖：没装门户时本模组仍按自己的 `8888` 页面独立工作；`fabric.mod.json` 只把它写进 `recommends`，不写 `depends`。

## 功能（当前：基础版）

附带的二维线路图（`examples/index.html`）已经覆盖官方页面的基础能力：

- **地图渲染**：SVG 分层（票价区 / 线路 / 换乘 / 站点 / 站名 / 玩家 / 选中），线路平滑绘制，缩放时线宽与字号按 `1/k` 补偿。
- **在线玩家定位**：读 `/mtr/api/map/clients` 每 3 秒刷新，地图上画玩家圆点 + 名字块（在乘时把所占区段加粗半透明描出），
  支持点击看详情（坐标 / 所在车站 / 在乘线路）、定位到玩家、跟随玩家、复制坐标、在线玩家列表、菜单里一键隐藏玩家层；全部开放为接口。
- **按种类控制显示与线型**：数据里实际出现的每种交通工具（地铁 / 高铁 / 飞机 / 公交…）各有一行，
  开关决定显不显示，下拉决定它用哪种线段样式——`实线 / 空心 / 虚线 / 点线 / 双线` 五种；
  官方键 `visibility_<type>` 仍只写四态（扩展样式单独存 `linestyle_<type>`，官方线路图照旧只认四态）。
- **车站跟着线路走**：一个车站连接的线路全部不可见时（种类被隐藏，或该班次在铁路仪表板里被设为「在线路图中隐藏」，用于回库线），
  这个车站也不画——图上不会剩下孤零零的站标。
- **两套图的车站一对一绑定**：标准线路图节点 ⇄ 游戏车站是严格的双射；站点抽屉里可直接绑定/改绑/解绑，
  换绑会自动解除两侧原有的绑定；还能「按站名重建」（同名多站视为歧义跳过，一条都没对上时不动现有绑定）、
  还原成文件里的绑定、导出 `bindings.json`。
- **换乘样式**：`DOTTED / HOLLOW`（`interchange_style`）。
- **深色 / 浅色主题**：`dark_theme`，刷新保持。
- **维度切换**：下拉来自接口的 `dimensions`，切换带 `?dimension=N` 重拉。
- **搜索**：站点（中/英/ID）与线路（中/英/编号/类型）即时匹配，选中即定位。
- **站点面板**：坐标、站点 ID、票价区、经过线路、复制坐标、定位；`到站`（POST `arrivals`，含只显示终到、倒计时、晚点、车辆编号）与 `经过线路`（逐站顺序、行程与停站时间）。
- **线路面板**：编号/类型/环线/车辆段/站数、定位到线路、显示行程与停站时间、逐站表（点站名跳站点面板）。
- **服务模型**：存档里每条班次记录独立成一个服务（方向 / 支线 / 区间车 / 分段运营；折返按区间车处理，线路图上不体现折返走法），
  几何各自出段再按「同站对同色合并、异色并排」显示，站点面板与统计再按线路合并；
  全览时只显示高权重站名、放大逐级放开（详见 `CUSTOMIZE.md` 的「服务」「车站优先级」两节）。
- **不依赖 WebGL**：纯 SVG，浏览器没有 GPU/WebGL 也能正常显示。

尚未实现：方向规划（`directions`）、用 `departures` 校准倒计时、车型图案（只有 `vehicleId`）、站内换乘（`connections`）连线。详见
[`docs/TRANSIT_MAP_FEATURES.md`](../../docs/TRANSIT_MAP_FEATURES.md)。

## 标准线路图（导入 RMP）

支持导入 [RMP](https://railmapgen.org/?app=rmp) 导出的存档，自行渲染成二维线路图，并与游戏车站**按车站**绑定。
与「自动绘制线网图」并列成为第二种视图；两种视图共用同一套站点面板，只有主体外观与窗口里的小字不同。

当前进度（详见 [`docs/RMP_IMPORT_DESIGN.md`](../../docs/RMP_IMPORT_DESIGN.md)）：

| 阶段 | 内容 | 状态 |
| --- | --- | --- |
| T0 | 工具骨架：`doctor` / `import-page` / `import-rmp`、配置项、控制台命令、独立 jar | 完成 |
| T1 | 渲染器接入主页面（视图切换 + 共用站点抽屉 + 缩放） | 完成 |
| T2 | 站标样式矩阵 + 主/副方案与降级链 | 完成 |
| T2b | 全元素渲染：文本 / 线名号牌 / 虚拟节点 / 按 RMP 路径类型画线 | 完成 |
| T3 | 绑定工作台（手动 + 整线批量）、站点面板四组合语义 | 完成 |
| T4 | 工具边界收缩：删文件编辑，改 IP 白名单（`/caihongmap tool allow`，7 天）；OPanel 只保留查看 | 完成 |

已经可用的部分：

- `import-rmp` 能把 RMP 存档归一化成 `map/rmp/network.json`：判车站只认 `attributes[type].names` 是数组，
  线名号牌、文本、图片、填充块等装饰节点自动排除；输出站点数、线数、画布尺寸与「不支持的样式」清单。
- 支持 7 个体系共 19 个样式 id（上海 5 / 北京 2 / 广州 3 / 香港 1 / 重庆 4 / JR 2 / 深圳自建 2），
  其它样式走「同体系近似 → 副方案 → 通用兜底」，不会让整张图失败。
- `doctor` 一条命令检查配置、首页、线路图、样式注册表、绑定与端口。

T1/T2 落地后的实际行为：

- 页面顶栏出现 `游戏线网 / 线路图` 切换（只有导入过 `network.json` 才显示，否则自动隐藏，不会出现空按钮）。
- 线路图由 `map/rmp/render.js` 渲染：可自定义——首启从 jar 释放一份，改它即可换画法，不覆盖已存在的文件。
  它自己处理拖拽、滚轮缩放、**双指捏合**、适应窗口，颜色/字体全部走页面 CSS 变量，深浅色自动跟随。
- 点站复用**同一个**站点抽屉：主标题是线路图站名，小字是游戏站名（两者归一化相同则不显示小字）；
  未绑定的站小字为「本站未开通」，面板只给状态、不给线路与到站；已绑定的站提供「在游戏线网中查看」跳转。
- 顶栏右上角状态、左下角图例显示 `站 / 线 / 已绑定 / 未绑定 / 已降级 / 图例`，样式降级不弹窗、只计数。
- 面板里的「在游戏线网中查看」会切到自动线网图、打开该游戏车站的抽屉，并把镜头对准它。
- 菜单里可选主方案（19 个样式）与「只用副方案渲染」，选择记在浏览器本地。
- **图例元素**：作品里自己画的图例（样例站标＋说明文字）不会当车站使唤 —— 导入时把「只连装饰端点」的节点自动标为图例，
  之后可用 `/caihongtransit legend add|remove|rect|clear` 增删，支持 `rect x1 y1 x2 y2` 按矩形批量框选。
  图例照原样式画在图上（画布会把图例算进去，不会被裁掉），但**不参与绑定、不响应点击、不计入站数**。
- **照 RMP 原样画**：`network.json` 的 `nodes` 保留全部节点（车站 / 虚拟节点 / 文本 / 线名号牌 / 其它装饰），
  `edges` 保留每条边的路径类型与几何参数（`type` + `params`：`diagonal`、`perpendicular` 的
  `startFrom` / `offsetFrom` / `offsetTo` / `roundCornerFactor`，以及 `simple` / `move` / `fluid` / `shinkansen` 的
  `controlPoints`）。渲染器按类型逐条画线，不再把折线拉直，也不再把「端点不是车站」的边丢掉。
  因此虚拟节点（RMP 里的折线拐点）虽然本身不画图形，但它两侧的线会照常画出来。
- 两种视图都支持缩放：滚轮 / 触控板 / 双指捏合（Pointer Events，iOS 13+、iPadOS 均可），
  单指拖拽平移；Safari 的页面级捏合与双击放大被拦在画布内，不会把整个网页放大。
- `import-rmp` 不会因为「不与车站相连」而丢节点：这类节点按图例处理（见下），其余全部原样保留；
  画布边界按全部节点计算，地图铺满窗口而不是缩在角落。

## 用法

启动一次服务端/客户端后，配置与主题目录会自动生成：

```
config/caihongcity-map/
├── config.json          # default_page / tool / rmp 等
├── tools/               # 已废弃：不再释放子程序，工具就是模组 jar 自己
└── map/
    ├── README.md        # 自动生成：自定义指引
    ├── CUSTOMIZE.md     # 自动生成：完整说明副本
    ├── examples/
    │   └── index.html   # 内置页面源文件（也是没自定义页面时的默认首页）
    ├── theme.css        # 可选：注入官方页
    ├── theme.js         # 可选：注入官方页（defer）
    ├── index.html       # 可选：整页替换（优先级最高）
    └── assets/          # 任意静态资源 → /caihong/assets/<路径>
```

首页文档按顺序决定：

| 优先级 | 条件 | 返回 |
| --- | --- | --- |
| 1 | `map/index.html` 存在 | 该文件 |
| 2 | `config.json` 的 `default_page = builtin`（默认） | 内置彩虹市页面 |
| 3 | `default_page = official` | MTR 官方页 + 注入 `theme.css` / `theme.js` |

- 什么都不放：直接访问 `http://localhost:8888/` 就是内置页面（不依赖 WebGL）。
- 想"只换皮"：放 `theme.css` / `theme.js`，并把 `default_page` 改成 `official`。
- 想"整页接管"：把任意 HTML 放到 `map/index.html`，访问即可看到它。
- 启动时控制台会打印地址、当前来源、各文件路径与本次新生成的文件；首次访问时再打印一次实际使用的来源。
- 数据仍可调用同源接口：`/mtr/api/map/stations-and-routes`、`/departures`、
  `/arrivals`、`/directions`、`/clients`。
- 三种自定义方式（换肤 / 整页替换 / 改随包默认）、文件规则、接口与排错见
  [`CUSTOMIZE.md`](CUSTOMIZE.md)。

### 线路图工具

导入页面、导入 RMP 线路图、改绑定这些写盘操作**不在网页里**，走打包在模组中的独立程序：

```
/caihongtransit doctor                          # 自检
/caihongtransit import-page /path/page.html     # 装自定义首页
/caihongtransit import-rmp /path/city.json city # 导入 RMP 线路图
/caihongtransit tool                            # 起绑定工作台（0.0.0.0:8899，IP 白名单）
/caihongtransit tool allow                      # 把执行者当前 IP 加入白名单（7 天）
/caihongtransit stop
```

离线时直接用模组自身的 jar（唯一产物，带 `Main-Class`）：
`java -jar mods/caihongcity-map-0.1.0.jar --game-dir <游戏目录> <命令>`。

## 文档

| 文档 | 内容 |
| --- | --- |
| [`CUSTOMIZE.md`](CUSTOMIZE.md) | 自定义网页的方式：优先级、配置文件、目录规则、可用接口、示例与排错 |
| `src/main/resources/caihongcity_map/examples/README.md` | 启动时复制到 `map/README.md` 的速查指引（配置项、接口、两个坑） |
| [`MODRINTH.md`](MODRINTH.md) | 发布用的中英双语简介：摘要、正文、分类与许可字段 |
| [`../../docs/RMP_IMPORT_DESIGN.md`](../../docs/RMP_IMPORT_DESIGN.md) | RMP 导入设计：数据格式、样式矩阵与降级链、绑定模型、站点面板四组合语义、边界情况与分期 |
| [`../../docs/TRANSIT_MAP_FEATURES.md`](../../docs/TRANSIT_MAP_FEATURES.md) | 官方线路图功能清单、接口契约、已实现/未实现与分期 |
| [`../../docs/TRANSIT_MAP_THEME.md`](../../docs/TRANSIT_MAP_THEME.md) | 接管首页的技术实现、扩展点与端到端验证记录 |
| [`NOTICE`](NOTICE) | MTR 的 MIT 许可与版权声明 |

## 为什么整页替换

MTR 的线路图是 **WebGL 画布**（Three.js + OrthographicCamera），线路是顶点与材质数据，
CSS 改不动线宽、圆角与配色，最多给 canvas 加 `filter` 粗调。要完全掌控外观只能接手首页文档。
详见 [`docs/TRANSIT_MAP_THEME.md`](../../docs/TRANSIT_MAP_THEME.md)。

## 实现要点

- `WebserverMixin` 在 `org.mtr.core.servlet.Webserver#addServlet` 的 HEAD 处识别
  "注册 `/` 的 `Main$MainWebServlet`"，换成 `ThemedMapServlet`，并把 `ThemeAssetServlet`
  挂到 `/caihong/*`。
- `ThemedMapServlet` 复刻官方 `MainWebServlet` 的资源分发逻辑，只在首页文档处分叉；
  其它请求（`main-*.js`、API、字体）照旧走 `WebserverResources`。
- 任何异常都只打日志、不取消原注册，**MTR 起不来地图也不会因为本模组崩服**。

## 控制台汉化（ServerLang）

命令回执改成「key + 中文兜底」：装了 ServerLang 时注册 `en_us` / `zh_cn` 语言表，控制台跟着
`/serverlang set` 的语言输出；没装就和以前一样显示中文。日志行不参与（ServerLang 只处理命令输出链）。
ServerLang 0.2 换了包名（`com.lamian.serverlang.api`，旧版仍是 `io.github.railwayloverlm.*`），本模组的 `L10n` 同时认两个包名，并优先用 `registerAll` 一次注册整张表；服务端装新版 ServerLang 时还要一起装 Architectury API 9.2.14。细节见 [`docs/SERVERLANG_COMPAT.md`](../docs/SERVERLANG_COMPAT.md) 第 7 节。
新增文案的步骤见 [`docs/SERVERLANG_COMPAT.md`](../docs/SERVERLANG_COMPAT.md) 第 4 节。

## 构建

MTR 4.0.5 不在公共 maven（Modrinth maven 在本机代理下不可用），编译期用本地 jar：

```bash
cd libs
curl -L -o mtr-4.0.5.jar \
  "https://cdn.modrinth.com/data/XKPAmI6u/versions/5cxaj3g8/MTR-fabric-4.0.5%2B1.20.1.jar"
cd ..
JAVA_HOME=/path/to/jdk17 ./gradlew :caihongcity-map:build
```

产物：`caihongcity-map/build/libs/caihongcity-map-0.1.0.jar`。
`libs/` 已在 `.gitignore` 中，不随仓库分发。

## 变更记录

> 约定：每次改动都在此追加一条，并把新增能力同步写进上面的「功能」小节。

- 2026-12-27：工具页与示例页不再使用原生 `confirm` 与原生下拉。两页内联 `ui/cc-ui.js`（与 `CaihongCity-Website/ui/cc-ui.js` 同源）：5 处确认框改 `await ccUI.confirm(...)`（函数随之改 `async`），示例页的 `#dim` / `.tsel` / `#rmpStyleSel` 由组件换肤（原生 `select` 仍作数据源，`.value`、`change` 不变），工具页因为已有自带搜索框的下拉而给 `select` 打 `data-cc-skip` 跳过换肤；工具页加 `<html data-cc-theme="light">` 让弹窗走浅色。

- 2026-12-05（第十五轮）：**车站只随可见线路出现 + 两图车站一对一绑定**：
  - 站点渲染改成只画「至少有一条可见线路经过」的车站。线路不可见的两种来源都算：
    种类开关被关掉，或该班次在铁路仪表板里勾掉了「在线路图中显示」（回库线）。全部不可见 → 该站连站标都不画。
    同时撤掉了上一轮那个「保留已隐藏种类的车站」开关（与新规则冲突）。
  - `bindings.json` 的语义收紧为**双射**：线路图节点 → 游戏车站，且游戏车站 → 节点唯一。
    页面加载时若文件里有多对一，按 key 序保留第一个并在 `bindingConflicts()` 里列出。
  - 站点抽屉新增「标准线路图」区块：显示绑定节点名（两边站名对不上会标「名称不一致」），可改绑 / 解绑；
    点进去是带搜索的选择列表，选中即绑定并自动解除两侧旧绑定。
  - 菜单新增「按站名重建线路图绑定」「还原为文件里的绑定」；前者仅在两边站名能对上时生效，同名多站按歧义跳过。
    本地改动存 `localStorage.rmp_station_bindings_v1`（`{stations, removed}`，removed 是墓碑，防止被文件盖回来），
    `CaihongMap.exportBindings()` 可导出可直接覆盖 `map/rmp/bindings.json` 的内容。
  - 工具新增 `bind list | set <rmpKey> <mtrId> [名字] | unset <rmpKey|mtrId> | dedupe [--dry]`；
    `Bindings.put` 现在会先摘掉同一游戏车站的旧绑定，`validate` 把多对一从 warn 升为 error。
    现有的 69 条绑定里有 19 条多对一，已用 `bind dedupe` 清成 50 条。
- 2026-12-05（第十四轮）：**按交通工具种类控制显示与线段样式**：
  - 菜单「线路类型可见性」的四态小按钮换成「开关 + 线型下拉」：每种交通工具单独显示/隐藏，
    并单独指定它在地图上用的线段样式；新增 `DOTTED`（点线）与 `DOUBLE`（双线，底色内芯夹出两条）两种样式。
  - 官方兼容：`visibility_<type>` 仍只写 `SOLID / HOLLOW / DASHED / HIDDEN` 四态（扩展样式落地为 `SOLID`），
    扩展线型另存 `linestyle_<type>`，互不污染；`priority.json` 可用 `typeStyles` 预设每种类型的线型。
  - 新增「保留已隐藏种类的车站」开关：打开后，只被已隐藏种类经过的车站仍以淡显空心圈画出（不可点、无站名），
    关掉则回到旧行为（该站直接不画）。
  - 新接口：`CaihongMap.typeStyles()`、`typeStyle(type)`、`setTypeStyle(type, style)`、`typeVisible(type)`、
    `setTypeVisible(type, on)`、`lineStyles()`、`keepStationsOfHidden(on)`。
- 2026-12-05（第十三轮）：**玩家定位：把在线玩家画到线路图上**：
  - 数据来自 `/mtr/api/map/clients?dimension=N`，默认 3 秒轮询（`document.hidden` 时跳过），
    接口不可用或空数组都按「当前没有在线玩家」处理，不影响其它图层。
  - 新增 SVG 层 `#gPlayers`（在 `#gLabels` 之后，玩家名压在站名之上），玩家画成紫色圆点 + 下方带底色的名字块，
    站名在圆点上方、玩家名在圆点下方，两者不再互相压字；预览态整层淡化（`.22` + 灰度）。
  - 在乘时把 `routeStationId1 → routeStationId2` 所在区段用半透明加粗线描出来，并在抽屉里显示线路与起终点。
  - 交互：点圆点开详情（坐标 / 所在车站 / 在乘线路 / 数据更新时间 / 定位 / 跟随 / 复制坐标 / 打开站点面板）；
    「跟随」把玩家固定在视野中心，拖动 / 滚轮 / 缩放按钮 / `Esc` 自动解除；
    菜单新增「显示玩家」开关与「玩家列表（N）」，搜索框可搜玩家名。
  - `layout` 新增 `playerR / playerHalo / playerFont / playerPoll` 四个键（`priority.json` 与 `CaihongMap.layout.set` 都能改）。
  - 新接口：`CaihongMap.players()`、`playersInfo()`、`refreshPlayers()`、`focusPlayer(id, zoom)`、`followPlayer(id)`、
    `following()`、`openPlayer(id)`、`openPlayerList()`、`showPlayers(on)`、`setPlayerPoll(ms)`。
- 2026-12-05（第十二轮）：**绕站避让改成世界坐标固定量 + 不再只对单向股生效**：
  - 折点会随缩放移动：原来「站半径 / 推距」按屏幕像素换算再乘回世界坐标，推距相当于 `(半径 + 2.6×线宽) × (1/缩放)`，
    缩小时折点被推出去几百个世界单位（实测同一折点 y 从 1712 变到 796）。现在判定阈值与推距全部用世界坐标的固定量，
    同一个折点在 0.15×–4× 五档缩放下 `d` 字符串逐字相同。
  - 避让不再要求「这段只有单向走法」：**同一股线只要不停靠某个本线车站就让开**。
    双向都跳站的快车/大站车，它直接跨过的区间现在也会绕开被跳过的站（旧版这种情况是直线穿站）。
  - `detourClear` 语义明确为世界单位（仍是「倍数线宽」，但不再参与缩放换算），`priority.json` 里的旧值不用改。
  - 真实存档回归：50 站 16 线仍是 48 条路径 / 3 个箭头 / 14 条站名，唯一变化的 `d` 是 30路 下行绕开银山公园那一段
    （`L-993.58,1622.51` → `L-992.25,1724.06`，从「飞出画面」回到站旁），其余逐字不变。
- 2026-12-05（第十一轮）：**支线 / 区间车 / 分段运营：几何分开画，展示再合并**：
  - 引入「服务（service）」：存档里每条班次记录独立成一个服务，自动判定 `main`（方向）/ `branch`（支线）/
    `short`（区间车）/ `segment`（分段运营）。折返（首尾同站）不单独成类，按区间车处理。
  - 绘制仍是「每条服务各自出段 → 同站对同色合并 → 异色并排」，屏幕上与旧版**逐像素一致**
    （50 站 16 线：48 条路径、3 个箭头的 `d` 完全没变）；折返段不单独成道，同站对同色照旧合成一条。
  - 站点并集取代「最长一条记录」：支线独有站现在有真实权重（不再因缺权重被打成 5 档永远显示），
    预览站名、单向绕行判定也覆盖支线；首末站加成按**每条服务自己的两端**算。
  - 站点抽屉按线路合并成一条，站序取「经过本站的服务里最长的那条」，标题带 `上行 / 下行 · 1 条支线` 摘要；
    线路面板的方向下拉在多服务时改叫「服务」，逐项显示 `支线 · A → B` / `区间车 · A → C`，
    完全重复的记录合并为「（N 班次）」。
  - 预览改为按服务逐条取段（复用主图真实图元并按主图顺序叠回），仍到达 `#gPreview`，效果与主图一致。
  - 新接口：`CaihongMap.services(key)`、`CaihongMap.segments(key)`（按服务的世界坐标折线）；
    `directions(key)` 保留旧字段并新增 `kind` / `label`；`lines()` 增加 `colors` / `services`。
- 2026-12-05（第十轮）：**单向区间箭头按间隔重复 + 相关能力全部开放为接口**：
  - 箭头不再每个区间只画一个：沿折线按 `arrowStart` 起点、`arrowGap` 间隔依次布置，`arrowMax` 封顶，位置仍按折线弧长与真实行进方向算。
  - `layout` 新增 `arrowStart / arrowGap / arrowMax / detourClear` 四个键（`priority.json` 与 `CaihongMap.layout.set` 都能改）；
    绕站折线的外推距离改由 `detourClear`（默认 2.6 倍线宽）控制。
  - 新增接口：`CaihongMap.directions(key)`（方向列表：`{id, dir, from, to, stations}`）、
    `CaihongMap.setDirection(routeId)`（切站表方向，地图仍整线高亮）、`openRoute(id, dirId)` 支持指定方向；
    方向名改为读线路名的备注段（`上行` / `下行`）。
  - 修掉一处语法性隐患：箭头块的折点函数与配置读取重写，`layout` 缺键时自动落回默认值（老 `priority.json` 不会画不出箭头）。
- 2026-12-05（第九轮）：**反向线段吸附站心 + 箭头指向/位置修正 + 线路预览改成整线高亮**：
  - 反向线段接不到站标：MTR 里同一条线两个方向存的是**各自站台的坐标**（30路 下行把银山公园西记在 `-1135,1731`，上行记在 `-1133,1743`），
    现在所有线路几何统一吸附到 `stations` 列表里的**站心**（新增 `stPos()`），画出来的每一段都落在站标上。
  - 方向箭头：位置改为按**实际折线**累计长度取 32%（原来按直线取，绕行后箭头就飘到线外）；方向改用**真实行进方向**（原来误用几何规范化后的 `a→b`，上下行会反）；
    形状从细三角改成**挖空 V 形 chevron**（宽 = 线宽，长 1.7 倍线宽，笔画 0.5 倍线宽），小尺寸下也看得出朝向。
  - 折线绕行间距从 1.8 倍线宽加到 **2.6 倍线宽**，站标与线段之间留得开。
  - 线路预览重写：不再自己重画一条简版折线，而是**克隆 `#gLines` / `#gStations` 里属于这条线的真实图元**（线段按 `data-gk` 标记），
    所以折线绕行、方向箭头、空心内芯、站标尺寸与主图完全一致；站名做 7 个候选位避让。
  - 「查看线路」= 整线高亮：打开任何线路面板都会自动进预览（地图始终显示整条线、所有方向）；
    面板新增**方向下拉**（`上行 / 下行` + 起讫站），只有切换方向时右侧站表才按该方向变化。
- 2026-12-05（第八轮）：**单向区间折线绕行 + 线路预览模式**：
  - 折线绕行：单向段如果直线会压到「本线但本方向不停靠」的车站，不再单点拱起，而是**逐一在每个被压到的站旁加转折点**——
    从行进方向一端开始扫，遇到第一个障碍就在该站沿当前方向的法向、从站心外推 `半径 + 1.8×线宽` 处插点，再以该点为新起点继续往后找，直到终点；
    判定统一换算成屏幕像素（`dist ÷ sc` 对比 `stationR + 1.1×lineWidth`），低缩放才会绕、放大后自然恢复直线；不属于本线的站不参与判定。
  - 线路预览：站点抽屉里点线路标签、或线路面板点「预览此线」进入；整条线（所有方向）用 `#gPreview` 顶层图层重绘（线 + 站标 + 站名，不受优先级收敛影响），
    其余图层灰显（`#map.preview`），左上提示条显示线路名，右侧抽屉切到该线站表；`Esc` / 点 ✕ / 关抽屉 / 点任意站退出。
  - 新增接口 `CaihongMap.preview(groupKey)` / `exitPreview()` / `isPreview()`。
- 2026-12-05（第七轮）：**单向区间箭头**：合并只发生在「同色 + 起止站相同 + 双向都有」的区间；
  方向停靠不一致时（30路 下行跳过银山公园）单向段单独绘制，并且如果直线会压到它不停靠的车站就微微拱开绕过；
  单向区间/单向线路在该段上画**挖空式方向箭头**（画布底色三角，横向宽度 ≤ 线宽，出站 32% 处），
  大小由 `layout.arrowScale` 控制（默认 1，0 关闭）。
- 2026-12-05（第六轮）：**上下行线路合并**：同一线路在存档里是 `shang` / `xia` 两条记录（`30路||上` 这种英文名为空时备注落第三段），
  按「中文名 | English Name」相同即同一条线的 MTR 口径合并。修正了换乘数、站径、优先级权重被双向翻倍的问题
  （本存档 24 条记录 = 16 条线，`蛋市北站` 的 6 条其实是 6 条不同线）；状态栏改为「16 线（24 班次）」；
  站点抽屉按线去重、线路面板合并显示「双向 2 班次」；新增 `CaihongMap.lines()` / `lineOf()`。
- 2026-12-05（第五轮）：**车站优先级 v2 + 全量自定义接口**：
  - 权重改为**按线路类型累加**（铁路 1.00 > 地铁/普铁 0.86 > 轻铁 0.70 > 机场 0.45 > 巴士 0.40 > 船 0.30 > 缆车 0.22），
    线路越多分越高，再给「首末站」加成（最大线路权重 × 0.12），上限 2.0；档位由绝对分改为**按权重排名**切 6 档（0~5）。
  - **首末站保底**：`terminalFloor`（默认 5）+ `terminalFloorWeight`（默认 0.70）——强模式线路（铁路/地铁/轻铁）的端点站档位不低于保底值，
    否则纯排名切档时首末站会和两线换乘站同分、在全览被整片挡掉（实测 17 个端点全卡在 4 档）。
  - 缩放分带 `bands` 改为 `[[1.05,5],[1.30,4],[1.60,3],[2.10,2],[2.90,1]]`：全览只留 5 档（枢纽 / 干线端点），
    放大逐档放开，超过最后一档全给且不放弃站名。
  - **同簇归并**：`(r1+r2)×clusterGap + 1.5sc` 内算一簇，簇内最高档出战、其余让位；点让位站弹「此处 N 站」列表，防手抖点歪；
    整簇不够档时点击无反应（不会误开线路面板）。
  - **站名硬性不叠字**：16 个候选位按代价排序，选第一个与已放站名重叠 ≤ `labelOverlap`（0.06）的位置，全都不行就不画这个站名。
  - 新增 `map/priority.json`（首启释放，删掉回落到内置默认）承载 weights / bands / labelOverlap / clusterGap / hitPadding / stationLevels / layout。
  - `window.CaihongMap` 扩到可完整复刻上述行为：`config()/setConfig()`、`setBands()`、`weights()/setWeights()`、`setStationLevel()`、
    `clusters()`、`suppressedStations()`、`layout.get/set/reset`、`setLabelOverlap()`、`setClusterGap()`、`setHitPadding()`、
    `hitTest()`、`zoomTo(zr,x,z)`、`on('render'|'priority')`。
- 2026-12-05（第四轮）：**站名排布重做**：不再「排不下就往下/往上堆行」（那是站名飘离车站的根源），改为在站标四周 8 个就近方位里按代价选位（压站名 > 压线路 > 距离），间距收到 `站半径 + 5.4`，离得远时自动补一条细引线；站名字号、中英双行、halo 不变。
- 2026-12-05（第三轮）：**线型宽度统一**（空心线不再画 1.7 倍宽，外框与实线同宽，只保留底色内芯；并排间距随之回到统一值）；**车站尺寸按线路条数分档**（1 条 4.9 / 2 条 6.45 / 3 条 8.0 / 4 条以上 9.55，换乘环同步外扩）；**只产出一个 jar**：删除 `toolJar` 任务与 `config/.../tools/` 释放逻辑，模组 jar 自带 `Main-Class`，`java -jar mods/caihongcity-map-<ver>.jar` 即离线工具。
- 2026-12-05（第二轮）：折线与图例细节 + 自动线网合流：
  - **135° 折线**：`diagonal` 照 RMP 算法重写 —— 先沿主轴直行、再 45° 斜切（不是两点直连），`startFrom='to'` 时翻转端点并对调偏移；`perpendicular` 同样按法向偏移两段式；拐角用 `roundPathCorners` 等价的三次贝塞尔圆角（半径取边参数 `roundCornerFactor`）。
  - **图例站名**：不再硬编码在右侧，改按站点样式的 `nameOffsetX/nameOffsetY`（`top ≈ -9.6`、`bottom ≈ +13.4`、`left/right ±8.7`）与 RMP 原生字号摆放，支持 `preciseNameOffsets`。
  - **自动线网图**：起止车站相同且颜色相同的区段合并为一条（双向线路不再画两条）；颜色不同的共线/并行区段沿法向等距并排（`w × 1.06`，相切观感；区间含空心线时放大到 `w × 1.9`，避免盖住邻居），端点按几何顺序规范化避免拐角翻面；点击取该区段第一个线路。
  - **缩放**：标准线路图改用直接设置 `viewBox`（`<g transform>` 在该环境下不可靠且不可测量），`focusKey` / `zoomBy` / 捏合 / 滚轮统一走内容坐标锚点。
- 2026-12-05：标准线路图改为**全元素渲染**：`network.json` 新增 `nodes`（车站 / 虚拟节点 / 文本 / 线名号牌 / 装饰）与边的 `type`/`params`/`visible`/`zIndex`；渲染器按 RMP 路径类型（`diagonal` / `perpendicular` / `simple` / `move` / `fluid` / `shinkansen`）逐条画线，文本、号牌、图例一并绘制。修复「星辰—南星」区间消失（两端不直连，经虚拟节点折线，旧渲染器丢弃端点非车站的边）。两种线路图均支持双指捏合缩放与 iOS/iPadOS 手势，Safari 页面级缩放被拦截。
- 2026-12-04：新增图例元素：导入时自动标记只连装饰端点的节点，工具支持 `legend add/remove/rect/clear`（矩形批量框选），图例照原样式绘制但不绑定、不可点、不计站数、参与画布计算；`render.js` 改为哈希托管，未改动过则随模组升级（旧版备份），改过则保留并提示。
- 2026-12-04：标准线路图渲染器接入主页面：`map/rmp/render.js`（首启从 jar 释放）、顶栏视图切换、共用站点抽屉（主标题=线路图站名 / 小字=游戏站名或「本站未开通」）、图例计数、主/副样式选择写在菜单里；`ThemeAssetServlet` 放行 `rmp/` 与 `theme/`；`import-rmp` 剔除 RMP 图例样例节点并按真实车站收紧画布。
- 2026-12-04：新增线路图工具（独立程序，不新建 Gradle 模块）：`doctor` / `import-page` / `import-rmp` / `tool`；服务器控制台 `/caihongtransit` 直接调用同一份代码；工具优先打包进模组 jar 并在首启释放到 `config/caihongcity-map/tools/`；`config.json` 新增 `tool.port`、`tool.allow_lan`、`rmp.default_style`、`rmp.default_fallback`、`rmp.silent_downgrade`（老配置自动补齐）；新增 [`../docs/RMP_IMPORT_DESIGN.md`](../../docs/RMP_IMPORT_DESIGN.md)。
- 2026-12-04：首页新增内置页面兜底（`default_page = builtin`，默认），无自定义页面时不再回落到 MTR 原版页；新增 `config/caihongcity-map/config.json`（`default_page` / `generate_files` / `print_startup_info`）；启动时自动生成 `map/README.md`、`map/CUSTOMIZE.md`、`map/examples/index.html` 并在控制台打印地址、当前来源与文件路径。
- 2026-12-04：新增中英双语发布文案 [`MODRINTH.md`](MODRINTH.md)；模组图标 `assets/caihongcity_map/icon.png`（512×512，参考彩虹市市徽设计，`fabric.mod.json` 增加 `icon` 字段）。
- 2026-12-03：根 README 增加交通模块条目、交通简介小节与根级变更记录，`./gradlew :caihongcity-map:build` 加入构建命令。
- 2026-12-03：新增二维线路图基础版（四档线型筛选、换乘样式、深浅色、维度切换、搜索、站点面板含到站/经过线路、线路面板）；新增 [`CUSTOMIZE.md`](CUSTOMIZE.md)；修正文档中"11 种线路类型"的说法（4.0.5 实际只有 8 种，bus 为 4.1 预留）。
- 2026-12-03：整页接管线路图首页（`ThemedMapServlet`）、主题资源挂载 `/caihong/*`、`config/caihongcity-map/map/` 目录与示例页。
- 2026-12-03：新增 `caihongcity-map` 子项目骨架与 MTR 4.0.5 编译依赖。

## 许可

本子项目代码 MIT。运行时依赖 MTR（MIT, Copyright (c) 2022 Jonathan Ho），
其版权与许可全文见 [`NOTICE`](NOTICE)。本项目与 MTR 官方无隶属关系，不使用其名称与标识。
