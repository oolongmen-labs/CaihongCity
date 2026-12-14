# RMP 线路图导入 · 设计说明

> 目标：把 [railmapgen.org/?app=rmp](https://railmapgen.org/?app=rmp) 导出的 RMP 存档（JSON）
> 自行渲染成二维线路图，并与游戏内 MTR 车站建立**车站级**绑定，作为「彩虹市：地图」
> 内置页面的第二种视图。
>
> 本文只写「为什么这样做」与「契约是什么」。实现进度见文末「分期」。

---

## 0. 关键事实（来自 RMP 源码与样例存档）

RMP 存档是 graphology JSON，顶层：

```json
{ "version": 26, "svgViewBoxZoom": 1, "svgViewBoxMin": {"x":0,"y":0},
  "graph": { "attributes": {}, "nodes": [], "edges": [] } }
```

- **车站节点**：`node.attributes.type` 是样式 id，`node.attributes[type]`
  是一个对象且其中 `names` 为数组（`[本地语, 英文]`）。
  → **判车站只认 `names` 是数组**，不能看 `type` 前缀：
  `virtual` / `text` / `i18n-text` / `facilities` / `*-badge` / `image` / `fill` / `master` 都不是车站。
- **线（边）**：`edge.attributes.type` 是路径算法，`edge.attributes.style` 是描边样式，
  颜色在 `attributes[style].color = [城市, 线路代码, 填充色, 文字色]`。
- **导出行为**：导出时 viewBox 重置为内容包围盒，并移除画布 transform，
  所以 JSON 里的 `x/y` 就是 SVG 用户坐标，无需再换算。
- RMP 有 **45 种车站样式 / 7 种路径算法 / 30+ 杂项节点**。
- **RMP 没有「深圳」车站样式**，只有 `shenzhen-metro-num-line-badge`（线路号牌）。
  深圳只能自建 glyph，或落副方案。

### 7 种路径算法参数

| type | 参数 |
| --- | --- |
| `simple` | `offset` |
| `diagonal` / `perpendicular` | `startFrom`, `offsetFrom`, `offsetTo`, `roundCornerFactor` |
| `ro-perp` | 同上 + 角度 |
| `ray-guided` | `startAngle`, `endAngle`, `offsetFrom`, `offsetTo`, `roundCornerFactor` |
| `bezier` | `along`, `normal`, `sourceOffset?`, `targetOffset?` |
| `freeform` | `points[]`, `widthStops[]`, `smoothing`, `startCap`, `endCap`, `arrow?` |

---

## 1. 总体结构

```
                ┌─────────────────────────────┐
   RMP JSON ──▶ │ import-rmp（工具）           │ ──▶ map/rmp/network.json
                └─────────────────────────────┘
                ┌─────────────────────────────┐
   人工/批量 ──▶ │ bind（工具工作台）           │ ──▶ map/rmp/bindings.json
                └─────────────────────────────┘

   浏览器 ──▶ 内置页面 ──▶ render.js ──▶ SVG
                          ↑
            网络图/绑定/样式全部由 8888 的 /caihong/rmp/* 只读提供
```

**硬约束：网页只读，写盘全部走工具。** 这样 8888 对外暴露也无法被改配置。

**硬约束：两种视图共用一个站点面板。** 面板的全部视觉参数来自同一套 CSS 变量与同一个模板，
模式差异只体现在「能不能拿到游戏数据」和小字文案上（见 §4）。

---

## 2. 配置面（服主能改什么）

| # | 项 | 位置 | 写入方 | 非法/缺失时 |
|---|---|---|---|---|
| 1 | 页面文件 | `map/index.html`、`map/assets/*` | 服主 / `import-page` | 回落内置页 + WARN |
| 2 | 自动线网图样式 | `map/auto/style.json` + `theme/tokens.css` | 服主 / 工具 | 逐字段回落，不整份丢弃 |
| 3 | 标准线路图 JSON | `map/rmp/network.json` | `import-rmp` | 校验失败→不注册，页面提示 |
| 4 | 车站样式列表 | `map/rmp/styles/index.json` | 服主 / `style add` | 未知 id 从注册表剔除 |
| 5 | 车站样式本体 | `map/rmp/styles/<id>.json` + `glyphs/<id>.svg` | 服主手写 | 缺 glyph → 落副方案 |
| 6 | 两图绑定关系 | `map/rmp/bindings.json` | 工具 / 手编 | 冲突标 `conflict`，不自动裁决 |
| 7 | 默认车站样式 | `config.json` → `rmp.default_style` / `rmp.default_fallback` | 服主 | 不在注册表 → `generic-capsule` |
| 8 | 线路图端口 | **只读**，继承 MTR `config/mtr.json` 的 web 端口 | 不可改 | — |
| 9 | 工具端口 | `config.json` → `tool.port` / `tool.allow_lan` | 服主 | 占用→+1 顺延；`allow_lan` 非 true 强制 loopback |

统一原则：**任何一项坏掉都只降级不崩页**，且 `doctor` 一条命令列出全部坏项。

### 目录布局

```
config/caihongcity-map/
├── config.json                    # 默认页、默认样式、端口、降级是否静默
├── map/
│   ├── index.html                 # ① 整页替换（可选）
│   ├── assets/
│   ├── theme/
│   │   ├── tokens.css             # ② 视觉令牌 --ch-*
│   │   └── theme.js               # ④ 代码钩子
│   ├── auto/style.json            # ② 自动线网图专用样式
│   └── rmp/
│       ├── index.json             # ③ 线路图注册表
│       ├── network.json           # ③ 归一化后的图数据
│       ├── bindings.json          # ⑥ 绑定
│       └── styles/
│           ├── index.json         # ④ 样式注册表
│           ├── shmetro-int.json   # ⑤ 单样式
│           └── glyphs/*.svg       # ⑤ 字形
└── tools/                         # 已废弃：旧版本释放过子程序，可直接删
```

---

## 3. 样式体系：主方案 / 副方案 / 兜底

支持范围（7 个体系 → 16 个 style id）：

| 体系 | RMP `type` | 渲染消费的字段 | 缺失时 |
| --- | --- | --- | --- |
| 上海 | `shmetro-basic`、`shmetro-basic-2020`、`shmetro-int`、`shmetro-osysi`、`shanghai-sub-rwy` | `names`；int 类另需 `transfer`（或 `width/height`）、`rotate` | `transfer` 先推导，推不出→副方案 |
| 北京 | `bjsubway-basic`、`bjsubway-int` | `names`；int 需 `transfer` | 同上 |
| 广州 | `gzmtr-basic`、`gzmtr-int`、`gzmtr-int-2024` | `names`；2024 需 `transfer`，`secondaryNames` 可选 | 缺 secondary 只画主名 |
| 香港 | `mtr` | `names` + `transfer` + `rotate` | `transfer` 推导 |
| 重庆 | `chongqingrt-basic`、`chongqingrt-int`、`-basic-2021`、`-int-2021` | `names`；int 需 `transfer`、`textDistance`（有默认） | 同上 |
| JR | `jr-east-basic`、`jr-east-imp` | `names`；imp 需 `transfer`/重要站标记 | 降级到 `jr-east-basic` |
| 深圳 | **无原生** | — | 自建 `shenzhen-basic` / `shenzhen-int`；没放 glyph 则副方案 |

**`transfer` 可推导**：等于该站相邻边里 **distinct color 键数量**（剔除 `*-virtual-int` 虚拟换乘边）。

降级链：

```
JSON 自带 → 图结构推导（transfer / 换乘尺寸） → 样式默认值 → 副方案 → 通用兜底
```

三档：

- `primary`：用户选的体系（`shanghai` / `beijing` / `guangzhou` / `hongkong` / `chongqing` / `jr` / `shenzhen`）
- `fallback`：元素需求最少，只有三种
  - `generic-dot`：只要 `names` + `(x,y)`
  - `generic-capsule`：`names` + 推导 `transfer`（**默认**）
  - `generic-ring`
- `generic`：等同 `generic-dot`，永不失败

页面内选择（观看偏好，不写盘）：

```
优先级：URL 参数 > localStorage > 服务端 render.json 默认值
?style=shanghai,gzmtr&fallback=generic-capsule&onlyFallback=1
```

`只使用副方案渲染` 为独立开关。降级默认**静默 + 角落计数**（`3 站已降级`）。

---

## 4. 站点面板：四组合语义（强契约）

两种视图**共用一个面板**：同模板、同分节顺序、同 CSS 变量。
差异只有两处：**主体外观**（图本身）与**窗口里的小字**。

| 模式 | 绑定 | 主标题 | 小字 | 面板内容 |
| --- | --- | --- | --- | --- |
| 自动 | 已绑定·同名 | 游戏站名 | **不显示** | 完整 |
| 自动 | 已绑定·异名 | 游戏站名 | 线路图站名 | 完整 |
| 自动 | **未绑定** | 游戏站名 | **线路图上没有此站点** | **完整，一节不少** |
| 标准 | 已绑定·同名 | 线路图站名 | **不显示** | 完整 |
| 标准 | 已绑定·异名 | 线路图站名 | 游戏站名 | 完整 |
| 标准 | **未绑定** | 线路图站名 | **本站未开通** | **只有站名**，其余分节整段隐藏 |
| 任一种 | `orphan`（绑定存在但游戏站已删） | 线路图站名 | **绑定的游戏站点已不存在** | 只有站名 |

三条派生规则：

1. **能不能展开，取决于「能不能拿到游戏数据」**，与模式无关。
2. **小字是单槽位**，优先级：对侧站名（归一化后不同才显示） > 状态提示 > 空。互斥。
3. **结构不变，只有数据源变**。

| 分节 | 自动视图来源 | 标准视图来源 |
| --- | --- | --- |
| 头部（站名 + 小字） | MTR API | RMP JSON + 绑定 |
| 线路徽标行 | MTR `routes[]` 名与色 | RMP 边 `color[1]` 线号 + 游戏线名 |
| 坐标 / 票价区 | MTR | MTR（未绑定则隐藏） |
| 经过线路 | MTR | RMP 线号 ∪ MTR 线名 |
| 实时到站 | `POST /mtr/api/map/arrivals` | 同 |
| 操作按钮 | 同 | 同 |

实现上只有一个纯函数，渲染层不认识「模式」：

```js
resolveStationVM(mode, stationKey) → {
  title, subtitle, subtitleKind: 'counterpart' | 'note' | 'none',
  sections: [ {id, items[]} ],
  actions: [...]
}
```

### 名称归一化

小写、去首尾空格、去所有空白、去结尾「站」/「station」，然后**中英双比**：
任一组相同即视作相同，折叠小字。

---

## 5. 绑定模型

`bindings.json`，schema 1：

```json
{
  "schema": 1,
  "network": "network.json",
  "updatedAt": "2026-12-04T12:00:00Z",
  "stations": {
    "node:a1b2": {
      "mtr": "00000000-0000-0000-0000-000000000000",
      "name": "曹访|Caofang",
      "source": "manual",
      "locked": false,
      "updatedAt": "2026-12-04T12:00:00Z"
    }
  }
}
```

- **唯一权威是车站级**：`rmpNodeKey → MTR stationId`。线不存绑定。
- **整线批量绑定 = 批量写站**，最终仍逐站落库，因此不存在「线绑定 vs 站绑定」冲突。
- 灰化是**派生**：边的状态由两端站状态算出
  （`normal` / `partial` / `dark` / `warn`），连续段合并，不写盘。
- 冲突只有一种：同一 `rmpNodeKey` 被两次赋了不同 id → `conflict`，**不自动裁决**。

### 批量绑定算法（五步）

1. 按 `color` 键切子图（剔除 `*-virtual-int`）
2. 从端点出发走线性段；环线取字典序最小站切环；分叉 `degree ≥ 3` 拆支线，主干取最长
3. 用户为每个分支指定对应的 MTR route
4. Needleman–Wunsch / LCS 序列对齐（阈值 0.85、gap -0.6、正反各跑、offset ±3 搜索）
5. 只写 `source=batch && locked=false` 的条目，报告 `bound / skipped / conflict / rmp_only / mtr_only`

---

## 6. 独立工具

### 6.1 打包形态（**不新建 Gradle 模块**）

代码在 `caihongcity-map/src/tool/java`，**只有一个产物**：`caihongcity-map-<ver>.jar`。

| 入口 | 说明 |
| --- | --- |
| 服务器控制台 `/caihongtransit ...` | 直接调 `ToolCli`，和离线是同一份类 |
| `java -jar mods/caihongcity-map-<ver>.jar ...` | jar 的 `Main-Class` 就是 `ToolCli`，离线可用 |

不再有 `toolJar` 任务、不再往 `config/.../tools/` 释放子程序（2026-12-05 合并）。
零外部依赖（自带极简 JSON 解析），所以整包一个类加载器就能跑。

### 6.2 启动方式

```
# 服务器控制台（推荐，天然满足「只有服主能操作」）
/caihongtransit help
/caihongtransit doctor
/caihongtransit import-page <文件>
/caihongtransit import-rmp <文件> [--id <名字>] [--force]
/caihongtransit tool            # 起绑定工作台（8899，IP 白名单）
/caihongtransit tool allow      # 把执行者 IP 加入白名单（7 天）

# 离线（同一个 jar，不需要额外程序）
java -jar mods/caihongcity-map-<ver>.jar --game-dir /srv/mc doctor
java -jar mods/caihongcity-map-<ver>.jar --game-dir /srv/mc import-rmp egg.json --id egg-city
```

### 6.3 工作台安全

- 固定绑 `0.0.0.0`，端口读 `config/caihongcity-map/config.json` 的 `tool.port`（默认 8899），被占用直接报错
- 访问控制改为 **客户端 IP 白名单**：本机（回环）始终放行，其余 IP 由玩家在游戏内执行
  `/caihongmap tool allow` 授权，固定 7 天；记录在 `config/caihongcity-map/tool-access.json`
- 不再有一次性 token / 登录 / 会话 cookie；网页也不能编辑任何文件
- 无桌面环境只起 HTTP，不尝试打开浏览器

---

## 7. 可自定义四层

| 层 | 载体 | 能改什么 |
| --- | --- | --- |
| **L1 数据** | `rmp/render.json`、`rmp/styles/*`、`rmp/glyphs/*.svg`、`rmp/bindings.json` | 线宽、灰化、字号、站标形状与颜色、整站替换为自定义 SVG |
| **L2 令牌** | `theme/tokens.css`（`--ch-*`） | 颜色、圆角、阴影、间距、字号、动效、面板宽度、抽屉曲线 |
| **L3 结构** | `map/index.html` 整页替换 + `ui.json` | 面板顺序、按钮显隐、默认开关、文案 |
| **L4 代码** | `theme.js` | `CaihongTransit.on('station:open' / 'route:select' / 'layer:change', cb)` |

令牌示例：

```css
:root {
  --ch-bg: #fff;            --ch-grid: #eef1f5;
  --ch-panel-bg: #fff;      --ch-panel-shadow: 0 8px 24px rgba(0,0,0,.12);
  --ch-accent: #1677ff;     --ch-text: #1f2328;   --ch-text-dim: #6b7280;
  --ch-subtitle: #6b7280;   /* 小字单独一档，保证对比度 */
  --ch-station-r: 4.5;      --ch-label-size: 11px;
  --ch-drawer-w: 390px;     --ch-ease: cubic-bezier(.2,.8,.2,1);
  --ch-dialog-radius: 12px; --ch-backdrop: rgba(0,0,0,.32);
}
```

---

## 8. 边界情况清单

**样式与降级**

1. `type` 不在 16 个支持列表里 → 同体系近似 → 副方案 → 通用
2. int 类无 `transfer` 且无任何边 → 推不出 → 副方案
3. 推导 `transfer = 0`（孤立站）→ 按 1 画
4. 推导 `transfer = 7` → 尺寸 clamp，避免盖住半张图
5. 开「只用副方案」→ 忽略所有 type，但**换乘站仍保留双色描边**
6. 深圳样式缺 glyph → 自动落 `generic-capsule`
7. `jr-east-imp` 降级到 `jr-east-basic` → 提示「重要站标记不可用」（可关）
8. 同图混用多体系 → `自动` 原样保留，选体系后统一改写
9. 副方案不支持旋转 → 强制 `rotate = 0` 并提示

**绑定与点击**

10. RMP 未绑定站：标准视图「只有站名 + 本站未开通」；不参与换乘计算
11. 自动视图未绑定站：面板完整 + 「线路图上没有此站点」
12. `orphan`：绑定存在但游戏站已删 → 第三种小字，不参与换乘
13. 游戏站改名 → 正常显示，改名只影响副标题
14. RMP 站只有英文名 → 主标题用可用语言 + 提示「无中文名」，不做机器翻译
15. 名称仅大小写/全半角差异 → 归一化后视作相同，折叠小字
16. 多对一（两个 RMP 节点绑同一游戏站）→ 自动视图取 `primary` 节点
17. 未绑定站被批量绑上 → 面板就地由「只有站名」变为完整，保留滚动位置
18. 面板高度骤降 → 设 `min-height`，切换不跳版
19. 超长站名 → 单行省略 + 悬浮全文，不换行撑高

**工具与安全**

20. 工作台 token 过期 → 提示回控制台重取
21. 端口被占用 → 自动 +1 至 8909
22. 导入目标已存在 → 默认拒绝，`--force` 才覆盖，覆盖前备份
23. `version` 高于当前支持 → 只读已知字段，未知忽略，报告「可能不完整」
24. 路径含中文/空格（Windows）→ 全程 `Path`
25. 服务端运行中改文件 → 页面每次请求读盘，刷新即生效
26. 工具与服务端同时写 → 写前比对 mtime，冲突则拒绝并提示重试
27. token 泄露 → 30 分钟窗口 + 单次启动有效

**自定义**

28. `tokens.css` 语法坏了 → 坏规则整体忽略，页面不崩
29. `glyphs/*.svg` 占位符缺失 → 渲染空，日志 WARN 一次
30. 换整页后仍想用内置渲染器 → `render.js` 提供 UMD，可直接 `<script src="/caihong/rmp/render.js">`
31. `ui.json` 引用不存在的面板 id → 跳过，不报错

---

## 9. 分期

| 期 | 内容 | 状态 |
| --- | --- | --- |
| **T0** | 工具骨架：`doctor` / `import-page` / `import-rmp`、配置项、控制台命令、独立 jar | 本次完成 |
| **T1** | 渲染器 R0（通用站标 + 直线 + 文字）+ 主页面接入 | 待做 |
| **T2** | 7 路径 + 16 站标 + 主/副方案 + 降级链 | 待做 |
| **T3a** | 绑定工作台（手动 + 整线批量 + `--mock messy` 夹具） | 待做 |
| **T3b** | 单面板 `resolveStationVM` + 四组合语义 + 小字优先级 | 待做 |
| **T4** | 灰化 + 站名双层显示 + 列车/玩家投影 | 待做 |
| **T5** | `tokens.css` 全量变量 + `render.js` 外供 + 文档 | 待做 |

---

## 10. 测试协议

1. 用固定种子生成「故意混乱」的绑定夹具（未绑定 1/3、多对一、orphan、同名、仅英文名、环线、支线、度 ≥5 枢纽、跨体系混用）
2. 取 6 张截图：自动视图已绑定异名 / 自动视图未绑定 / 标准视图已绑定异名 / 标准视图未绑定 / 混体系降级计数 / 深色模式
3. 逐项对照本文件 §8 打勾
4. 再拿真实作品跑一遍，确认没有只在合成数据上才成立的行为

---

## 11. 实施记录（T0 / T1 / T2）

### 11.1 已落地

| 项 | 实现 | 位置 |
| --- | --- | --- |
| RMP 解析 | `version` / `nodes` / `edges` / `style` 归一化；判站只认 `attributes[type].names` | `ImportRmp.java` |
| 装饰排除 | `*-badge` / `text` / `i18n-text` / `facilities` / `image` / `fill` / `master` / `virtual` / `*-text` | `isDecorationType()` |
| 图例剔除 | 只与 `misc_node_*`（装饰/虚拟端点）相连、没有站间边的节点视为图例样例，剔除并点名 | `ImportRmp.java`（本轮新增） |
| 画布 | 只按真实车站坐标 +60 内边距，不再用 RMP 的 `svgViewBox`（含大量空白） | 同上 |
| 渲染 | `window.CaihongRmp.create({svg,onStation})`，自带拖拽/缩放/适应/选中 | `map/rmp/render.js` |
| 降级链 | `onlyFallback` → 体系不匹配 → 换乘站缺 `transfer` → 副方案 | `resolveStyle()` |
| 视图切换 | 顶栏 `.seg`，`network.json` 不存在时整块隐藏 | `examples/index.html` |
| 站点面板 | 与自动视图**同一个抽屉**：主标题=线路图站名，小字=游戏站名（归一化相同则折叠）/「本站未开通」 | `openRmpStation()` |
| 资源路由 | `/caihong/rmp/*`（只读）与 `/caihong/theme/*` 放行 | `ThemeAssetServlet.isAllowed()` |
| 首启释放 | `render.js` 复制到 `map/rmp/render.js`，已存在不覆盖 | `ThemeFiles.ensureDirectory()` |

### 11.2 关于「7 种路径」

真实作品（彩虹市 20261127）里 140 条边只有 `diagonal`（136）与 `perpendicular`（4）两种。
早期实现把边一律拉成两端直连，这在**两端都是车站**时像素级正确，但只要中间隔了虚拟节点就会出错
（见 §11.6）。现在按类型绘制：`diagonal` 直连并应用 `offsetFrom/offsetTo` 法向偏移；
`perpendicular` 走 L 形并可倒圆角；`simple` / `move` / `fluid` / `shinkansen` 有 `controlPoints` 时补贝塞尔，
否则退化为直线。真实数据里暂未出现曲线段，代码路径已就绪。

### 11.3 真实作品实测（2026-12-04）

- 导入：`/caihongtransit import-rmp chc.json --force` → **103 站 / 140 条线 / 画布 2120×2120**
  （116 个带名节点中有 13 个是图例样例，已剔除并点名；`foshan-metro-basic`×2 走副方案）
- 故意混乱绑定：69 已绑定 / 34 未绑定、多处多对一、11 个「同名折叠」示例 → `doctor` 结论「可用（有警告）」
- 页面：`?view=rmp` 直接进线路图；切换双向正常；点未绑定站 → 小字「本站未开通」且无线路区；
  点同名站 → 小字为空；点异名站 → 小字为游戏站名；「在游戏线网中查看」跳转正常

### 11.4 仍未做

- T3a 绑定工作台 UI（现在只有 `doctor` 校验与手改 `bindings.json`）
- 自动线网图视图里对已绑定站的「线路图站名」小字（当前只有标准视图反查游戏名）
- 双列站名（真实数据暂未出现）


### 11.5 图例元素（2026-12-04 追加）

RMP 作品常在画布角落画图例（样例站标 + 文字），这些节点同样带 `names`，会被判成车站。处理方式：

| 来源 | 判定 | 存放 |
| --- | --- | --- |
| 导入时自动 | 不与任何车站相连（所有相邻边都指向 `misc_node_*` 装饰/虚拟端点） | `network.json` 里该站 `legend: true` |
| 事后手动 | `legend add` / `legend rect`（矩形框选） | `map/rmp/legend.json` 的 `keys` |
| 取消自动 | `legend remove` 一个自动标记的节点 | `legend.json` 的 `disable`（重新导入不回弹） |

渲染与交互契约：

- 画在独立的 `#rmpLegendLayer`，整层 `pointer-events:none`，没有热区、不触发站点面板；
- 不进入 `stats.stations` / `unbound` / `bound`，单独计数 `stats.legend`，左下图例显示「N 图例」；
- 不参与绑定：`binding(key)` 对图例恒返回 `null`，即使 `bindings.json` 里误留了记录也被忽略（`doctor` 会警告）；
- **参与画布计算**：图例是作品的一部分，bounds 含图例，避免被裁到可视区外。

### 11.6 全元素渲染与「星辰—南星区间消失」（2026-12-05）

**现象**：标准线路图上星辰（`stn_0G-Sm00KvW`，-50,835）与南星（`stn_0uNWgWcWhz`，0,925）之间没有线。

**根因**：两者之间**没有直连边**。真实路径是 `星辰 → misc_node_LQOVjH44MR（虚拟节点，-25,880）→ 南星`，
两条 `single-color #c8f030` 的 `diagonal` 边。旧渲染器 `paint()` 里有一句
`if (!byKey[e.from] || !byKey[e.to]) return;`，`byKey` 只装了车站，于是所有端点带虚拟节点的边被整段丢弃，
折线的两半都消失 —— 看起来就像「区间没了」。同类问题会命中全部 30 个虚拟节点附近的边。

**改法**（两处）：

1. `ImportRmp` 不再只导出车站：`network.json` 新增 `nodes`（全部 174 个节点，字段 `key/x/y/type/visible/zIndex/style[/names/station/legend]`），
   `edges` 增加 `type`（`diagonal` / `perpendicular` / …）、`params`（该类型的几何参数）、`visible`、`zIndex`、`parallelIndex`；
   `stations` 保持原样（车站语义不变，绑定与站数统计仍只看它）。图例标记同时写进 `nodes`。
2. `render.js` 重写 `paint()`：先画线（端点查 `nodes`，按类型生成 `d`），再画装饰节点
   （`text` → `<text>` 含 `fontSize/textAnchor/dominantBaseline/rotate/bold`；`*-badge` → 胶囊号牌；
   `fill` / `image` 按宽高画），最后画车站与标签。虚拟节点只当几何拐点，不画图形。

**顺带修的两个坐标问题**：

- 缩放锚点：`translate(tx,ty) scale(k)` 下屏幕坐标 `s = tx + k·c`，锚点必须换回内容坐标再求 `tx/ty`，
  旧代码把 viewBox 坐标当内容坐标用，缩放会漂移；`focusKey` 同理（现在 `tx = 中心 - k·x`）。
- 图例去重：图例样例的站名文字由 RMP 自己的 `text` 节点提供，渲染器不再补一遍，避免与「34号线（丽湾快线）」重叠。

**手势**：两种视图都用 Pointer Events 做单指平移 + 双指捏合（锚点取两指中点，同时支持捏合时平移），
滚轮/触控板按锚点缩放；`touch-action:none` 覆盖到 `#map` 与 `#rmpStage svg`，并拦掉 Safari 的
`gesturestart/gesturechange/gestureend` 与双击放大。捏合结束后不会误触发站点面板（`pinched` 标记）。

**实测**（2026-12-05）：`nodes 174 / stations 116 / edges 140`，140 条边全部进 DOM，
星辰—南星经虚拟节点的两段都在（`M-50,835L-25,880` 与 `M-25,880L0,925`）；104 站 / 140 线 / 69 已绑定 / 35 未绑定 /
1 降级 / 12 图例；`focusKey` 居中正确；双指捏合 1.6×、滚轮缩放、单指拖拽均正常，捏合后不弹抽屉。

### 11.7 折线、图例站名与自动线网的合并/并排（2026-12-05 第二轮）

**1. 135° 折线（`diagonal`）**

用户反馈「135 度折线绘制不当」。真实原因：`diagonal` 不是两点直连，RMP 的语义是
「**先沿主轴直行、再 45° 斜切到终点**」，即一条 Z 形折线，拐角再做圆角。参考实现
`src/components/svgs/lines/paths/diagonal.tsx` 的 `generateDiagonalPath`：

- `startFrom === 'to'` → 翻转两端，同时把 `offsetFrom/offsetTo` 对调；
- `|dx| >= |dy|` 先横走：`xMid = x2b + |y2b - y1b| * (x2b - x1b > 0 ? -1 : 1)`，否则先竖走；
- `offset1` 沿首段法向平移起点，`offset2` 按 `√2/2` 分解到斜段法向（斜段法向长度归一化后不同）；
- 最后 `makeSharpTurnPath` 串成 `M…L…L…`，再 `roundPathCorners(radius)`。

`roundPathCorners`（`src/util/pathRounding.js`）的做法：每个拐点取 `min(radius, 前后段长)` 为半径，
在拐点两侧各退 `r` 得到两个端点，用**两段对称三次贝塞尔**（控制点放在「端点—拐点」弦的中点）近似圆弧。
`render.js` 里对应 `roundedPath(points, radius)`，`radius` 取边参数 `roundCornerFactor`（本作品 18.33 / 20）。

`perpendicular` 同理不是直角两段，而是「法向偏移 + 两段」：
`startFrom === 'from'` 时点序为 `(x1, y1+offsetFrom) → (x2+offsetTo, y1+offsetFrom) → (x2, y2)`；
`'to'` 时为 `(x1+offsetTo, y1) → (x1+offsetTo, y2+offsetFrom) → (x2, y2)`。

**2. 图例站名位置**

上一版把图例样例的站名硬编码在站点右侧 `+18/+5`，与号牌/行名必然打架；再上一版干脆不画。
正确做法是把 RMP 的站点拿回它自己的坐标体系：`gzmtr-basic` 整组 `scale(0.57915)`，
`NAME_DY.top = {namesPos:1, polarity:-1}`、`textYConst = 10`、zh 字号 13.13 / en 6.56、`textXConst = 15`。
换算到画布单位：

| `nameOffsetY` | 基线偏移 | 说明 |
| --- | --- | --- |
| `top` | ≈ -9.6 | 站名落在站标正上方，紧贴圆圈 |
| `bottom` | ≈ +13.4 | 落在正下方 |
| `middle` | ≈ +3 | 垂直居中，左右时用 |

`left` / `right` 时 `dx = ∓8.7`（`text-anchor: end/start`）。字号按 13.13 × 0.57915 ≈ 7.6 取 9（图例是小字号样例，
用 15px 会把上一行压住）。若该样式带 `preciseNameOffsets`（`{x,y,anchor}`），直接把站点坐标当锚点加偏移。

**3. 自动线网图的线段合并与并排**

`index.html` 的 `renderLines(sc)` 重写为「无向站对 → 颜色」两层分组：

- 站对键 `min(id)|max(id)`，先按几何顺序（先 x 后 y）把端点规范化，保证同一条走廊每段的法向一致——
  否则并排线在拐角处会左右翻面，出现「错位条纹」；
- 组内按颜色 `hex(r.color)` 再分组：**起止车站相同、颜色相同 → 合并成一条**（双向线路不再画两条），
  颜色不同 → 沿法向 `(-dy, dx)` 并排，第 i 条偏移 `(i - (n-1)/2) × w × 1.06`（`w = 5.4 × sc`，两线相切，MTR 观感）；
- 颜色数组按色值字符串排序，保证同一条线在所有区间都待在法向同一侧；
- 描边风格沿用原三档（实线 / 空心双线 / 虚线），`class` 额外带 `line-parallel` 便于自查；
  `data-route` 是逗号连接的多个线路 id，点击取第一个。

**4. 缩放改为 viewBox**

原先用 `<g transform="translate scale">`，在该浏览器里既不可靠也不可测量（`getScreenCTM()` 与视觉不一致，
并会污染 `getBoundingClientRect()`）。现改为直接改 `svg.viewBox`：`viewBox = (cx ± view.w/2k, cy ± view.h/2k)`，
中心与倍率存在 `state.k/cx/cy`，`focusKey` / `zoomBy` / 捏合 / 滚轮全部走 `zoomAtContent()`。

> 验收提醒：这台机器的无头浏览器在**只有 JS 改 DOM**时截图会返回陈旧帧（改 `viewBox`、改 body 背景都算），
> 必须再触发一次真实输入（`scroll` / 点击）才重绘。排错时别把陈旧帧当成「没生效」。
