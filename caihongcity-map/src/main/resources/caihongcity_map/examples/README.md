# 彩虹市：地图 · 线路图自定义指引

这个目录由模组自动生成，用来控制 MTR 线路图网页（默认 `http://localhost:8888/`）长什么样。

## 首页从哪来（优先级从高到低）

| 顺序 | 条件 | 首页内容 |
| --- | --- | --- |
| 1 | 本目录有 `index.html` | 你的页面，整页接管 |
| 2 | `config/caihongcity-map/config.json` 里 `default_page = builtin`（默认） | 彩虹市交通内置页面 |
| 3 | `default_page = official` | MTR 原版页面，并注入 `theme.css` / `theme.js` |

内置页面就是 `examples/index.html`（随 jar 附带的二维 SVG 线路图）。**不需要任何配置，
开服即可用**；想要自己的页面，把 HTML 放进本目录命名为 `index.html` 就覆盖掉了。

## 目录

```
config/caihongcity-map/
├── config.json          # default_page / generate_files / print_startup_info
└── map/
    ├── index.html       # 可选：整页替换（优先级最高）
    ├── theme.css        # 可选：注入到「原版页面」的 </head> 前
    ├── theme.js         # 可选：注入到「原版页面」（defer）
    ├── README.md        # 本文件
    ├── CUSTOMIZE.md     # 完整说明：接口、坑、示例、排错
    ├── assets/          # 任意静态资源 → /caihong/assets/<文件名>
    └── examples/
        └── index.html   # 内置页面源文件，可直接复制改成自己的
```

## 线路图工具（写盘只走这里）

网页是只读的；导入页面、导入线路图、改绑定都在服务器控制台：

```
/caihongtransit doctor                          自检
/caihongtransit import-page <html>              装自定义首页
/caihongtransit import-rmp <json> [名字]        导入 RMP 线路图
/caihongtransit tool                            起绑定工作台（0.0.0.0:8899，IP 白名单）
/caihongtransit tool allow                      把执行者当前 IP 加入白名单（7 天）
/caihongtransit stop
```

工具就在模组 jar 里（不再单独释放），可以离线跑：
`./caihong-transit.sh --game-dir <游戏目录> doctor`。

## 配置项

`config/caihongcity-map/config.json`，改完重启服务器：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `default_page` | `builtin` | `builtin` = 内置页面；`official` = MTR 原版页面（配 theme.css / theme.js 用） |
| `generate_files` | `true` | 启动时是否补生成本目录下的指引与 `examples/index.html`（不会覆盖已有文件） |
| `print_startup_info` | `true` | 启动时是否在控制台打印上面这些路径与当前首页来源 |
| `tool.port` | `8899` | 绑定工作台端口（绑 0.0.0.0，访问靠 IP 白名单） |
| `tool.allow_lan` | `false` | **已废弃**：工具固定绑 0.0.0.0 |
| `rmp.default_style` / `rmp.default_fallback` | `auto` / `generic-capsule` | 标准线路图的默认样式体系与副方案 |

## 可用接口（同源、无鉴权）

| 接口 | 方法 | 说明 |
| --- | --- | --- |
| `/mtr/api/map/stations-and-routes?dimension=N` | GET | 站点、线路、维度列表 |
| `/mtr/api/map/clients` | GET | 在线玩家与所在位置 |
| `/mtr/api/map/arrivals` | POST | 某站到站信息，body `{"stationIdsHex":["<站ID>"],"maxCountPerPlatform":5}` |
| `/mtr/api/map/directions` | POST | 起终点路径规划 |
| `/mtr/api/map/departures` | GET | 发车时刻 |

响应统一信封：`{code, currentTime, text, version, data}`，`code` 为 200 表示成功。

## 两个容易踩的坑

1. **坐标不是经纬度**：站点只有 `x` / `z` 两个平面坐标，直接当 SVG 坐标用，别去查地图。
2. **`route.stations[].name` 是站台名，不是站名**：要站名请用 `station.id` 去 `data.stations` 里对。

## 限制

- 只读静态文件，不执行任何服务端脚本；
- 单文件上限 8 MB，扩展名白名单（html/css/js/json/svg/png/jpg/webp/gif/woff2/woff/ttf）；
- `..` 与符号链接越界请求一律 404；
- 端口 8888 默认对所有网卡开放，公网服务器请务必在防火墙里限制来源。

更多用法、最小示例与排错见同目录 `CUSTOMIZE.md`，或仓库
`caihongcity-map/CUSTOMIZE.md`。
