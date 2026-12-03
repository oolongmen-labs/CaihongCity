# 彩虹市交通 · MTR 线路图自定义网页样式 · 可行性研判

结论：**可行，且不需要 fork MTR，做成附属模组就能实现。** 但有一个必须先讲清楚的落差——MTR 的在线线路图**看起来是二维示意图**（俯视视角、圆点站标、圆角色带，就是官方页面的样子），**但它是由 Three.js/WebGL 画在 `<canvas>` 上的，不是 SVG 也不是 DOM**。所以"改样式"分两种完全不同的做法，成本差一个量级：

| 做法 | 效果 | 成本 | 是否需要改 MTR |
| --- | --- | --- | --- |
| **注入式**（CSS/JS 追加到官方页面） | 改字体、面板、抽屉、按钮、背景、图例等 DOM 层；对整张地图只能靠 `filter`/`opacity` 粗调（如整体 `hue-rotate`） | 低 | 否（代理官方页面即可） |
| **整页替换**（自己画二维线路图） | 真正的"地铁线路图"控制权：线宽、圆角、站点圆标、平行线间距、配色、图例、字体全自己定 | 中 | 否（读同一份 JSON API） |

> 上一版研判把官方地图说成"三维地图"，是错的：它视觉上就是二维的（见用户提供的截图）。但它的绘制途径确实是 WebGL，这条结论没变，而且正是它决定了"CSS 改不了线路颜色和线宽"。

我们的功能设计成**两者都支持**：文件夹里放 `theme.css` 就注入，放 `index.html` 就整页接管。

## 一、MTR 的网页地图是怎么出来的（已核实）

拉的是 `FABRIC-4.0.5+1.20.1` 的发行 jar（84 MB），直接反查其字节码与内嵌资源：

- **服务端**（`org.mtr.core.Main` 构造器）起一个 Jetty，注册三个 servlet：

  | 路径 | Servlet | 作用 |
  | --- | --- | --- |
  | `/` | `WebServlet(WebserverResources::get, "/")` | 整个前端 SPA |
  | `/mtr/api/map/*` | `SystemMapServlet` | 地图 JSON API |
  | `/oba/api/where/*` | `OBAServlet` | OneBusAway 兼容接口 |

- **前端是编译进 jar 的 Angular 应用**，资源全在 `org.mtr.core.generated.WebserverResources` 里（2 MB 的 class，字符串常量内嵌）：

  | 资源 | 大小 |
  | --- | --- |
  | `index.html` | 442,389 B（CSS 已内联进 `<style>`） |
  | `main-AWRFYROK.js` | 1,330,929 B |
  | `chunk-N2PRLCFZ.js` | 152,929 B |
  | `styles-LROOFJM5.css` | 1,371 B |

  注意文件名带 hash，**每次 MTR 构建都会变**——所以任何方案都不能硬编码这些名字。

- `WebserverResources.get(String)` 是 **public static**，我已在 JDK 17 下直接调用取出 `index.html` 验证通过。这意味着我们可以在运行时读出官方页面，再决定注入或替换。

- **地图是 WebGL 二维渲染**：Three.js 全部打包在 `main-AWRFYROK.js` 里（`WebGLRenderer` 32 处、`OrthographicCamera`/`PerspectiveCamera`、`LineSegments` 9 处、`MeshBasicMaterial` 5 处），线路是用 `LineSegments` 画的几何体、站点是网格体。**没有任何 d3**（我第一遍 `grep d3` 命中的 392 处其实是 `index.html` 里 Unicode 区段注释 `U+...d3...` 的假信号）。
  - 推论 1：**CSS 改不到线**——线宽、圆角、配色都是顶点/材质数据，选色来自线路数据里的颜色字段。
  - 推论 2：**没有可注入的 JS 钩子**——bundle 被压缩、没有暴露场景对象或主题 API（全库搜 `mapStyle`/`is3D`/`theme` 均为 0）。
  - 推论 3：**能改的是 DOM 那一层**——`Station Details` 抽屉、`Arrivals`/`Routes` 标签页、`Show Terminating` 复选框、字体、背景底色，都是普通 Angular 元素，`theme.css` 能接管。
  - 推论 4：想完全掌控外观 = 自己用同一份 JSON 重画，成本可控（数据现成、格式由 `SystemMapServlet` 决定）。

- **API 端点**（`SystemMapServlet` 里的字面量）：`directions` / `stations-and-routes` / `departures` / `arrivals` / `clients`，前端确实在调 `getUrl("stations-and-routes")`、`getUrl("clients")`。同源、无鉴权，任何我们自己的页面都能直接吃这份数据。

- **端口**：默认 `webserverPort=8888`（`ServerSchema` 常量），配置里可关（`<=0` 即禁用）。

- **监听地址**：`Webserver` 构造器只 `setPort`，**没有 `setHost`** → Jetty 默认绑 `0.0.0.0`。局域网/公网可达（如果端口被转发）。这条对"从文件夹读文件"是硬约束，见风险 2。

- **客户端侧还有第二个 Jetty**：多人游戏时客户端本地起一个，把除 `/creator/*` 以外的**所有请求通过 `PacketForwardClientRequest` 转发给服务端**；单人游戏时不起，直接用集成服务端的那个。日志会打印 `Open the Transport System Map at http://localhost:<port>`。

## 二、挂进去的扩展点（已核实可用性）

| 扩展点 | 可见性 | 能不能直接用 |
| --- | --- | --- |
| `Webserver.addServlet(ServletHolder, String)` | public | 能，但拿不到 `Webserver` 实例 |
| `Init.createWebserverSetup(Consumer<Webserver>)` | public static | **不能直接用**：它是个 setter，只存一个 Consumer；MTR 自己在 `InitClient` 里调用它，我们调用会被覆盖，或反过来覆盖掉 MTR 的 `/creator/` |
| `WebserverResources.get(String)` | public static | 能，运行时取官方页面 |
| `WebServlet` | public，`doGet` 为 protected final | 能继承，但只有一个 `Function<String,String>` 提供内容 |

所以需要一个**极小的 Mixin**：目标是 `org.mtr.core.servlet.Webserver#addServlet`，拦截"注册 `/`（`Main$MainWebServlet`）"这一件事，改成注册我们的**代理 servlet**，并把原 servlet 存下来做委托：

```
请求进来
 ├─ 命中主题接管条件（/、/a/、/a/index.html）→ 由我们输出文档（官方 index.html + 注入）
 └─ 其它一切（main-*.js、chunk-*.js、字体、/mtr/api/map/*）→ 原样交给 MTR 的 servlet
```

这样做的关键好处是：**不重写任何资源分发逻辑**，官方页面的加载路径、`<base href>` 那些坑原封不动，我们只碰"那一个 HTML 文档"。

Mixin 打在 core（`org.mtr.core`，jar 内未重定位，类名稳定）比打在 `Init` 更稳，因为它同时覆盖**服务端**和**客户端本地**两个 `Webserver` 实例，不用两边各写一套。

## 三、文件夹与生效规则

```
config/caihongcity-transit/map/
├── theme.css        # 存在则自动注入到官方页面末尾（改字体/配色/面板/背景/画布滤镜）
├── theme.js         # 存在则自动注入（可操作 DOM、给画布挂事件、埋自己的覆盖层）
├── index.html       # 存在则整页接管，官方页面不再使用
└── assets/          # 任意静态资源，通过 /caihong/assets/<路径> 暴露
```

- 访问地址：默认仍是 `http://localhost:8888/`（**接管在 `/`，不新增 URL**，玩家不需要改书签）。
- 主题作用于"谁"：主题文件在**服务端**读，所以**全服统一**——线路图本来就是全服共识，这点符合预期。
- 玩家本地覆盖（每个玩家自己一套）留到二期：客户端本地 Jetty 的 `/` 也可以同样接管，读客户端自己的 config 目录。

## 四、风险与判定

| # | 风险 | 判定 | 处置 |
| --- | --- | --- | --- |
| 1 | `index.html` 里 `<base href="a">`，相对路径会解析成 `/a/xxx.js` | **未定论**，需要实测 | 实施第一步就用 `curl -I http://localhost:8888/a/main-*.js` 验证；我们的代理只接管文档、其余全委托，所以即使成立也不会坏 |
| 2 | 服务端绑 `0.0.0.0`，我们又要"从文件夹读文件" | **真风险**（任意文件读取 / 陌生人可访问） | 只允许白名单扩展名；用 `toRealPath()` 校验必须落在主题目录内（挡 `..`、挡符号链接）；单文件上限 8 MB；不执行任何服务端脚本 |
| 3 | 文件名 hash 每次构建都变 | 中 | 不硬编码；注入点在 `</head>` 前，资源名由官方文档自带 |
| 4 | MTR 更新会改 core 类名（4.1 已换 stonecutter 重写构建） | 中 | **锁死 4.0.5**；Mixin 只碰一个方法、失败即降级（主题不生效但不崩服） |
| 5 | 单人游戏时客户端本地 Jetty 不存在 | 低 | 主题在服务端读，覆盖单人/多人；客户端本地覆盖是二期功能 |
| 6 | MIT 义务 | 低 | 保留 `Copyright (c) 2022 Jonathan Ho` + MIT 全文到 `NOTICE`/jar 内；不使用 MTR 名称与 logo 暗示官方 |
| 7 | 我们自己的 2D 线路图页面要读 API | 低 | 同源，无鉴权；但 API 结构未文档化，字段名靠读 `SystemMapServlet`/前端代码反推，需要逐个核对 |

## 五、按链路的实施顺序（每环都有等效测试命令）

按"玩家操作链路 + 因果顺序"，且**浏览器就是客户端**，所以等效测试命令是 `curl`（在服务端执行，无需开游戏）：

| 环节 | 玩家看到 | 服务端等效测试 |
| --- | --- | --- |
| 1 打开地图 | 和现在一模一样 | `curl -s http://localhost:8888/ \| grep -c "Transport System Map"` = 1 |
| 2 主题文件被读到 | 页面里多了我们注入的标签 | `curl -s http://localhost:8888/ \| grep "caihong/theme.css"` |
| 3 CSS 生效 | 字体/配色变 | `curl -sI http://localhost:8888/caihong/theme.css` → 200 + `text/css` |
| 4 整页接管 | 换成自己的 HTML | 放 `index.html` 后 `curl -s .../ \| sha256sum` 与本地文件一致 |
| 5 静态资源 | 图片/字体加载 | `curl -sI .../caihong/assets/bg.png` → 200 + `image/png` |
| 6 数据仍然通 | 站点/线路照常显示 | `curl -s .../mtr/api/map/stations-and-routes \| head -c 200` 是 JSON 且 `routes` 非空 |
| 7 安全 | 越界读不到 | `curl -s -o /dev/null -w "%{http_code}" .../caihong/../../server.properties` → 403 |
| 8 无主题时不回归 | 一切照旧 | 删掉整个主题目录，重复第 1、6 环 |

第 2~7 环我在服务端全程可验；**第 3、4 环的"好不好看"由你验收**。

## 六、工作量估计

- Mixin + 代理 servlet + 文件服务 + 路径安全：约 400 行 Java（真机验证 1~2 轮）
- 主题注入（`</head>` 前插入 link/script）+ 缺省主题目录自动生成与 README：约 100 行
- 构建：`caihongcity-transit` 子项目，`compileOnly maven.modrinth:minecraft-transit-railway`（需先验证 Modrinth maven 是否可解析到 4.0.5）
- 我们的 2D 线路图（二期）：独立前端工程，约 600~900 行 TS/原生 JS

## 七、需要你拍板的三点

1. **默认体验**：`/` 保持官方页面 + 注入（保守，外观只改得动 DOM 层），还是默认就换成我们画的 2D 线路图（激进，但外观完全自主）？
2. **主题作用域**：先只做"全服统一"（本方案），还是同时做"每个玩家本地覆盖"？
3. **分发形态**：主题就放 config 目录手改，还是也支持打包成 zip 一键导入（便于在整合包里分发/更新）？

## 八、许可（MTR）

- 仓库 `LICENSE`：**MIT License, Copyright (c) 2022 Jonathan Ho**；Modrinth 项目页 license 字段同为 `MIT`。
- MIT 明确允许修改、再发布、再许可、商用，闭源分发也可以；义务只有"保留版权声明与许可全文 + 不得暗示作者背书"。
- 另外两条与本项目相关：**不授予商标**（不能叫 MTR / 用它的 logo）；MTR 已经离开 1.20.1（4.1 只做 1.21.x），所以我们锁 4.0.5 自行维护。

## 九、落地实现（已上线，2026-12-03）

按你选的「整页替换」实现，子项目 `caihongcity-transit`。

### 结构

```
caihongcity-transit/
├── build.gradle                              # fabric-loom，compileOnly libs/mtr-4.0.5.jar
└── src/main/
    ├── java/com/caihongcity/transit/
    │   ├── CaihongTransit.java               # 入口：建主题目录
    │   ├── mixin/WebserverMixin.java         # 拦 Webserver#addServlet，替换根路径 servlet
    │   └── web/
    │       ├── ThemedMapServlet.java         # 接管 /：整页替换 / 官方页注入
    │       ├── ThemeAssetServlet.java        # /caihong/*：theme.css、theme.js、assets/、examples/
    │       └── ThemeFiles.java               # 主题目录读写 + 路径越界与大小校验
    └── resources/
        ├── fabric.mod.json / caihongcity_transit.mixins.json
        └── caihongcity_transit/examples/index.html
```

### 和原方案的差异（重要）

原方案写「包一个代理 servlet 持有 MTR 原 servlet 再委托」。实现时发现 **`ServletHolder#getServlet()` 在注册阶段返回 `null`**（`inst=false`，Jetty 要 start 后才实例化），拿不到原实例，委托不成立。

改为**同构复刻** `Main$MainWebServlet` 的行为（已逐条对齐字节码）：URI 去掉所有 `/` 得到资源名 → 空名视为 `index.html` → 从 `WebserverResources.get(...)` 取内容 → 用 `ServletBase.sendResponse` 与 `getMimeType` 输出。唯一分叉在"首页文档"：主题目录有 `index.html` 就输出它，否则输出官方页并按需注入 `theme.css` / `theme.js`。

好处是不依赖反射、不改 MTR 内部状态；坏处是如果 MTR 以后改了根 servlet 的资源命名规则，需要同步改 `relativePath()`。

### 主题目录

`<游戏目录>/config/caihongcity-transit/map/`，首次启动自动创建（含 README.md，并把示例页面放到 `examples/index.html`，**不会**自动接管首页）：

| 文件 | 作用 |
| --- | --- |
| `index.html` | 整页替换 `/` |
| `theme.css` / `theme.js` | 不整页替换时，注入到官方页 `</head>` 前 |
| `assets/**` | 经 `/caihong/assets/<相对路径>` 访问 |
| `examples/index.html` | 随模组附带的二维线路图示例 |

安全：扩展名白名单（`assets/`、`examples/`、`theme.css`、`theme.js`）、`normalize + toRealPath` 双重越界校验、单文件 ≤ 8 MB、只输出静态字节、不执行任何服务端脚本。

### 端到端验证记录（真机）

1. Fabric 1.20.1 服务端 + fabric-api 0.92.2 + MTR 4.0.5 + 本模组，启动即打印 `已接管线路图首页：/ ，主题资源挂载在 /caihong/*`。
2. 从 MTRBBS 帖（`thread-7573` 蛋市地铁 2.0）下载真实存档（29 MB）当世界，MTR 数据可用：`stations-and-routes` 返回 **50 站 / 24 条线路**。
3. 把示例页面放成 `map/index.html`，浏览器打开 `http://localhost:8888/`：二维线路图（50 站 / 24 线）、彩色平滑线路、白色站点圆圈、中英站名、右下角图层面板（维度 / 四档线型 / 换乘样式 / 深浅色 / 票价区）、顶部搜索、右侧站点与线路抽屉全部符合预期。
   功能清单与每个操作的 `curl` 等效见 [`TRANSIT_MAP_FEATURES.md`](TRANSIT_MAP_FEATURES.md) 第六节。

### 每个页面操作的服务端等效命令

| 页面操作 | 等效命令 |
| --- | --- |
| 打开线路图 | `curl -s http://localhost:8888/ \| head -c 100` |
| 线路 / 站点数据 | `curl -s 'http://localhost:8888/mtr/api/map/stations-and-routes?x=0&y=64&radius=20000' \| python3 -c "import json,sys;d=json.load(sys.stdin)['data'];print(len(d['stations']),len(d['routes']))"` |
| 站点详情里的坐标/ID | 同上接口里按 `id` 取 `x/y/z` |
| 主题没生效时排查 | `curl -sI http://localhost:8888/caihong/theme.css`（200 = 文件服务正常） |
| 越界防护 | `curl -s -o /dev/null -w '%{http_code}' 'http://localhost:8888/caihong/assets/../../server.properties'` |
