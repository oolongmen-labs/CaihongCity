# 自定义线路图页面：还原官方功能的研判

> 证据来源：MTR 4.0.5（Fabric 1.20.1）发行 jar 内 `WebserverResources` 的前端 bundle
> （`main-AWRFYROK.js` / `chunk-*.js`）与 `org.mtr.core.servlet.SystemMapServlet`；
> 接口形状用本机真实服务端实测确认。

## 一、官方页面到底有哪些功能

### 1. 地图与渲染

| 功能 | 证据 |
| --- | --- |
| 俯视 / 当前高度两种视角 | 纹理 `icon_map_top_view`、`icon_map_current_y`；地图按 Y 分层渲染 |
| 缩放、平移、Focus on Map | `Focus on Map` 文案；OrbitControls 的 `minZoom/maxZoom` |
| 按种类显示 / 线型 | 每类独立开关 + 线型下拉（`SOLID / HOLLOW / DASHED / DOTTED / DOUBLE`）；官方键 `visibility_<type>` 仍写四态，扩展样式存 `linestyle_<type>` |
| 实际会出现的类型只有 8 种 | 4.0.5 的 `TransportMode` 只有 `TRAIN / BOAT / CABLE_CAR / AIRPLANE`，`RouteType` 只有 `NORMAL / LIGHT_RAIL / HIGH_SPEED`，且只有 TRAIN、BOAT 允许类型变体（`hasRouteTypeVariation=true`），所以产出 `train_normal/light_rail/high_speed`、`boat_normal/light_rail/high_speed`、`cable_car_normal`、`airplane_normal` |
| `si` 表里的 3 个 bus 项是 4.1 预留 | `bus_normal / bus_light_rail / bus_high_speed` 在 bundle 中存在，但 core 没有 BUS 枚举、官服真实数据 `bus_*` 计数为 0 → 死代码，页面应按数据实际出现的类型动态出图例 |
| 默认可见性规则 | 未存过偏好时先把所有出现类型置 `HIDDEN`，再把前两类分别设为 `SOLID`、`HOLLOW`（官方源码逐字如此） |
| 维度切换 | `Dimension` 下拉，选项来自响应的 `dimensions`，所有请求追加 `?dimension=N` |
| 换乘连线样式 | `interchange_style` 取值 `DOTTED / HOLLOW` |
| 深色 / 浅色主题 | `dark_theme` localStorage 键 |
| 票价区 | `Fare Zones` 文案；站点字段 `zone1/zone2/zone3` |
| 站名中英分列 | 站名以 `中文|English` 存一个字符串，前端 `split("|")` |

### 2. 站点面板（Station Details）

| 功能 | 证据 |
| --- | --- |
| 站名、Copy Location、票价区 | `Station Details` / `Copy Location` / `Fare Zones` |
| Arrivals 标签：到站时间、晚点偏差、实时/计划、站台名、终点站、车次序号 | `new wm(...)` 构造里的 `arrival/departure/deviation/realtime/platformName/destination/departureIndex` |
| 车辆信息（车厢编号） | `cars=n.cars.map(r=>r.vehicleId)` |
| Show Terminating 过滤 | `Show Terminating`、`hasTerminating` |
| Arrival Details / Show Details | 同名字符串 |
| Routes 标签：本站经过的线路、该线逐站顺序、每段运行时长与停站时间 | `routeStationDetails.push({durationSeconds, dwellTimeSeconds ...})` |

### 3. 导航（Find Directions）

| 功能 | 证据 |
| --- | --- |
| 起终点站选择、Swap Stations、Refresh Directions | 同名字符串 |
| 最大步行距离（默认 250 m） | `Maximum Walking Distance (m)`、`defaultMaxWalkingDistance=250` |
| 换乘样式 | `Interchange Style` |
| 起终点可以是玩家 / 坐标 | 请求体含 `startClientId/endClientId/startPositionX/Y/Z` |
| 无结果提示 | `No directions found.` |

### 4. 玩家

| 功能 | 证据 |
| --- | --- |
| 在线玩家列表（Players (n)） | `Players (`、`There are no players online.` |
| 玩家位置、所在站、乘坐的线路与所在区间 | `clients` 字段 `x/z/routeId/stationId/routeStationId1/routeStationId2` |

### 5. 搜索

`Search for anything...`：一个下拉同时搜 **站点 / 线路 / 玩家**（组件同时绑定 `stationClicked / routeClicked / clientClicked`），选中后聚焦并打开对应面板。

## 二、功能对应的数据接口（已实测）

| 接口 | 方法 | 请求 | 关键返回 |
| --- | --- | --- | --- |
| `/mtr/api/map/stations-and-routes` | GET | `?dimension=N`（N 为维度下标，0=主世界） | `stations[{id,name,color,zone1..3,connections}]`、`routes[{id,name,color,number,type,circularState,hidden,stations[{id,x,y,z,name,dwellTime}],durations,depots}]` |
| `/mtr/api/map/clients` | GET | 无 | `clients[{id,name,x,z,routeId,stationId,routeStationId1,routeStationId2}]` |
| `/mtr/api/map/arrivals` | **POST** | `{stationIdsHex:[id], maxCountPerPlatform:5}`（官方常量 `BI=5`） | `arrivals[{destination,deviation,realtime,departureIndex,isTerminating,routeName,routeNumber,routeColor,circularState,platformName,cars[{vehicleId}],arrival,departure}]` |
| `/mtr/api/map/directions` | **POST** | `{startStationId,endStationId,startPositionX/Y/Z,endPositionX/Y/Z,startClientId,endClientId,maxWalkingDistance}` | `connections[{routeId,startStationId,endStationId,startPlatformName,endPlatformName,startTime,endTime,walkingDistance}]` |
| `/mtr/api/map/departures` | GET | 无 | `departures[{id,departures[{deviation,departures[]}]}]` + `cachedResponseTime/currentTime` 用于时间校准 |

实测（本机 1.20.1 + MTR 4.0.5 + 蛋市地铁存档）：
- `stations-and-routes` → 50 站 / 24 条线路；
- `directions` 正常返回 `connections` 与 `walkingDistance`；
- 无列车运行时 `arrivals`、`departures` 返回空数组（字段形状已由 bundle 代码确认）。

## 三、还原思路

原则：**不重写数据，只重建 UI**。全部请求同源、同参数，官方前端可以当作参考实现逐条对照。

### 分四层

1. **数据层**（`transit-data.js` 内联）：统一 fetch 封装 + 轮询表
   - `stations-and-routes`：首屏一次，30 s 刷新；
   - `clients`：3 s（对齐官方 `3e3`）；
   - `arrivals`：仅在选中站点时轮询，5 s；
   - `departures`：全局一次 + 6 s，用 `cachedResponseTime/currentTime` 差值校准倒计时，避免时钟漂移。
2. **渲染层**：现有 SVG 渲染升级成"样式引擎"
   - `SOLID / HOLLOW / DASHED / HIDDEN` 四态按线路类型生效：HOLLOW 用两条平行 path 夹一个背景色描边，DASHED 用 `stroke-dasharray`；
   - 换乘段 `DOTTED` 用短虚线段，`HOLLOW` 用空心双线；
   - 深/浅两套 CSS 变量，`<html data-theme>` 切换。
3. **交互层**：三栏（线路图例 / 地图 / 站点详情）+ 导航抽屉 + 玩家浮层 + 顶部搜索框。
4. **偏好层**：localStorage 键名与官方保持一致（`dark_theme`、`interchange_style`、`visibility_<type>`），两套页面互相切换时偏好延续。

### 关键技术点

- **空心线**：一条线路拆成"外描边 + 背景色内芯"两条 path，用 `stroke-linejoin` 保持折角圆滑；缩放时线宽按 `1/k` 补偿（已在现有页面验证）。
- **换乘站**：双色圆环（外环取换乘线路色、内环取本站色），换乘连接用短虚线。
- **导航结果**：把 `connections` 按 `routeId` 聚合成分段，在地图上高亮对应线路几何，并在侧栏给"步行 → 上车 → 换乘 → 到达"的分步列表与总耗时。
- **玩家层**：`clients` 的坐标直接画点；`routeId + routeStationId1/2` 存在时，把点插值到该段线段上并标注"在车上"。
- **图标**：官方用 Material Symbols 的 11 个图标（`directions_railway / tram / train / sailing / directions_boat / snowmobile / airline_seat_recline_extra / directions_bus / local_taxi / airport_shuttle / flight`）。离线环境不引外网字体，改用内联 SVG path 复刻同一套语义。
- **搜索**：本地索引站名（中/英/线路号）+ 线路名，`includes` 匹配；选中后触发 `focusOn(x,z)`。

### 两个真实的缺口（必须先说清）

1. **"对应车型"只能做到有限还原**。4.0.5 的 `stations-and-routes` 没有 vehicles 字段，`arrivals` 只给 `cars[].vehicleId`（车厢编号）。官方 4.0.5 页面本身也只能显示车号 + 线路类型图标，车型图标/车辆名要读资源包，而网页端拿不到。我们能给的是：车号 chips + 线路类型图标 + 终点站 + 站台，**已经不低于官方**。
2. **"当前高度视角"在二维页面上没有等价实现**。官方是 WebGL 按 Y 分层；二维页面可选做法是"按 Y 高度分色/分级透明度"或干脆不做。建议先不做，等确有需要再加"高度分层"开关。

## 四、分期与验收

| 期 | 内容 | 预估 | 服务端等效测试 |
| --- | --- | --- | --- |
| P0 ✅ | 线路类型 4 态筛选、深/浅主题、搜索 + 聚焦 | 已完成 | `curl -s localhost:8888/mtr/api/map/stations-and-routes \| head -c 120`；页面识图核对配色/筛选 |
| P1 ✅ | 站点详情（Arrivals + Show Terminating + Routes）与玩家层（`clients` 轮询、在乘区段高亮、Player 面板 / 列表 / 跟随）均已完成 | — | `curl -s -X POST -H 'Content-Type: application/json' -d '{"stationIdsHex":["<id>"],"maxCountPerPlatform":20}' localhost:8888/mtr/api/map/arrivals`；`curl -s localhost:8888/mtr/api/map/clients` |
| P2 | 导航（起终点含玩家/坐标、步行距离、换乘样式）+ 地图高亮 + 分步列表 | 2~3 天 | `curl -s -X POST -H 'Content-Type: application/json' -d '{"startStationId":"<a>","endStationId":"<b>","maxWalkingDistance":250}' localhost:8888/mtr/api/map/directions` |
| P3 | 中/英切换、票价区着色、线路详情（含 depot 列表） | 可选 | 同上 + 页面识图 |

验收方式沿用上一轮：真实存档起服 → 浏览器打开 `http://localhost:8888/` → 识图核对每个面板。
注意：**Arrivals / Departures 面板要有列车在跑才有数据**，验收前需让存档里的列车出库（或在测试档里放一列车），否则只能验"空态"。

## 五、风险

1. **字段随 MTR 版本变化**：接口未文档化，升级要重新比对 bundle；缓解办法是把字段读取写成容错（缺字段降级显示）。
2. **轮询压力**：`clients` 3 s、`arrivals` 5 s，50 人内服务器可接受；后续可按在线人数动态降频。
3. **大存档性能**：SVG 在 500 站以内流畅，超过 2000 站需换 canvas 分层渲染。
4. **POST 接口无鉴权**：只能同源部署（我们本来就是接管 `/`），不要把这个页面单独拷到别的域名下用。

## 六、基础版页面（2026-12-03 已落地并真机验收）

页面：`caihongcity-transit/src/main/resources/caihongcity_transit/examples/index.html`（单文件、内联 CSS/JS、无外部依赖）。
装到 `config/caihongcity-transit/map/index.html` 后整页接管 `/`。

### 已实现

| 能力 | 说明 | 服务端等效测试 |
| --- | --- | --- |
| 数据装载 | 读 `{code,currentTime,text,version,data}` 信封，校验 `code`；坐标只取 `routes[].stations[].x/z` | `curl -s 'localhost:8888/mtr/api/map/stations-and-routes?dimension=0' \| head -c 160` |
| 维度切换 | 下拉来自 `data.dimensions`，切换即带 `?dimension=N` 重拉；空维度显示空态文案 | `curl -s 'localhost:8888/mtr/api/map/stations-and-routes?dimension=1'` |
| 线条渲染 | SVG 分层 `fare → lines(type) → interchange → station → label → selection`；Catmull-Rom 平滑；线宽/字号按 `1/k` 补偿 | 页面识图 |
| 种类开关 + 线型 | 每类一行：开关（显示/隐藏）+ 5 种线型下拉；`visibility_<type>` 仍与官方一致，扩展样式另存 `linestyle_<type>` | 关掉某一类看线是否消失、只属于它的车站是否也不再画，刷新后保持 |
| 换乘样式 | `interchange_style`；换乘站=该站被 ≥2 条**可见**线路经过；`DOTTED` 虚线环 / `HOLLOW` 空心环 | 切到空心看环 |
| 深浅色 | `dark_theme`，`<html data-theme>` + CSS 变量，SVG 用 `var(--text/--stage/--halo)` | 切换后刷新仍保持 |
| 票价区 | `zone1/2/3` 半透明圆盘叠加；本存档全 0 时提示"未设置票价区" | 需有 zone 数据的存档才能看到 |
| 缩放/平移 | 滚轮、拖拽、双指、双击、`+/-/⤢(fit)`；`Focus on Map` 在站点面板里=定位到站点 | 页面操作 |
| 搜索 | 站点（中/英/ID）+ 线路（中/英/编号/类型）即时下拉，回车取第一个 | 输入"曹访"/"3号线" |
| 站点面板 | 名称/配色/中英名、坐标、站点 ID、票价区、经过线路 tags、复制坐标、定位；`到站`/`经过线路` 两个页签 | `curl -s -X POST -H 'Content-Type: application/json' -d '{"stationIdsHex":["EF07ED39C4F488C7"],"maxCountPerPlatform":5}' localhost:8888/mtr/api/map/arrivals` |
| 到站页签 | 官方同款 body；`只显示终到列车`过滤 `isTerminating`；显示终点/站台/到站倒计时/晚点/车辆编号 | 同上（无车时显示空态） |
| 经过线路页签 | 每条线路逐站序列 + 当前站高亮 + 行程/停站时间（`durations` 为空时给出说明） | `stations-and-routes` 里的 `durations/dwellTime` |
| 线路面板 | 编号/类型/环线/车辆段/站数、`定位到线路`、`显示行程时间`、`显示停站时间`、逐站表（点站名跳站点面板） | 搜索"3号线"→点结果 |
| 命中优化 | 站点可见圆 4.9px，另加 12px 透明热区；命中用 `elementFromPoint`（避开 pointer capture 导致 `e.target` 变 svg 的坑） | 任意缩放级别点站 |
| 车站绑定 | 标准线路图节点 ⇄ 游戏车站双射；站点抽屉可改绑/解绑，按站名重建，导出 bindings.json；工具侧 `bind set/unset/dedupe` | `caihong-transit bind list`；页面里选中一站看「绑定车站」是否唯一 |
| 玩家层 | 3 s 轮询 `clients`，紫色圆点 + 名字块（圆点下方），在乘时按 `routeStationId1/2` 描半透明加粗区段；点圆点开详情，可定位 / 跟随 / 复制坐标；菜单有「显示玩家」与「玩家列表（N）」，搜索可搜玩家名 | `curl -s "localhost:8888/mtr/api/map/clients?dimension=0"`，进服一个号看页面上是否出现圆点并随走动更新 |

### 尚未实现（下一批）

- 方向规划（`directions` 表单 + 分段结果 + 地图高亮）——P3。
- 到站/发车倒计时用 `departures` 校准（现在用 arrivals 的 `currentTime` 校正一次）。
- 车型图案：接口只有 `vehicleId`，只能显示车号（见第五节缺口 1）。

### 本轮新增的两条环境事实

1. **官服与本机跑的是同一个前端 bundle**（`main-AWRFYROK.js` 等同名同 hash），官服 API 带 `?dimension=0`；所以"官服有哪些功能"可以直接以 jar 内源码为准。
2. **本机浏览器（云主机 Chrome）没有 WebGL**：`canvas.getContext('webgl') === null`，官方 three.js 页面与本地原生页面都永远停在加载圈（数据其实已 200 返回）。这也是自定义二维页面在此环境的额外价值：不依赖 WebGL 也能跑。要看官方页面本身，需要在有 GPU/软件渲染（`--enable-unsafe-swiftshader`）的机器上打开。
