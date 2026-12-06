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

`config/caihongcity-transit/config.json`（首启自动生成；老版本缺的段落会自动补齐，改完需重启）：

```json
{
  "default_page": "builtin",
  "generate_files": true,
  "print_startup_info": true,
  "tool": { "port": 8899, "allow_lan": false },
  "rmp": {
    "default_style": "auto",
    "default_fallback": "generic-capsule",
    "silent_downgrade": true
  }
}
```

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `default_page` | `builtin` | `builtin` = 内置页面；`official` = MTR 原版页面。取值非法时按 `builtin` 处理并打 WARN |
| `generate_files` | `true` | 启动时是否补生成 `README.md`、`CUSTOMIZE.md`、`examples/index.html`（已存在的文件不会覆盖） |
| `print_startup_info` | `true` | 启动时是否在控制台打印地址、当前来源、各文件路径与本次新生成的文件 |
| `tool.port` | `8899` | **已废弃**：网页工具端口改读 `config/opanel.json` 的 `webServerPort`（默认 3000） |
| `tool.allow_lan` | `false` | 只有显式设为 `true` 才监听 `0.0.0.0`，否则强制只听 `127.0.0.1` |
| `rmp.default_style` | `auto` | `auto` = 按 RMP 里的样式 id 原样渲染；也可写 `shanghai` / `beijing` / `guangzhou` / `hongkong` / `chongqing` / `jr` / `shenzhen` |
| `rmp.default_fallback` | `generic-capsule` | 副方案，只能取 `generic-dot` / `generic-capsule` / `generic-ring`（元素需求最少的那几种） |
| `rmp.silent_downgrade` | `true` | 站点样式降级时只做角落计数，不弹窗 |

> 线路图本身的端口不在这里 —— 它继承 MTR 的网页端口，本模组只接管首页文档。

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
├── rmp/            # 标准线路图（由工具导入，不要手写 network.json）
│   ├── network.json    # 归一化后的 RMP 图数据
│   ├── index.json      # 线路图注册表（current 指向当前使用的那份）
│   ├── bindings.json   # 车站级绑定：线路图节点 → 游戏车站 id
│   └── styles/         # 车站样式注册表与自定义 glyph
├── README.md       # 首启自动生成的自定义指引
└── CUSTOMIZE.md    # 首启自动生成的本文件副本

<游戏目录>/config/caihongcity-transit/
├── config.json
├── map/            # 上面这一整棵树
└── tools/          # 已废弃（旧版本释放过子程序，可删）
```

- 访问 `/` 时若存在 `index.html`，返回该文件；否则按 `default_page` 返回内置页面（默认）或 MTR 官方页面。
- `theme.css` / `theme.js` 只注入官方页，注入点在 `</head>` 前，`theme.js` 为 `defer`。
- `assets/` 下的文件通过 `/caihong/assets/...` 访问，例如 `assets/bg.png` → `/caihong/assets/bg.png`。
- **改文件不用重启服务器**：每次请求都实时读盘，保存后刷新页面即可（改 jar 内的默认示例才需要重新 build）；
  改 `config.json` 例外，需要重启。
- 只接受静态文件：`index.html`、`theme.css`、`theme.js`、`assets/**`、`examples/**`；单文件 ≤ 8 MB；
  扩展名白名单；符号链接越界一律 404；**不执行任何服务端脚本**（没有模板变量、没有 PHP/JSP）。

## 线路图工具：所有写盘操作的唯一入口

**网页永远只读。** 导入页面、导入 RMP 线路图、改绑定这些「只有服主该做」的事，
都走一个打包在模组里、可以单独运行的程序。它不是网页的一部分，也不监听公网。

### 两种启动方式

```bash
# ① 服务器控制台（推荐，权限天然只有 OP 能用）
/caihongtransit help
/caihongtransit doctor
/caihongtransit import-page /path/to/mypage.html
/caihongtransit import-rmp /path/to/city.json egg-city
/caihongtransit tool          # 手动起网页工具（通常自动启动，无需操作）
/caihongtransit stop

# ② 离线（准备好再开服，或另一台机器上处理）
cd config/caihongcity-transit/tools
./caihong-transit.sh --game-dir /srv/mc doctor          # Windows 用 caihong-transit.bat
java -jar mods/caihongcity-transit-0.1.0.jar --game-dir /srv/mc import-rmp city.json --id egg-city
```

游戏目录也可以用环境变量指定：`export CAIHONG_GAME_DIR=/srv/mc`。

### 各命令做什么

| 命令 | 作用 | 安全措施 |
| --- | --- | --- |
| `doctor` | 自检配置、首页、线路图、样式、绑定、端口，一条命令列出全部坏项 | 只读，不改任何文件 |
| `import-page <html>` | 把 HTML 装成首页（等价于手写 `map/index.html`） | 只收 `.html/.htm`、≤ 8 MB；目标已存在要 `--force`；覆盖前自动备份 |
| `import-rmp <json> [名字]` | 把 RMP 存档归一化成 `map/rmp/network.json` + 注册表 | 判车站只认 `attributes[type].names`；装饰节点（线名号牌、文本、图片）自动排除；覆盖前备份 |
| `tool` | 手动起网页工具（服务端启动时已自动起，一般不用敲） | 端口/密钥与 OPanel 共用，需登录 |
| `stop` | 停掉网页工具 | — |

### 网页工具（线路图工具）

服务端启动完成后会**自动**在 `config/opanel.json` 的 `webServerPort`（默认 3000）上启动，控制台会打印：

```
[工具] 线路图工具已启动：http://<本机 IP>:3000/
[工具]   密钥与 OPanel 共用（config/opanel.json）
```

- **密钥与 OPanel 完全一致**：首次启动生成 16 位随机串，哈希存 `config/opanel.json` 的 `accessKey`
  （BCrypt(SHA-256→Base64)），明文写 `opanel/INITIAL_ACCESS_KEY.txt`；登录一次后该文件自动删除。
  忘记密钥时删掉 `accessKey` 重启即可重新生成。
- 监听地址取 `config/opanel.json` 的 `webServerHost`（默认 `0.0.0.0`）；端口被占用会明确报错，不会顺延。
- **装了 OPanel 时自动让位**：不再监听端口，改为在 OPanel 侧边栏出现「线路图工具」扩展页
  （需把 `caihongcity-transit-opanel-<ver>.jar` 放进 `opanel/extensions/`）。已用 **OPanel 2.2.13 + Fabric 1.20.1**
  真机装过并跑通，见下一节。

#### 装了 OPanel（实测 2.2.13）

1. **Loader 版本**：OPanel 2.2.13 要求 Fabric Loader **≥ 0.16.14**（1.20.1 默认装的 0.15.x 会直接拒启）。
   升级：`java -jar fabric-installer.jar server -mcversion 1.20.1 -loader 0.16.14 -dir <服务器目录>`。
2. 把 OPanel 的 `opanel-fabric-1.20-build-2.2.13.jar` 放 `mods/`，本扩展
   `caihongcity-transit-opanel-0.1.0.jar` 放 `opanel/extensions/`，重启。
3. 日志应出现：
   `[彩虹市线路图工具] 线路图工具已挂载到 OPanel：/panel/ext/caihongcity-tool/`
   与 `OPanel web server is ready on 0.0.0.0:3000`。此时主模组**不再**监听 3000。
4. 登录 OPanel（`opanel/INITIAL_ACCESS_KEY.txt` 里的密钥，登录接口 `POST /api/auth/`，body `{"accessKey":"<key>"}`，
   文件在密钥生效后会被 OPanel 删掉，记得先记下），左侧「扩展 → 线路图工具」即可。
5. 扩展页的接口挂在 **`/api/extension/caihongcity-tool/…`**，和独立模式的 `/api/tool/…` 是同一套路由；
   页面会自动按当前路径选 base，自定义时不要写死 `/api/tool`。
   扩展的静态页由 OPanel 以 `/panel/ext/<id>/`（或资源地址 `/api/extension-res/<id>/`）渲染，
   OPanel 的扩展类加载器看不到模组类，扩展用反射沿类加载器链找 `ToolHost`——这是它能跑起来的关键。
- 页面能力：
  - 编辑并保存 `index.html` / `theme.css` / `theme.js` / `rmp/render.js` / `priority.json`，
    每次保存前自动备份，可一键回滚到上一版；
  - 车站一对一绑定（选线路图车站 → 选游戏车站）、解绑、清理多对一、按站名重建；
  - **绑定整条交路**：弹框里各选一条交路（RMP 侧按 `lineCode`+`color` 检测出的线链，正/反向各算一条；
    MTR 侧直接取交路），再各选**起点与终点**（默认整条：起点=首站、终点=末站，绑到终点即止，
    想只绑一截就把终点往前移），两侧按**下标逐站对位**，绑定前先出完整预览
    （将绑定 / 已一致 / 改绑，红色标出会被抢的旧绑定），确认后一次写入；
    长度不等时**不再拒绝**：按较短的一段绑完，剩下的一律不绑，并在预览里列出「以下车站不绑定：…」；
    终点排在起点之前会提示改用「反向」那条交路；
  - **所有下拉菜单都能搜**：线路图页（维度 / RMP 样式 / 每种种类的线段样式 / 服务方向）与工具页
    （车站、交路、起点、终点）都是「按钮 + 搜索框 + 过滤列表」，回车选第一项、Esc 关闭；
  - **撤回 / 重做（时间线）**：每一次绑定写盘（单站绑定、解绑、清理多对一、按站名重建、按交路绑定）
    都会在时间线上留一步，最多 **32 步**；光标停在哪一步，`bindings.json` 就是那一刻的样子。
    - `撤回`：光标后退一步，**不删记录**，随时可以 `重做` 回来；
    - `重做`：光标前进一步；
    - 「绑定时间线」弹框里点任意一步「回到这里」即可跳到那一刻；
    - **只有在撤回状态下再做新操作**时，才丢弃光标之后的记录（主流软件的 redo 分支语义）；
    - 快捷键：`Ctrl+Z` 撤回，`Ctrl+Shift+Z` / `Ctrl+Y` 重做（在输入框、文本域里不拦截，保留系统自带撤销）。
  - 右侧嵌入式预览是从 MTR 端口（`config/mtr.json` 的 `webserverPort`）加载的成品页面，
    保存后修订号变化，预览与已打开的地图页会在 3 秒内自动刷新。

```bash
# —— 独立模式（没装 OPanel）——
# 登录（把 <key> 换成 opanel/INITIAL_ACCESS_KEY.txt 里的密钥）
curl -s -c cj -X POST http://127.0.0.1:3000/api/tool/session -d '{"key":"<key>"}'
# 状态 / 文件 / 绑定
curl -s -b cj http://127.0.0.1:3000/api/tool/state
curl -s -b cj "http://127.0.0.1:3000/api/tool/files?name=index.html"
curl -s -b cj http://127.0.0.1:3000/api/tool/bindings

# 交路列表 → 预览对位 → 写入
curl -s -b cj http://127.0.0.1:3000/api/tool/bindings/routes
# rmpStart/rmpEnd/mtrStart/mtrEnd 传空串＝取该交路的首站/末站；只绑一截就传车站 key
curl -s -b cj -X POST http://127.0.0.1:3000/api/tool/bindings/plan -d \
  '{"rmpRouteId":"rmp:7:f","rmpStart":"","rmpEnd":"","mtrRouteId":"mtr:CFD58DD1123EB399","mtrStart":"","mtrEnd":""}'
curl -s -b cj -X POST http://127.0.0.1:3000/api/tool/bindings/route -d \
  '{"rmpRouteId":"rmp:7:f","rmpStart":"","rmpEnd":"stn_-W0A8EELG6","mtrRouteId":"mtr:CFD58DD1123EB399","mtrStart":"","mtrEnd":""}'

# 时间线：cursor＝当前生效到第几步，items[].current 标出当前步
curl -s -b cj http://127.0.0.1:3000/api/tool/bindings/history
# 撤回一步 / 重做一步（不删记录）
curl -s -b cj -X POST http://127.0.0.1:3000/api/tool/bindings/undo
curl -s -b cj -X POST http://127.0.0.1:3000/api/tool/bindings/redo
# 跳到某个时间点（0＝最初，maxSeq＝最新）
curl -s -b cj -X POST http://127.0.0.1:3000/api/tool/bindings/undo -d '{"seq":3}'

# —— 装了 OPanel（2.2.13 实测）——
# OPanel 自己管密钥：body 是 accessKey
curl -s -c cj -X POST http://127.0.0.1:3000/api/auth/ -H 'Content-Type: application/json' \
  -d '{"accessKey":"<key>"}'
curl -s -b cj http://127.0.0.1:3000/api/extension/caihongcity-tool/status
# → {"extension":"caihongcity-tool","host":"ready","opanel":"2.2.13"}
curl -s -b cj http://127.0.0.1:3000/api/extension/caihongcity-tool/state
# 其余路由把 /api/tool 换成 /api/extension/caihongcity-tool 即可（含 bindings/history、undo、redo）
```

### 已经能用的校验

```bash
# 导出一份 RMP → 归一化 → 自检
java -jar mods/caihongcity-transit-0.1.0.jar --game-dir /srv/mc import-rmp city.json --id city
java -jar mods/caihongcity-transit-0.1.0.jar --game-dir /srv/mc doctor

# 网页工具状态（先登录换 cookie，见上一节）
curl -s -b cj http://127.0.0.1:3000/api/tool/state
```

`import-rmp` 的输出会告诉你：认出了多少站、多少线、画布尺寸，以及**哪些车站样式不在支持列表内**
（这些站会按「同体系近似 → 副方案」渲染，不会让整张图失败）。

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


## 标准线路图（RMP）怎么改

导入过 RMP 之后，顶栏会出现 `游戏线网 / 线路图` 切换；没有 `network.json` 时这个切换会自己藏起来。
线路图相关的文件都在 `config/caihongcity-transit/map/rmp/`：

| 文件 | 作用 | 能不能改 |
| --- | --- | --- |
| `network.json` | 归一化后的线网（`nodes` 全部节点 / `stations` 车站 / `edges` 带路径类型与参数 / 画布） | 只由 `import-rmp` 写，手改会被下次导入覆盖 |
| `index.json` | 当前用的是哪一份线网、导入时间、站数线数 | 同上 |
| `bindings.json` | 线路图车站 ↔ 游戏车站的绑定 | 可手改，结构见 [`docs/RMP_IMPORT_DESIGN.md`](../../docs/RMP_IMPORT_DESIGN.md) 第 5 节；`/caihongtransit doctor` 会校验 |
| `render.js` | 渲染器本体：站标、线路、标签、交互 | **可以整份替换**。首启从 jar 释放，之后不覆盖；改坏了删掉重启即可恢复 |
| `styles/index.json` | 19 个受支持样式的注册表 | 可改，用来加自建体系的样式 |
| `legend.json` | 被标为「图例」的节点（`keys`）与被解除的自动标记（`disable`） | 可手改，但推荐用 `legend` 命令 |

### 图例元素

作品里画的图例（样例站标＋说明文字）常常也带站名，导入时会被当成车站。两套办法处理：

```bash
/caihongtransit legend                          # 列表：自动 / 手动 / 已解除
/caihongtransit legend rect -650 1150 -550 1400  # 按矩形批量框选（RMP 画布坐标）
/caihongtransit legend add stn_xxx stn_yyy       # 精确标
/caihongtransit legend remove stn_xxx            # 取消（自动标记会记进 disable，重新导入也不回弹）
/caihongtransit legend clear                     # 清空手动标记并恢复自动标记
```

图例元素照原样式画在图上，但**不参与绑定、不响应点击、不计入站数**，也不会出现在「未绑定」统计里；
画布边界会把图例一起算进去，所以不会被裁到画面外。导入时「只连装饰端点」的节点自动进这一类，控制台会点名。

`render.js` 是受托管文件：没改过就随模组升级（旧版存成 `render.js.bak.<时间>`），改过则保留你的版本并在控制台提示。

渲染器对外只依赖四个东西，所以自己重写也不难：

```js
// 页面会这样调用；你的实现只要提供同名方法即可
window.CaihongRmp = {
  create: ({ svg, onStation }) => ({
    load(), setScheme({ primary, fallback, onlyFallback }), stats(),
    station(key), binding(key), network(), select(key), focusKey(key), zoomBy(k), fit()
  }),
  families, pickName, sameName
};
```

### 单向区间与方向箭头

合并规则只合并「**同色 + 起止站完全相同 + 两个方向都有**」的区间。所以：

- 一条线两个方向停靠站不一致时（比如 30路 上行 `A→B→C→D`、下行 `D→B→A` 跳过 C），
  下行那一段会**单独画一条不经过 C 的线段**；如果这条直线刚好会压到 C 的站标上，
  所有线路几何都会先**吸附到站心**（`stations` 列表坐标）——存档里同一站不同方向可能存了各自站台坐标，不吸附的话反向线段会跟站标错开。

  程序会把这一段用**折线绕过去**：转折点就设在那个站的旁边（站心沿当前行进方向的法向、外推 `站半径 + detourClear×线宽`，`detourClear` 默认 2.6），
  从行进方向一端开始扫，每遇到一个「本线不停靠」的站就加一个转折点，直到画完这个区间。
- 判定阈值（`站半径 + 1.1×线宽`）和推距全部用**世界坐标的固定量**，与缩放无关：同一个折点在任何缩放下坐标完全一样，不会「缩小时折点跑掉」。
  站半径取 `stationR + 档位×stationStep`（世界单位），`detourClear×线宽` 也按世界单位算。
- 避让不再要求这段是单向区间：**同一股（同色）线只要不停靠某个本线车站就绕开**，
  所以「双向都跳站」的快车/大站车，它直接跨过的那一段也会绕开被跳过的站。不属于这条线的站不参与判定（压到也不管）。
- 某段只有单向走法（单向区间），或整条线只有一个方向的记录（单向线路），这一段就会带**方向箭头**。
- 箭头是「挖空」的 V 形（chevron）：用画布底色在线上抠出箭头，**横向宽度 = 线宽**（不会盖到并排邻居），长度 1.7 倍线宽；
  方向取该处的真实行进方向，位置按**实际折线**累计长度算（绕行后也贴着线走）。
- **一个区间会按固定间隔重复画箭头**，四个参数都在 `priority.json` 的 `layout` 里：
  | 键 | 默认 | 含义 |
  | --- | --- | --- |
  | `arrowScale` | 1 | 箭头大小（0 = 完全不画） |
  | `arrowStart` | 26 | 第一个箭头距区间端点的距离（屏幕 px） |
  | `arrowGap` | 88 | 相邻箭头的间隔（屏幕 px）；设 0 就退回「整段只画一个」 |
  | `arrowMax` | 24 | 单个区间最多几个箭头，防止超长区间刷屏 |
  | `detourClear` | 2.6 | 绕站折线离站心的额外距离（倍数线宽，按世界单位算，不随缩放变化） |

  改法：`CaihongMap.layout.set({ arrowGap: 120, arrowMax: 8 })`，或直接写 `priority.json`。

### 线路预览模式

类似 MTR 的「线路图」：把**整条线（不分方向）**放在最上层重画，其他元素全部灰掉，方便看清这条线到底怎么走。

- 进入方式：打开任何线路都会自动进入（站点抽屉「经过线路」点线路标签、站表/线路面板、`CaihongMap.preview(key)`）。
- **地图上永远是整条线（两个方向都画）**；方向只影响右侧站表——面板里的「方向」下拉选上行/下行后，站表只列该方向的停靠站，地图不变。
- 预览按**服务逐条取段**：先走第一条服务（上行）的每个区间，再走下一条（下行 / 支线 / 区间车 / 分段），
  取到的都是主图里已经按合并规则画好的真实图元，再按主图顺序叠回去 ——
  所以**屏幕效果与主图完全一致**（包括绕行折线、箭头、空心线、并排偏移），但每条服务仍是分开走的，
  支线/区间车独有的区间也会一并出现在预览里。
- 预览时：左上角出现 `正在预览：线路名` 提示条，右侧抽屉切换成这条线的站表（按顺序，含环线标记）。
- 预览层不受「站名优先级收敛」影响：**整条线的站名全都会显示**，看清单向区间、跳过站都靠这一眼。
- 退出：`Esc`、点提示条上的 ✕、关闭右侧抽屉、或直接点任意车站。
- 脚本接口：`CaihongMap.preview(groupKey)`、`CaihongMap.exitPreview()`、`CaihongMap.isPreview()`；
  `groupKey` 就是 `CaihongMap.lines()` 里每项的 `key`（同一线路两个方向共用一个 key）。
- 方向相关接口（自定义面板 / 下拉用）：
  - `CaihongMap.directions(key)` → `[{ id, dir, from, to, stations }]`，`dir` 是 `上行` / `下行` / `''`；
  - `CaihongMap.setDirection(routeId)` → 切换站表方向，地图上的整线高亮保持不变；
  - `CaihongMap.openRoute(id, dirId)` → 打开线路面板并按指定方向列站。

### 同一条线的上下行怎么算（重要）

MTR 里一条双向线路在 `stations-and-routes` 接口里是**两条记录**（备注 `shang` / `xia`，中英文名相同）。
页面按 MTR 的口径合并：**「中文名 | English Name」相同就是同一条线**，第三段空位、第四段备注（`shang`/`xia`/`上`/`下`）
不参与判定。合并后：

- 状态栏显示 `50 站 · 16 线（24 班次）`——16 是逻辑线路数，24 是接口里的班次记录数；
- 换乘数、站点尺寸、优先级权重都按**线路**算，不会因为上下行把换乘算成两倍；
- 站点抽屉「经过线路」每线只列一次，点标签直接开该线面板；
- 线路面板按「服务」列站序，副标题标线路的服务构成（如 `上行 / 下行 · 1 条支线`）。
- 接口：`CaihongMap.lines()` 返回逻辑线路（`{ key, zh, en, type, color, colors, ids, primary, stations, services }`），
  `CaihongMap.lineOf(routeId)` 反查所属线路，`openRoute()` 既接受线路 key 也接受任一班次 id。

### 服务：方向 / 支线 / 区间车 / 分段运营

存档里**每一条班次记录都是一个独立服务**，页面不再把它们当成「两个方向」草草了事：

| `kind` | 判定 | 例子 |
| --- | --- | --- |
| `main` | 站表与主记录相同（顺序可不同），或只是少停几站但两端相同 | 上下行、跳站快车 |
| `branch` | 与主记录共用至少一个站，但走向分叉 | 主线中途岔出的支线 |
| `short` | 站表是主记录的真子集，且两端不同 | 区间车 / 短交路 |
| `segment` | 与主记录一个站都不共用 | 同名线路的分段运营 |

关键设计：**几何上各自出段，展示上再合并**。

- 每一条服务按自己的站序出线段，再用老规则合并——「起止站相同 + 颜色相同 → 合成一条」，
  颜色不同则**并排偏移**（共线区间、并行线路）；
- 所以屏幕上看起来还是「一条线」，但每条服务的走向、停站、单向性都还是分开计算的；
- **折返（灯泡线 / 回头车）不单独处理**：同一站对、同色照旧合成一条，线路图上不体现折返走法；
  这类记录在服务列表里按区间车归类，首尾同站时标签只写一次站名；
- 站点线路数、换乘数、优先级仍按**线路**计（不是按服务），统计口径与铁路仪表板一致；
- 线路面板的「方向」下拉在服务多于两项时改叫「服务」，逐项给出 `上行 · A → B`、
  `支线 · C → D`、`区间车 · A → C`、`分段 · …`；
  完全重复的记录会合并成一项并标「（N 班次）」；
- 站点抽屉里同一条线的所有服务**合并成一条**显示，站序取「经过本站的服务里最长的那条」，
  所以只被支线覆盖的车站也能看到自己那一段，标题后标 `· 1 条支线` 之类的构成摘要；
- 优先级里的「首末站加成」按**每条服务自己的两端**判定，支线/区间车的起讫站同样算端点；
  站点并集参与优先级统计，不再出现「支线独有站没有权重 → 被当成 5 档永远显示」。

接口：

- `CaihongMap.services(key)` → `[{ id, kind, dir, label, from, to, stations, color, type, circular }]`
- `CaihongMap.segments(key)` → 按服务给出的世界坐标折线 `[{ id, kind, dir, label, color, points:[{id,x,z}] }]`，
  需要自己画线时用这个，再按需合并；
- `CaihongMap.directions(key)` 保留（旧字段不变，新增 `kind` 与 `label`）。

### 交通工具种类：显示 / 隐藏 / 线段样式

菜单「交通工具种类」里每种类型一行：左边是开关（显示 / 隐藏），右边下拉是它用的线段样式。
样式共五种：`SOLID` 实线、`HOLLOW` 空心、`DASHED` 虚线、`DOTTED` 点线、`DOUBLE` 双线。

```js
M.typeStyles();                       // → { train_normal: { visible, style, official }, … }
M.lineStyles();                       // → ['SOLID','HOLLOW','DASHED','DOTTED','DOUBLE']
M.setTypeStyle('train_normal', 'DOTTED');
M.setTypeVisible('airplane_normal', false);
M.typeVisible('train_normal');        // → true / false
M.keepStationsOfHidden(true);         // 隐藏某类后，只被它经过的车站仍淡显（不可点）
```

- **官方兼容**：`visibility_<type>` 仍只写官方四态，扩展样式（点线 / 双线）在官方键里记为 `SOLID`，
  实际样式另存 `linestyle_<type>`；所以官方线路图打开同一个存档不会因为不认识的键而把线路隐藏。
- `priority.json` 可以预置：`"typeStyles": { "train_normal": "DOTTED", "airplane_normal": "DOUBLE" }`（优先级高于 `linestyle_<type>`）。
- 同一条走廊上同色的多股线合并时，按「样式权重」取最显眼的一条（实线 / 双线 > 空心 > 虚线 / 点线）。
- 车站只随可见线路出现：某站的线路全部不可见（种类被隐藏，或班次在铁路仪表板里设为「在线路图中隐藏」）时，该站整个不画。

### 车站绑定：标准线路图 ⇄ 游戏线网（一对一）

`map/rmp/bindings.json` 是唯一权威：`stations` 里每条是「线路图节点 key → 游戏车站 id」。
绑定是**双射**：一个节点只能绑一个车站，一个车站也只能被一个节点绑。

**图例元素不参与绑定**：节点带 `legend: true`（导入时自动判定）或写进 `map/rmp/legend.json` 的 `keys`，
就既不出现在「线路图车站」下拉里，也不进「按站名重建」的候选（`legend.json` 的 `disable` 可把误判的节点放回）。
图例照原样画在图上、不计入站数、不响应点击；批量标记用 `legend rect <x1> <y1> <x2> <y2>`（RMP 画布坐标）
或 `legend add/remove <id…>`。

```js
M.bindings();                 // { stn_xxx: { mtr, name, source } }
M.bindingOfMtr(mtrId);        // → { rmpKey, name } | null
M.bindingOfRmp(rmpKey);       // → { mtr, name } | null
M.bindStation(mtrId, rmpKey, name);   // 绑定；自动解除两侧旧绑定
M.unbindStation(mtrIdOrRmpKey);
M.bindingConflicts();         // 文件里多对一时被丢弃的条目（按 key 序保留第一个）
M.autoBindByName(true);       // 按站名重建（同名多站跳过；一条都对不上时不动现有绑定）
M.resetBindings();            // 丢掉本地改动，回到文件内容
M.exportBindings();           // 可直接覆盖 map/rmp/bindings.json 的对象
```

- 页面上的改动存在 `localStorage.rmp_station_bindings_v1`（`{ stations, removed }`），
  和文件合并时 `removed` 当作墓碑，避免「删掉的绑定被文件盖回来」。
- 导出后让服务器所有者把内容写回 `map/rmp/bindings.json` 即可长期生效；也可以直接用工具：
  `caihong-transit bind set <rmpKey> <mtrId> [名字]` / `bind unset <rmpKey|mtrId>` / `bind dedupe`。
- 站点抽屉里两边站名对不上时会标「名称不一致」——绑错节点基本一眼就能看出来。

### 在线玩家（`clients`）

数据来自官方的 `/mtr/api/map/clients?dimension=N`（与站点同源、无鉴权），页面默认 3 秒轮询一次；
标签页不可见时跳过，接口报错或返回空数组一律按「当前没有在线玩家」处理，不影响其它图层。

```js
M.players();        // → [{ id, name, x, y, z, routeId, stationId, line, station, riding }]
M.playersInfo();    // → { ok, error, at, count, poll, visible, follow }
M.refreshPlayers(); // 立刻拉一次（不等轮询）
M.showPlayers(false);      M.showPlayers(true);   // 显示 / 隐藏玩家层
M.setPlayerPoll(5000);     // 轮询间隔（ms，最小 1000）
M.focusPlayer(id, 4);      // 定位到玩家（可选缩放倍数）
M.followPlayer(id);        // 跟随；传 null 解除
M.following();             // → 正在跟随的玩家 id | null
M.openPlayer(id);          M.openPlayerList();
```

- `riding` 为 `null` 或 `{ routeId, line, from, to, groupKey }`，`line` 是线路显示名（如 `30路`），
  `from` / `to` 是两个端点的站名；在乘时地图上会把该区段加粗描出。
- 版式四个键：`playerR`（圆点半径，屏幕 px）、`playerHalo`（外圈倍数）、`playerFont`（名字字号）、`playerPoll`（轮询间隔）。
- 玩家名画在圆点**下方**、站名在圆点**上方**，避免两者互相压字；名字块底色读 `--halo`。
- 跟随只影响平移：拖动 / 滚轮 / `+−` / `Esc` 都会解除跟随（`S.follow` 置空）。

### 搜索与隐藏（站点什么时候还能被搜到）

线网图不画某个站，只剩两种原因，搜索行为按原因区分：

| 原因 | 能否搜到 | 打开时 |
| --- | --- | --- |
| 经过它的线路**种类**全部被关掉（右侧菜单的开关） | 可以 | 自动把相关种类重新打开，再打开站点面板；结果里标「种类已隐藏 · 打开后自动显示」 |
| 经过它的线路全部被铁路仪表板勾了「在线路图上隐藏」（`routes[].hidden`） | 不可以 | — |

两种混在一起时按「能否通过打开种类让它重新出现」判断：只要有一条线路不是被「线路图隐藏」的，就仍可搜到。
实现上直接调 `M.setTypeVisible(type, true)`，和手动点开关完全等效（会写 localStorage）。

### 车站优先级（缩放分级）

页面会自动给每个车站算一个权重，再按权重排名分 6 档（0~5，5 最高）。**权重按线路类型累加**，
每条经过该站的线路贡献自己类型的权重，另加「首末站加成」：

| 线路类型（MTR `type`） | 默认权重 |
| --- | --- |
| `train_high_speed` 高铁 / 铁路 | 1.00 |
| `train_normal` 普速铁路、地铁 | 0.86 |
| `train_light_rail` 轻铁 | 0.70 |
| `airplane_normal` 机场 | 0.45 |
| `bus_high_speed` / `bus_normal` / `bus_light_rail` 巴士 | 0.42 / 0.40 / 0.40 |
| `boat_high_speed` / `boat_normal` / `boat_light_rail` 船 | 0.32 / 0.30 / 0.30 |
| `cable_car_normal` 缆车 | 0.22 |
| 其它 / 未知 | `defaultWeight`（默认 0.30） |

`score = min(scoreCap, Σ 权重) + terminalBonus × 该站端点线路里最大的那个权重`，默认 `scoreCap = 2.0`、
`terminalBonus = 0.12`。

另外有**首末站保底**：如果某站是某条强模式线路（类型权重 ≥ `terminalFloorWeight`，默认 0.70，即铁路/高铁/地铁/轻铁）
的起点或终点，它的档位不低于 `terminalFloor`（默认 5）。原因是纯按排名切档时，首末站往往和一堆两线换乘站同分，
全览只放开 5 档就会把所有端点都挡在外面，整条线「有腰没头」。不想要这个行为就把 `terminalFloor` 设成 0。
也就是说：铁路枢纽 > 地铁换乘 > 单线地铁 > 轻铁/巴士 > 船/缆车，线路越多越靠前；
两条线都是铁路的站基本一定压过三条线都是巴士的站。

档位不按绝对分数切，而是按**权重排名**切（同分同档，数据规模变化不会整片挤在一档）：
前 8% 为 5 档、≤25% 为 4 档、≤50% 为 3 档、≤75% 为 2 档、其余 1 档。

### 可见性只有两档：全览 / 局部

不再按「当前缩放 / 适应窗口缩放」的比例分 5 档（旧的 `bands` 仍能读，但已不参与计算）。判据只有一个：
**整张线网能不能完整放进当前可见范围**（右侧抽屉占用不算可见宽度）。

| 档位 | 判据 | 表现 |
| --- | --- | --- |
| **全览** | 线网包围盒完全落在可见范围内 | 只显示优先级最高的那档车站（`overviewLevel`，默认 5），其余站压淡且不可点 |
| **局部** | 线网有一部分在可见范围外 | 视口内的车站全部可认，只实时计算 / 绘制视口里的元素（视口外的不生成 DOM） |

全览时仍然做同簇归并和站名防叠字；局部不再做任何「全量可见性计算」，因此放到多大都不会卡。

### 缩放范围与进入页面时的比例

- **最小缩放**：整张图刚好占屏幕高或宽的 `2/3`（`overviewOccupancy`，默认 `0.6667`）。此时必然是「全览」。
- **最大缩放**：精确上限 `maxZoom`（默认 6，含义是 1 个世界单位 = 6 像素），不再是以前写死的 8。
- **进入页面**：自动取「适中」比例 = 「整张图恰好铺满屏幕」的比例 × `defaultZoomFactor`（默认 1.6）。
  既不是贴边全览，也不是特写；点右上角 ⤢ 才是全览。
- 滚轮、双击、双指、+ / − 按钮、`fitRoute()`、`zoomTo()` 全部走同一套上下限，没有别处硬编码。

**同簇归并**：相距小于 `(r1 + r2) × clusterGap + 1.5 × sc` 的车站算「一簇」（`clusterGap` 默认 1.05）。
簇里档位最高的站出战，其余站让位；点在这些让位站附近会弹「此处 N 站」小列表，点列表项才开面板 ——
避免缩放小的时候手抖点歪。整簇都不够当前档位时，点它什么也不开（不会误开线路面板）。

**站名不叠字**：每个站名在站标四周 16 个候选位里按代价挑位置，选第一个与已放站名重叠比例
≤ `labelOverlap`（默认 0.06）的位置；所有候选都叠就干脆不画这个站名（留站标），
保证「有一片区域站很多时不至于糊成一团」。加到最大档（`minLevel = 0`）时不再放弃。

**手动钉档**：`priority.json` 的 `stationLevels` 写 `{ "车站 id 或站名": 0~5 }` 即可覆盖自动结果；
页面数据里给车站加 `priority: 0~5` 也会被采用（`stationLevels` 优先）。

`priority.json`（首启从 jar 释放到 `config/caihongcity-transit/map/priority.json`，改完刷新即生效，
删掉则用页面内置默认）支持这些键：

```jsonc
{
  "weights": { "train_high_speed": 1.0, "train_normal": 0.86 /* … */ },
  "defaultWeight": 0.30,
  "terminalBonus": 0.12,
  "terminalFloor": 5,            // 首末站保底档位（0 = 关闭）
  "terminalFloorWeight": 0.70,   // 只有权重 >= 该值的线路端点才享受保底
  "scoreCap": 2.0,
  "overviewLevel": 5,        // 全览时保留的最低档位（5 = 只显示最高档）
  "overviewOccupancy": 0.6667, // 最小缩放：整张图占屏幕高／宽的比例
  "maxZoom": 6,              // 最大缩放：1 世界单位 = 该像素数
  "defaultZoomFactor": 1.6,  // 进入页面时的缩放 = 全览比例 × 该值
  "bands": [[1.05, 5], [1.30, 4], [1.60, 3], [2.10, 2], [2.90, 1]],  // 旧字段，已不参与计算
  "labelOverlap": 0.06,          // 站名之间允许的最大重叠比例
  "clusterGap": 1.05,            // 同簇判定系数
  "hitPadding": { "5": 16, "4": 13, "3": 11 },   // 高档站的命中半径额外像素
  "stationLevels": { "蛋市北站": 5 },             // 手动钉档
  "layout": {                    // 版式（线宽 / 站径 / 字号 …）
    "lineWidth": 5.4, "hollowCore": 0.55, "parallelGap": 1.06,
    "stationR": 4.9, "stationStep": 1.55,
    "labelFont": 11.6, "labelGap": 5.4, "leaderMin": 1.9,
    "arrowScale": 1, "arrowStart": 26, "arrowGap": 88, "arrowMax": 24, "detourClear": 2.6,
    "playerR": 7.0, "playerHalo": 1.9, "playerFont": 11, "playerPoll": 3000   // 玩家层
  }
}
```

### 在自定义页面里接管这些行为（`window.CaihongMap`）

页面把最近加的所有能力都暴露在 `window.CaihongMap` 上，自建页面可以直接调用（`version` 为 `'2'`）：

```js
const M = window.CaihongMap;

// 数据
M.data(); M.stations(); M.routes(); M.station(id);
//  → stations() 每项含 { id, name, x, z, lines, level, score, visible }

// 优先级：读 / 改
M.priorities(); M.priority(id);
M.weights(); M.setWeights({ train_normal: 0.9, bus_normal: 0.5 });
M.setDefaultWeight(0.3); M.setTerminalBonus(0.12); M.setScoreCap(2);
M.setTerminalFloor(5, 0.70);   // 首末站保底档位 / 触发保底的最小线路权重
M.bands(); M.setBands([[1.0, 5], [1.3, 4], [1.6, 3], [2.1, 2], [2.9, 1]]);
M.setStationLevel('7B3669B188334EC6', 5); M.clearStationLevels();
M.config(); M.setConfig({ /* 与 priority.json 同构 */ });

// 视图 / 缩放（自定义页面接管缩放时只用这几个，不用自己算上下限）
M.zoom(); M.zoomRatio(); M.zoomLimits();          // 当前缩放 / 相对比例 / {min, fit, max}
M.setZoom(k, x, z); M.zoomBy(1.25);               // 以世界坐标 (x,z) 为锚点缩放
M.panTo(x, z); M.fitAll(); M.resetView();         // 平移 / 全览 / 回到适中的默认比例
M.viewport();                                     // { mode, k, world:{x0,z0,x1,z1}, screen:{w,h} }
M.view(); M.setView('rmp' | 'mtr' | 'auto');      // 线网 / 线路图 / 自动
M.dimension(i); M.dimensions(); M.reload();       // 维度切换 / 维度列表 / 重新拉数据

// 可见性（两档）
M.visibilityMode();          // 'overview' | 'local'
M.isOverview(); M.minLevel();
M.visibleStations();         // 全览＝最高档站；局部＝视口内的站
M.suppressedStations(); M.clusters();   // clusters 形如 { 出战站id: [该簇所有站id] }
M.overviewLevel(); M.setOverviewLevel(4);
M.setOverviewOccupancy(0.6667); M.setMaxZoom(6); M.setDefaultZoomFactor(1.6);

// 玩家层
M.players(); M.playersInfo(); M.refreshPlayers(); M.showPlayers(true);
M.focusPlayer(id, zoom); M.followPlayer(id); M.following(); M.setPlayerPoll(3000);

// 版式（线宽、站径、字号、并排间距、引线阈值…）
M.layout.get(); M.layout.defaults(); M.layout.set({ lineWidth: 6 }); M.layout.reset();

// 站名与命中区
M.setLabelOverlap(0.06); M.setClusterGap(1.05); M.setHitPadding({ 5: 18, 4: 14 });

// 交互 / 渲染
M.hitTest(clientX, clientY);      // → { id, level, visible, distance } | null
M.openStation(id); M.openRoute(id);
M.zoomTo(2.4, x, z);              // 以世界坐标 (x,z) 为中心放大到 2.4 倍
M.rerender();

// 事件：'render'（每次重绘，带 { minLevel, hot }）、'priority'（优先级重算后）
const off = M.on('render', p => console.log(p.minLevel, p.hot));
```

想彻底换一套调度逻辑也行：`M.on('render', …)` 里自己决定给哪些站加类名，
或者直接用 `M.config().stationLevels` + `M.setBands()` 做纯配置化的方案。

### 渲染范围与手势

- 渲染器画的是**整张 RMP**：车站、虚拟节点（只当折线拐点，本身不可见）、文本、线名号牌、填充块、图片、图例。
- 线段按每条边自己的类型走：`diagonal`（**先沿主轴直行、再 45° 斜切**，也就是 RMP 的「135° 折线」，
  `startFrom='to'` 会翻转端点并对调偏移）、`perpendicular`（法向偏移 + 两段，`startFrom` 决定先横还是先竖），
  `simple` / `move` / `fluid` / `shinkansen`（有 `controlPoints` 就画贝塞尔，否则直连）。
  所有拐角都用 `roundCornerFactor` 做三次贝塞尔圆角。
  因此「两个站之间看着没连线」通常不是渲染器漏了，而是它们本来就不直连、中间隔着虚拟节点。
- 站名位置读站点样式自己的 `nameOffsetX/nameOffsetY`（`top` / `bottom` / `middle` × `left` / `middle` / `right`），
  有 `preciseNameOffsets` 时以它为准；图例样例的站名也照同一套度量画，字偏小是 RMP 原生比例（13.13 × 0.57915）。
- 缩放：`+` / `−` / 适应窗口，滚轮、触控板、**双指捏合**都支持；单指拖拽平移。
  iOS / iPadOS 上另外拦掉了 Safari 的页面级捏合与双击放大，手势只作用在画布内。
- 深浅色、选中态、字号、线条粗细全部读页面 CSS 变量，想改配色改变量即可。

样式的两条口子都在页面里，不用改 `render.js`：

- 菜单 →「车站样式（标准线路图）」：选主方案（19 个受支持样式之一）；
- 菜单 →「只用副方案渲染」：全部站标走通用站形（默认胶囊），适合样式元素缺失的自建体系。

想改**窗口与弹窗的风格**（不是线路图本身），直接改页面 CSS 变量与 `.drawer` 规则；
线路图里的颜色、字号、选中态也都读这些变量，所以改一处两边一起变。

## 常见问题

| 现象 | 原因 |
| --- | --- |
| 改了没变化 | 浏览器缓存：硬刷新（Ctrl/Cmd + Shift + R）或给请求加 `?v=时间戳` |
| 放了自己的 `index.html`，`theme.css` 不生效 | 整页接管后官方页不再渲染，注入逻辑也一并跳过 |
| 官方页一直转圈 | 浏览器没有 WebGL（`canvas.getContext('webgl') === null`）。云主机默认如此，需要在本机 GPU 环境打开 |
| `assets/` 下的图片 404 | 路径要写成 `/caihong/assets/<相对路径>`；符号链接指向目录外的会被拒绝 |
| 改了 `examples/index.html` 没变 | 那是 jar 内的默认模板，运行中的服务器读的是 `config/.../map/` 下的副本 |
| 顶栏没有「线路图」切换 | 还没导入 RMP：`/caihongtransit import-rmp <存档.json>`，然后硬刷新 |
| 站名离自己的车站太远、像浮着 | 旧版排不下会向下错行；新版只在站标四周 8 个就近位置选，并给偏远的名字补细引线。仍异常就硬刷新页面 |
| 游戏线网里两站之间出现两条平行线 | 同一区间跑了两条颜色不同的线路（共线/并行），并排画是刻意为之；同色会合并成一条 |
| 游戏线网某区间两侧颜色左右互换 | 旧版按线路顺序排；现在按色值排序，同一区间永远同一侧。仍异常就硬刷新页面 |
| 线路图底部多出一排孤立小站 | 那是 RMP 画布里的图例样例；新版本导入时会剔除并在控制台列出名字，老 `network.json` 重新导入一次即可 |
