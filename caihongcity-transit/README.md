# 彩虹市：交通（caihongcity-transit）

<p align="left"><img src="src/main/resources/assets/caihongcity_transit/icon.png" alt="icon" width="96"></p>

彩虹市整合包的交通子项目。当前唯一功能：**把 MTR 的网页线路图换成可自定义的外观**。

装好即生效：**没有放任何自定义文件时，首页默认就是模组内置的彩虹市页面**，不再回落到 MTR 原版页面。

不是 fork，是 MTR 的附属模组（addon）；MTR 版本锁 `4.0.5`（Fabric 1.20.1）。

## 功能（当前：基础版）

附带的二维线路图（`examples/index.html`）已经覆盖官方页面的基础能力：

- **地图渲染**：SVG 分层（票价区 / 线路 / 换乘 / 站点 / 站名 / 选中），线路平滑绘制，缩放时线宽与字号按 `1/k` 补偿。
- **线路类型四档可见性**：`SOLID / HOLLOW / DASHED / HIDDEN`，只列数据里实际出现的类型；默认"前两类实线+空心、其余隐藏"，与官方一致；状态存 `localStorage.visibility_<type>`。
- **换乘样式**：`DOTTED / HOLLOW`（`interchange_style`）。
- **深色 / 浅色主题**：`dark_theme`，刷新保持。
- **维度切换**：下拉来自接口的 `dimensions`，切换带 `?dimension=N` 重拉。
- **搜索**：站点（中/英/ID）与线路（中/英/编号/类型）即时匹配，选中即定位。
- **站点面板**：坐标、站点 ID、票价区、经过线路、复制坐标、定位；`到站`（POST `arrivals`，含只显示终到、倒计时、晚点、车辆编号）与 `经过线路`（逐站顺序、行程与停站时间）。
- **线路面板**：编号/类型/环线/车辆段/站数、定位到线路、显示行程与停站时间、逐站表（点站名跳站点面板）。
- **不依赖 WebGL**：纯 SVG，浏览器没有 GPU/WebGL 也能正常显示。

尚未实现：玩家层（`clients`）、方向规划（`directions`）、用 `departures` 校准倒计时。详见
[`docs/TRANSIT_MAP_FEATURES.md`](../../docs/TRANSIT_MAP_FEATURES.md)。

## 用法

启动一次服务端/客户端后，配置与主题目录会自动生成：

```
config/caihongcity-transit/
├── config.json          # default_page / generate_files / print_startup_info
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

## 文档

| 文档 | 内容 |
| --- | --- |
| [`CUSTOMIZE.md`](CUSTOMIZE.md) | 自定义网页的方式：优先级、配置文件、目录规则、可用接口、示例与排错 |
| `src/main/resources/caihongcity_transit/examples/README.md` | 启动时复制到 `map/README.md` 的速查指引（配置项、接口、两个坑） |
| [`MODRINTH.md`](MODRINTH.md) | 发布用的中英双语简介：摘要、正文、分类与许可字段 |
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

## 构建

MTR 4.0.5 不在公共 maven（Modrinth maven 在本机代理下不可用），编译期用本地 jar：

```bash
cd libs
curl -L -o mtr-4.0.5.jar \
  "https://cdn.modrinth.com/data/XKPAmI6u/versions/5cxaj3g8/MTR-fabric-4.0.5%2B1.20.1.jar"
cd ..
JAVA_HOME=/path/to/jdk17 ./gradlew :caihongcity-transit:build
```

产物：`caihongcity-transit/build/libs/caihongcity-transit-0.1.0.jar`。
`libs/` 已在 `.gitignore` 中，不随仓库分发。

## 变更记录

> 约定：每次改动都在此追加一条，并把新增能力同步写进上面的「功能」小节。

- 2026-12-04：首页新增内置页面兜底（`default_page = builtin`，默认），无自定义页面时不再回落到 MTR 原版页；新增 `config/caihongcity-transit/config.json`（`default_page` / `generate_files` / `print_startup_info`）；启动时自动生成 `map/README.md`、`map/CUSTOMIZE.md`、`map/examples/index.html` 并在控制台打印地址、当前来源与文件路径。
- 2026-12-04：新增中英双语发布文案 [`MODRINTH.md`](MODRINTH.md)；模组图标 `assets/caihongcity_transit/icon.png`（512×512，参考彩虹市市徽设计，`fabric.mod.json` 增加 `icon` 字段）。
- 2026-12-03：根 README 增加交通模块条目、交通简介小节与根级变更记录，`./gradlew :caihongcity-transit:build` 加入构建命令。
- 2026-12-03：新增二维线路图基础版（四档线型筛选、换乘样式、深浅色、维度切换、搜索、站点面板含到站/经过线路、线路面板）；新增 [`CUSTOMIZE.md`](CUSTOMIZE.md)；修正文档中"11 种线路类型"的说法（4.0.5 实际只有 8 种，bus 为 4.1 预留）。
- 2026-12-03：整页接管线路图首页（`ThemedMapServlet`）、主题资源挂载 `/caihong/*`、`config/caihongcity-transit/map/` 目录与示例页。
- 2026-12-03：新增 `caihongcity-transit` 子项目骨架与 MTR 4.0.5 编译依赖。

## 许可

本子项目代码 MIT。运行时依赖 MTR（MIT, Copyright (c) 2022 Jonathan Ho），
其版权与许可全文见 [`NOTICE`](NOTICE)。本项目与 MTR 官方无隶属关系，不使用其名称与标识。
