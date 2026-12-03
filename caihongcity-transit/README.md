# 彩虹市：交通（caihongcity-transit）

彩虹市整合包的交通子项目。当前唯一功能：**把 MTR 的网页线路图换成可自定义的外观**。

不是 fork，是 MTR 的附属模组（addon）；MTR 版本锁 `4.0.5`（Fabric 1.20.1）。

## 用法

启动一次服务端/客户端后，主题目录已就位：

```
config/caihongcity-transit/map/
├── README.md            # 自动生成的说明
├── examples/
│   └── index.html       # 附带的二维线路图（基础版：筛选/主题/搜索/站点与线路面板）
├── theme.css            # 可选：注入官方页
├── theme.js             # 可选：注入官方页（defer）
├── index.html           # 可选：整页替换（优先级最高）
└── assets/              # 任意静态资源 → /caihong/assets/<路径>
```

- 想"只换皮"：放 `theme.css` / `theme.js`，官方页 `</head>` 前会自动追加对应标签。
- 想"整页接管"：把 `examples/index.html` 复制到上一级命名为 `index.html`，访问
  `http://localhost:8888/` 看到的就是它。
- 数据仍可调用同源接口：`/mtr/api/map/stations-and-routes`、`/departures`、
  `/arrivals`、`/directions`、`/clients`。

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

## 许可

本子项目代码 MIT。运行时依赖 MTR（MIT, Copyright (c) 2022 Jonathan Ho），
其版权与许可全文见 [`NOTICE`](NOTICE)。本项目与 MTR 官方无隶属关系，不使用其名称与标识。
