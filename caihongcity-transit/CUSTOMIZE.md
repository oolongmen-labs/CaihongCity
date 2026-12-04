# 自定义线路图网页

本模组把 MTR 的网页线路图（`http://<服务器>:8888/`）交给你自己的 HTML/CSS/JS。
**开箱即用**：不需要任何文件，首页默认就是模组内置的彩虹市页面；下面三种方式用来把它换成你自己的。

## 首页从哪来

| 优先级 | 条件 | 返回的文档 |
| --- | --- | --- |
| 1 | `map/index.html` 存在 | 该文件（整页替换） |
| 2 | `config.json` 的 `default_page = builtin`（默认） | jar 内置的彩虹市页面 |
| 3 | `default_page = official` | MTR 官方页 + 注入 `theme.css` / `theme.js` |
| 兜底 | 内置页面资源缺失 | MTR 官方页 |

控制台会在启动时和首次访问时打印**当前来源**，方便判断改动是否生效。

## 配置文件

`config/caihongcity-transit/config.json`（首启自动生成，改完需重启）：

```json
{
  "default_page": "builtin",
  "generate_files": true,
  "print_startup_info": true
}
```

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `default_page` | `builtin` | `builtin` = 内置页面；`official` = MTR 原版页面。取值非法时按 `builtin` 处理并打 WARN |
| `generate_files` | `true` | 启动时是否补生成 `README.md`、`CUSTOMIZE.md`、`examples/index.html`（已存在的文件不会覆盖） |
| `print_startup_info` | `true` | 启动时是否在控制台打印地址、当前来源、各文件路径与本次新生成的文件 |

## 三种方式

| 方式 | 需要的文件（相对 `config/caihongcity-transit/map/`） | 效果 | 适用场景 |
| --- | --- | --- | --- |
| ① 换肤（保留官方页） | `theme.css`、`theme.js` | 注入到官方页 `</head>` 之前（`theme.js` 带 `defer`） | 只想改配色、加埋点、隐藏几个控件；要求浏览器有 WebGL |
| ② 整页替换 | `index.html` | 直接接管 `/` 的首页文档 | 完全自定义布局与交互（随包附带的示例就是这一种） |
| ③ 改随包默认 | 模组源码 `src/main/resources/caihongcity_transit/examples/index.html` | 重新构建后，所有使用者首次启动拿到的示例页，同时也是「没有自定义页面」时的默认首页 | 想把自己这版当成默认模板分发 |

优先级：**有 `index.html` 时 ① 不再生效**（因为整页已经是你的页面，没有官方页可注入），
且此时 `default_page` 也不参与判断。

## 目录与生效规则

```
<游戏目录>/config/caihongcity-transit/map/
├── index.html      # 可选，整页接管
├── theme.css       # 可选，注入官方页
├── theme.js        # 可选，注入官方页
├── examples/
│   └── index.html  # 内置页面源文件（首启自动生成，不会自动接管首页）
├── assets/         # 任意静态资源 → /caihong/assets/<相对路径>
├── README.md       # 首启自动生成的自定义指引
└── CUSTOMIZE.md    # 首启自动生成的本文件副本
```

- 访问 `/` 时若存在 `index.html`，返回该文件；否则按 `default_page` 返回内置页面（默认）或 MTR 官方页面。
- `theme.css` / `theme.js` 只注入官方页，注入点在 `</head>` 前，`theme.js` 为 `defer`。
- `assets/` 下的文件通过 `/caihong/assets/...` 访问，例如 `assets/bg.png` → `/caihong/assets/bg.png`。
- **改文件不用重启服务器**：每次请求都实时读盘，保存后刷新页面即可（改 jar 内的默认示例才需要重新 build）；
  改 `config.json` 例外，需要重启。
- 只接受静态文件：`index.html`、`theme.css`、`theme.js`、`assets/**`、`examples/**`；单文件 ≤ 8 MB；
  扩展名白名单；符号链接越界一律 404；**不执行任何服务端脚本**（没有模板变量、没有 PHP/JSP）。

## 可用的数据接口（同源、无鉴权）

自定义页面靠这些接口取实时数据，直接 `fetch` 即可：

| 接口 | 方法 | 说明 |
| --- | --- | --- |
| `/mtr/api/map/stations-and-routes?dimension=N` | GET | 全量站点与线路；返回 `{code,currentTime,text,version,data:{stations,routes,dimensions}}` |
| `/mtr/api/map/clients?dimension=N` | GET | 在线玩家位置与乘坐状态 |
| `/mtr/api/map/arrivals?dimension=N` | POST | body `{stationIdsHex:[id], maxCountPerPlatform:5}`，到站信息 |
| `/mtr/api/map/directions?dimension=N` | POST | body 含起终点 id/坐标/玩家 id 与 `maxWalkingDistance`，换乘方案 |
| `/mtr/api/map/departures?dimension=N` | GET | 发车时刻表 + `cachedResponseTime/currentTime`，用于校准倒计时 |

两个容易踩的坑：

1. **坐标只存在于 `routes[].stations[]` 的 `x/y/z` 里**，顶层 `stations` 没有坐标；
2. `routes[].stations[].name` 是**站台名**（"1"、"2"），站名要从顶层 `stations[].name` 取，且格式是 `中文|English`。

## 最小示例（整页替换）

```html
<!DOCTYPE html>
<html lang="zh-CN">
<head><meta charset="utf-8"><title>我的线路图</title></head>
<body>
<div id="app">加载中…</div>
<script>
fetch('/mtr/api/map/stations-and-routes?dimension=0')
  .then(r => r.json())
  .then(({ data }) => {
    const routes = data.routes.map(r =>
      `<li>${r.name.split('|')[0]}（${r.stations.length} 站）</li>`).join('');
    document.getElementById('app').innerHTML = `<ul>${routes}</ul>`;
  });
</script>
</body>
</html>
```

## 换肤示例（保留官方页）

`theme.css` 只能覆盖官方页已有的元素，粗调举例：

```css
/* 官方页是 WebGL 画布，线条颜色改不动，能做的是画布滤镜与外壳配色 */
canvas { filter: saturate(1.15) contrast(1.05); }
body { background: #0b0f16; }
```

要真正掌控线宽、圆角、站名样式，请用方式 ②（官方页面把线路画在 WebGL 顶点里，CSS 触及不到）。

## 引用静态资源

```html
<img src="/caihong/assets/logo.png" alt="logo">
```

## 验证

```bash
# 当前生效的是不是你的页面
curl -s http://localhost:8888/ | head -c 80

# 资源是否挂上
curl -sI http://localhost:8888/caihong/assets/logo.png | head -3

# 数据接口是否正常
curl -s 'http://localhost:8888/mtr/api/map/stations-and-routes?dimension=0' | head -c 160
```

## 常见问题

| 现象 | 原因 |
| --- | --- |
| 改了没变化 | 浏览器缓存：硬刷新（Ctrl/Cmd + Shift + R）或给请求加 `?v=时间戳` |
| 放了自己的 `index.html`，`theme.css` 不生效 | 整页接管后官方页不再渲染，注入逻辑也一并跳过 |
| 官方页一直转圈 | 浏览器没有 WebGL（`canvas.getContext('webgl') === null`）。云主机默认如此，需要在本机 GPU 环境打开 |
| `assets/` 下的图片 404 | 路径要写成 `/caihong/assets/<相对路径>`；符号链接指向目录外的会被拒绝 |
| 改了 `examples/index.html` 没变 | 那是 jar 内的默认模板，运行中的服务器读的是 `config/.../map/` 下的副本 |
