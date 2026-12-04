# 彩虹市：交通 / Caihong Transit

用于 Modrinth 项目页的中英双语文案（正文可直接粘贴到 Description，摘要填 Summary）。

## 填写字段

| 字段 | 值 |
| --- | --- |
| Title | `Caihong Transit` |
| Summary（英文，≤256） | `Replaces MTR's web system map with a customizable 2D page: four line styles, interchange styles, dark theme, dimensions, search, station & route panels — no WebGL required.` |
| Summary（中文，≤256） | `把 MTR 的网页线路图整页换成可自定义的二维页面：四档线型、换乘样式、深浅主题、维度切换、搜索、站点与线路面板，不依赖 WebGL。` |
| Categories | `Utility`、`Management`（按 Modrinth 现有分类选最接近的） |
| Loaders | `Fabric` |
| Game versions | `1.20.1` |
| Environment | `Client and server`（服务端必装；客户端可选） |
| License | `MIT` |
| Source / Issues | `https://github.com/oolongmen-labs/CaihongCity` |
| Icon | `caihongcity-transit/src/main/resources/assets/caihongcity_transit/icon.png` |

---

## English

**Caihong Transit** is an addon (not a fork) for **Minecraft Transit Railway (MTR) 4.0.5** on **Fabric 1.20.1**. It takes over MTR's built-in web system map and serves your own page from the mod's config folder — while every other MTR web route and API keeps working unchanged.

### Features

- **Full page takeover, works out of the box** — opening `http://<server>:8888/` lands on the bundled Caihong 2D map with zero configuration. Drop an `index.html` in to replace it, or set `default_page` to `official` to go back to MTR's page.
- **Pure SVG rendering, no WebGL** — works on headless servers, integrated GPUs and low-end laptops where MTR's own map can't even start.
- **Four line visibility styles** — solid / hollow / dashed / hidden, one per route type actually present in your data. Defaults match MTR (first two visible).
- **Interchange styles** — dotted ring or hollow ring.
- **Dark & light theme**, remembered across reloads.
- **Dimension switching** — Overworld / Nether / End, refetched per dimension.
- **Search** — stations (Chinese / English / ID) and routes (name / number / type), instant match, select to focus.
- **Station panel** — coordinates, station ID, fare zone, serving routes, copy coordinates, focus on map; live arrivals with terminating-only filter, countdown, delays and vehicle IDs; and the ordered stop list of each route.
- **Route panel** — number, type, circular state, depots, station count, show travel / dwell times, clickable stop table.
- **Zero external dependencies** — one self-contained HTML file, CSS/JS inlined, no CDN fonts or icons.

### Installation

1. Drop `caihongcity-transit-0.1.0.jar` into `mods/` (required on the server, optional on clients).
2. Start the server once — the config folder is created:

```
config/caihongcity-transit/map/
├── index.html          # optional: full page replacement (highest priority)
├── theme.css           # optional: injected into MTR's own page
├── theme.js            # optional: injected into MTR's own page
├── assets/             # any static file -> /caihong/assets/<path>
└── examples/index.html # the bundled example page
```

3. Nothing else is required — the bundled page is already the default. To customize, copy `examples/index.html` to `index.html` in the parent folder (or write your own) and reload the page. File changes are picked up live — no restart needed.

### Customization

Three levels, documented in [`CUSTOMIZE.md`](https://github.com/oolongmen-labs/CaihongCity/blob/main/caihongcity-transit/CUSTOMIZE.md):

| Level | File | Effect |
| --- | --- | --- |
| Re-skin the official page | `theme.css` / `theme.js` | Injected before `</head>`; needs a WebGL-capable browser |
| Replace the page | `index.html` | Takes over `/`, full control over layout and interaction |
| Change the shipped default | source `examples/index.html` | Becomes the default example for everyone after a rebuild |

The data API is the same one MTR uses, unauthenticated: `/mtr/api/map/stations-and-routes`, `/clients`, `/arrivals`, `/directions`, `/departures`.

### Compatibility & limitations

- Built for **MTR 4.0.5** only. Newer MTR versions may change fields; the page degrades gracefully when they're missing.
- MTR 4.0.5 has **8 route types** (train / light rail / high speed, boat / cruise / high speed boat, cable car, airplane). The `bus_*` types in the web bundle are reserved for MTR 4.1 — the page adapts automatically when they appear.
- Vehicle model is shown as its **vehicle ID** only — the API does not expose a model name.
- The 2D page has no equivalent of MTR's "current elevation view".
- Player layer and directions planning are still in development.

### License

Mod code is MIT. Runtime dependency MTR is MIT, Copyright (c) 2022 Jonathan Ho — full text in `NOTICE`. This project is not affiliated with MTR and does not use its name or logo.

---

## 中文

**彩虹市：交通** 是 **Minecraft Transit Railway（MTR）4.0.5** 在 **Fabric 1.20.1** 上的附属模组（addon，非 fork）。它接管 MTR 自带的网页线路图，从模组的配置目录提供你自己的页面；MTR 其余网页资源与接口保持原样。

### 功能

- **整页接管、开箱即用**：访问 `http://<服务器>:8888/` 默认就是内置的彩虹市二维线路图，什么都不用配；放 `index.html` 可整页替换，`default_page` 设为 `official` 可切回 MTR 原版页。
- **纯 SVG 渲染、不依赖 WebGL**：没有 GPU 的服务器、核显笔记本也能正常显示（MTR 自带页面在这些环境里会一直转圈）。
- **四档线型可见性**：实线 / 空心 / 点线 / 隐藏，只按数据里实际出现的线路类型生成图例，默认前两类可见，与官方一致。
- **换乘样式**：点线环 / 空心环。
- **深色 / 浅色主题**：刷新后保持。
- **维度切换**：主世界 / 下界 / 末地，按维度重新拉取数据。
- **搜索**：站点（中文 / 英文 / ID）与线路（名称 / 编号 / 类型）即时匹配，选中即定位。
- **站点面板**：坐标、站点 ID、票价区、经过线路、复制坐标、定位；到站信息（终到过滤、倒计时、晚点、车辆编号）；每条线路的逐站顺序。
- **线路面板**：编号、类型、环线状态、车辆段、站点数、显示行程 / 停站时间、逐站表可点击跳转。
- **零外部依赖**：单文件 HTML，CSS/JS 内联，不引用 CDN 字体或图标。

### 安装

1. 把 `caihongcity-transit-0.1.0.jar` 放进 `mods/`（服务端必装，客户端可选）。
2. 首次启动后生成配置目录：

```
config/caihongcity-transit/map/
├── index.html          # 可选：整页替换（优先级最高）
├── theme.css           # 可选：注入官方页
├── theme.js            # 可选：注入官方页
├── assets/             # 任意静态资源 → /caihong/assets/<路径>
└── examples/index.html # 随包附带的示例页
```

3. 不需要额外操作，内置页面已经是默认首页。想自定义：把 `examples/index.html` 复制到上一级命名为 `index.html`（或写自己的），刷新网页即可；改文件无需重启服务器。

### 自定义

三种方式并存，详见 [`CUSTOMIZE.md`](https://github.com/oolongmen-labs/CaihongCity/blob/main/caihongcity-transit/CUSTOMIZE.md)：

| 方式 | 文件 | 说明 |
| --- | --- | --- |
| 换肤（保留官方页） | `theme.css` / `theme.js` | 注入官方页 `</head>` 前；需浏览器支持 WebGL |
| 整页替换 | `index.html` | 接管 `/`，完全掌控布局与交互 |
| 改随包默认 | 源码 `examples/index.html` | 重新构建后作为所有使用者的默认示例 |

数据接口同源、无鉴权：`/mtr/api/map/stations-and-routes`、`/clients`、`/arrivals`、`/directions`、`/departures`。

### 兼容与限制

- 仅适配 **MTR 4.0.5**；MTR 升级后字段可能变化，页面按缺字段降级处理。
- 4.0.5 只有 **8 种线路类型**（铁路 / 轻铁 / 高铁 / 渡轮 / 游轮 / 快船 / 缆车 / 飞机）；网页 bundle 里的 `bus_*` 是 4.1 预留，页面会自动适配未来新增类型。
- 车型只能显示车辆编号，接口不提供车型名称。
- 二维页面没有官方“当前高度视角”的等价实现。
- 玩家层与方向规划仍在开发中。

### 许可

本模组代码 MIT。运行时依赖 MTR（MIT, Copyright (c) 2022 Jonathan Ho），全文见 [`NOTICE`](https://github.com/oolongmen-labs/CaihongCity/blob/main/caihongcity-transit/NOTICE)。本项目与 MTR 官方无隶属关系，不使用其名称与标识。
