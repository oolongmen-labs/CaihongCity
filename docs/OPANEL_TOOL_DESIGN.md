# 线路图工具网页化 + OPanel 兼容设计

面向对象：`caihongcity-map`（MTR 附属模组）与新建子项目 `caihongcity-map-opanel`（OPanel 扩展）。

本文是定稿，不是提案：所有待定项已按下表决策，实现以此为准。

## 0. 决策记录

| 项 | 决策 |
| --- | --- |
| 端口方案 | **A**：独立模式监听 `config/opanel.json` 的 `webServerPort`（默认 3000） |
| 装了 OPanel | 不监听端口，功能以扩展页出现在 OPanel 侧边栏；端口/密钥都归 OPanel |
| 密钥 | 完全复刻 OPanel：`bcrypt(SHA-256 → Base64(key))`，cost 12；首次生成 16 位随机串 |
| 密钥文件 | `config/opanel.json` 的 `accessKey` / `salt` |
| 明文初始密钥 | `opanel/INITIAL_ACCESS_KEY.txt`（与 OPanel 同路径、同模板） |
| 登录协议 | **不**复刻 JWT：独立模式用自签会话 cookie；只要同一份密钥能登进来 |
| 可见范围 | 仅管理员。不提供任何匿名/只读预览链接 |
| 依赖 OPanel 版本 | `cn.opanel:opanel-api:2.2.x`（当前 2.2.13），`compileOnly` |
| 子项目许可 | `caihongcity-map-opanel` 整体 **GPL-3.0**（因其链接 `opanel-api`） |
| 其余部分 | 仓库根 **MIT** |
| 导入范围 | 白名单多文件，不支持 zip：`index.html`、`theme.css`、`theme.js`、`rmp/render.js`、`priority.json` |
| 旧 `tool workbench` | 由新工具取代，不再监听 8899；`tool_port` 废弃但仍被读取以做兼容提示 |
| 扩展安装 | 不自动写别人的目录；检测到 OPanel 时打印放置提示 |
| 保存生效 | 写盘后自增修订号，已打开的地图页轮询到变化自动重载 |

## 1. 事实基线（已核对 OPanel 源码）

- 配置：`config/opanel.json`（Fabric config dir），`OPanelConfiguration` 字段 `accessKey/salt/webServerHost/webServerPort/...`，默认端口 **3000**、host `0.0.0.0`。
- 数据目录：**服务器根目录**下 `opanel/`，含 `extensions/`、`INITIAL_ACCESS_KEY.txt`、`mapdata/`。不是 `config/`。
- 首次启动：无 `accessKey` → 生成 16 位随机串 → 存哈希 → 明文写 `opanel/INITIAL_ACCESS_KEY.txt`；启动时若发现该文件残留会尝试删除，删不掉直接拒绝启动。
- 校验：`SHA-256(key)` → Base64 → BCrypt cost 12；兼容旧 `md5(md5(key))` 与 `md5-legacy:` 前缀。
- 扩展：`@Extension` + `@ExtensionLoad(OPanelAPI)`，jar 放 `opanel/extensions/`；`extension.json` 声明 `extId/version/name/description/author` 与可选 `pages[]`。
- 扩展页面：`pages[].url` 拼成 `/panel/ext/<extId><url>`，出现在侧边栏「扩展」分组。
- 扩展后端：`api.addHandler("bind", POST, h)` → `/api/extension/<extId>/bind`，**强制登录态**（PANEL_OR_MCP）。
- 扩展静态资源：jar 内 `web/` 目录，由 `/panel/ext/<extId>/...` 提供；该路径本身不做服务端鉴权，所以页面内不能放敏感数据。

## 2. 架构：一套核心，两个宿主

```
caihongcity-map（MIT）
├─ tool/core/…            工具核心（纯 Java，无 HTTP、无 MC 依赖）
│   ├─ PageStore          导入 / 备份 / 原子写 / 白名单
│   ├─ BindingStore       一对一绑定的读写与校验
│   ├─ MapState           站点/线路/RMP/玩家快照
│   └─ Revision           修订号（写盘后自增，落盘到 map/.revision）
├─ tool/web/ToolServer    独立宿主：HTTP + 登录 + 静态页
└─ mixin/WebserverMixin   原有：接管 MTR 首页（不变）

caihongcity-map-opanel（GPL-3.0）
└─ CaihongToolExtension   扩展宿主：addHandler 逐个转发到 ToolServer 的同一组 handler
```

核心只有一份；两个宿主只负责「把 HTTP 请求接到同一组 handler 上」。

### 2.1 为什么扩展走反射而不是直接 `import`

OPanel 的 `ExtensionClassLoader` 以 `OPanelAPI.class.getClassLoader()` 为父。Fabric 下模组类通常在同一 Knot 类加载器里，**理论上看得到** `caihongcity-map` 的类；但一旦版本错位或加载器隔离变化，就是 `NoClassDefFoundError`，整个扩展页崩掉。

所以：扩展只依赖一个极小的门面 `com.caihongcity.transit.tool.web.ToolHost`（静态方法 `handle(String route, Object ctx)` 之类），通过 `Class.forName` 拿；拿不到就在面板里显示一行「请安装/升级 caihongcity-map」。降级干净，且编译期不绑定主 mod 的类。

## 3. HTTP 契约

同一套路径，两个前缀：

| 宿主 | 前缀 |
| --- | --- |
| 独立 | `/api/tool` |
| OPanel 扩展 | `/api/extension/caihongcity-tool` |

前端从注入的 `window.__CAIHONG_API_BASE__` 取前缀，其余代码完全一致。

| 方法 | 路径 | 作用 |
| --- | --- | --- |
| GET | `/state` | `{mtrPort, previewUrl, pageSource, files[], bindingCount, conflicts[], revision}` |
| GET | `/files` | 白名单文件清单；带 `?name=` 时返回该文件内容 |
| PUT | `/files?name=` | 覆盖写入，body 为 UTF-8 文本，≤ 2 MiB |
| POST | `/files/restore?name=` | 回滚到上一版备份 |
| GET | `/bindings` | 绑定表 + 冲突列表 |
| POST | `/bindings` | `{rmpStationId, mtrStationId}`，双向唯一 |
| DELETE | `/bindings?rmpKey=` | 解绑 |
| POST | `/bindings/dedupe` | 清理多对一 |
| POST | `/bindings/rebuild-by-name` | 按站名重建（歧义跳过） |
| GET | `/bindings/routes` | `{rmp:[…], mtr:[…]}` 交路清单（RMP 每条线链正/反向各一条，`id` 形如 `rmp:7:f`） |
| POST | `/bindings/plan` | `{rmpRouteId, rmpStart, rmpEnd, mtrRouteId, mtrStart, mtrEnd}`，后四个空串＝首站/末站；返 `pairs[]`、`count`、`rmpLength/mtrLength`、`warnings[]`。RMP 段比 MTR 段长 → 400 + 中文原因；终点早于起点 → 400 |
| POST | `/bindings/route` | 同 body，校验通过后一次写入并留快照 |
| GET | `/bindings/history` | 时间线：`{capacity, cursor, maxSeq, canUndo, canRedo, items[]}`，`items[].current` 标当前步 |
| POST | `/bindings/undo` | 空 body＝撤回一步；`{seq}`＝跳到该时间点（0＝最初）。不删除记录 |
| POST | `/bindings/redo` | 重做一步（撤回后、新操作前有效） |
| GET | `/revision` | 修订号（地图页轮询用，允许匿名，只返回整数） |
| POST | `/session`（仅独立） | `{key}` 换会话 cookie |
| DELETE | `/session`（仅独立） | 登出 |

独立模式的登录页与工具页在 `/`、`/login`；未登录访问 `/` 直接重定向到 `/login`。

## 4. 独立模式的密钥与会话

1. 启动读 `config/opanel.json`；不存在则按 OPanel 完整默认结构创建，并生成 `accessKey` 与 `salt`，明文写 `opanel/INITIAL_ACCESS_KEY.txt`，控制台打印路径。
2. 校验：`BCrypt.checkpw(base64(sha256(input)), accessKey)`，并发限 4（与 OPanel 同策略，避免打满 CPU）。
3. 会话：`caihong_session=<expiry>.<HMAC-SHA256(secret, expiry)>`，`HttpOnly; SameSite=Strict; Path=/`，有效期 1 天；secret 存 `config/caihongcity-map/session.key`（首次生成 32 字节，权限 600）。
4. 登录失败按 IP 限速（5 次/分钟，超出 429）。
5. 首次登录成功后删除 `opanel/INITIAL_ACCESS_KEY.txt`（与 OPanel 行为一致）。

不做 JWT 的理由：独立模式只有一个使用方，JWT 的收益（跨服务验签、无状态）为零；而 OPanel 的 JWT 载荷格式属于内部实现，复刻只会增加随版本漂移的风险。密钥文件与哈希算法一致，已经满足「同一把密钥两边都能登」。

## 5. 写盘与安全

- 白名单正则：`^(index\.html|theme\.(css|js)|rmp/render\.js|priority\.json)$`，其余一律 404。
- 先写 `map/.staging/<name>`，`Files.move(..., ATOMIC_MOVE)` 原子替换；替换前把旧文件复制到 `map/.backup/<yyyyMMdd-HHmmss>/`。
- 每个文件 ≤ 2 MiB；只接受 UTF-8 文本，出现 NUL 字节直接拒绝。
- 不允许目录穿越、不允许软链接跟随（`toRealPath` 后必须在 `map/` 之下）。
- 导入页面会立刻对所有访问 MTR 网页的人生效，UI 上明确提示；不做匿名预览链接。
- OPanel 模式下写盘身份 = 已登录的 OPanel 管理员；独立模式下 = 持有密钥的人。两者等价。

## 6. 预览

- MTR 端口从 `config/mtr.json` 的 `webserverPort` 读取，缺失回落到 8888。
- 工具页右栏 `<iframe src="http://<当前host>:<mtrPort>/caihong/index.html">`；跨源，只渲染不注入。
- iframe 打不开时显示「MTR 网页未启动 / 端口 xxxx 不通」+ 重试按钮，不让整页空白。
- 工具栏提供「新标签打开」兜底（应对未来 MTR 或反代加上 `X-Frame-Options`）。

## 7. 保存后自动生效

`map/.revision` 存一个自增整数；`GET /revision` 读它。地图页每 3 秒取一次（与玩家轮询同频），变化则 `location.reload()`。写盘成功 → 修订号 +1。

## 8. 启动时序与互斥

```
启动
├─ 检测 OPanel（FabricLoader.isModLoaded("opanel")）
│   ├─ 有 → 不监听端口；扫描 opanel/extensions/ 下是否有 caihongcity-map-opanel*.jar
│   │        ├─ 有 → 日志：工具已挂载到 OPanel（OpanelCompat.logStartupState）
│   │        └─ 无 → WARN 横幅：缺少兼容扩展 + 后果 + 处理办法
│   └─ 无 → 读/建 config/opanel.json → 监听 webServerPort
│            └─ 端口被占 → 明确报错（打印占用端口与修改方法），不崩溃、不影响游戏
```

**缺扩展时的提示（`OpanelCompat`）**：除了启动横幅，每次玩家进服都会重新检查一遍
（管理员装完 jar 不用重启就能看到提示消失），只对有权限的玩家（权限等级 ≥ 2）发一条中英双语提示，
普通玩家无感。检查只做文件名前缀匹配，不加载扩展 jar 本身。

## 9. 构建与发布

- 主仓库根 `LICENSE` = MIT。
- `caihongcity-map-opanel/LICENSE` = GPL-3.0（整段原文），其 `README.md` 注明「本子项目因链接 `opanel-api` 而以 GPL-3.0 发布，不影响主模组的 MIT」。
- 两个产物：
  - `caihongcity-map-<ver>.jar`（Fabric 模组，MIT）
  - `caihongcity-map-opanel-<ver>.jar`（OPanel 扩展，GPL-3.0，放 `opanel/extensions/`）
- 扩展模块依赖 `cn.opanel:opanel-api:2.2.13`（`compileOnly`）与 `io.javalin:javalin:5.6.4`（`compileOnly`，只为 `HandlerType`/`Context` 类型）。不打进 jar。

## 10. 里程碑与验收

| 阶段 | 内容 | 验收（服务端等效命令） |
| --- | --- | --- |
| M1 | 抽核心：PageStore / BindingStore / Revision | `java -cp <jar> com.caihongcity.transit.tool.ToolCli bind list` 与旧行为一致；`import-page` 后 `map/.backup` 出现备份 |
| M2 | 独立宿主 + 登录 | `curl -i localhost:3000/` → 302 `/login`；`curl -X POST localhost:3000/api/tool/session -d '{"key":"..."}'` → 204 + cookie；错 key → 401 |
| M3 | OPanel 扩展 | 装 OPanel 2.2.13 → 侧边栏出现「线路图工具」；未登录 `curl localhost:3000/api/extension/caihongcity-tool/state` → 401 |
| M4 | 互斥 + 文档 + 双 jar | 同时装两者 → 3000 归 OPanel，日志出现挂载提示；卸掉 OPanel → 3000 由工具接管，密钥不变 |

## 11. 实现状态

| 阶段 | 状态 | 落地内容 |
| --- | --- | --- |
| M1 | 完成 | `tool/web/{PageStore,BindingStore,Revision,MtrApi,ToolService,ToolRouter}`；文件白名单、原子写、时间戳备份、`map/.revision` |
| M2 | 完成 | `ToolServer`（3000 端口、登录页、会话 cookie、限速）、`config/opanel.json` 生成与校验（vended jBCrypt）、两页 UI、预览 iframe、3 秒修订轮询 |
| M3 | 完成（交路批量 + 撤回） | RMP 交路枚举（`RouteCatalog`）、对位预览、写入、`BindHistory`（32 步时间线，撤回/重做）、扩展路由；OPanel 真机未验 |
| M3-原 | 骨架 | `caihongcity-map-opanel` 可编译可打包，`ToolHost` 反射门面已在主模组就位；扩展侧只注册了 `state/revision/files/bindings/status`，写接口待补 |
| M4 | 待做 | 双 jar 发布脚本、README/文档收尾、互斥验收 |

启动方式：服务端 `SERVER_STARTED` 时自动调用 `ToolBootstrap.start()`；检测到 `opanel` 模组就只打印提示，不监听端口。

## 12. 风险

1. **OPanel 版本漂移**：`addHandler` 签名与 `extension.json` 字段在 2.x 内稳定，但 3.x 未知；README 标注「针对 2.2.x」。
2. **类加载隔离**：扩展通过反射取 `ToolHost`，见 2.1；拿不到时降级为提示而不是白屏。
3. **配置互写**：OPanel 运行中我们绝不回写 `config/opanel.json`，只读。
4. **端口 3000 被占**：报错不静默；文档给出改 `webServerPort` 的方法。
5. **大文件上传**：不走 multipart，直接原始 body，绕开 OPanel 的 Javalin multipart 配置。
6. **导入页面即对全员生效**：UI 必须显式提示，避免误操作把服务器首页写坏（有备份可回滚）。

## 13. 真机安装实测（OPanel 2.2.13 / Fabric 1.20.1）

2026-12-06 在测试服实际安装 OPanel 并跑通，以下是把设计落到真机时新增的事实与相应改动：

- **Loader 门槛**：OPanel 2.2.13 声明 `fabricloader >=0.16.14`，而 1.20.1 默认模板是 0.15.11，直接拒启（`HARD_DEP_NO_CANDIDATE`）。
  用官方 installer 升级：`java -jar fabric-installer.jar server -mcversion 1.20.1 -loader 0.16.14 -dir <服务器目录>`。
- **端口归属**：装了 OPanel 后 3000 由 OPanel 监听，主模组只打印「不再监听独立端口」，不再抢端口。
- **扩展类加载器隔离（关键）**：`ExtensionManager$ExtensionClassLoader` 只对 `cn.opanel.api.*`、Javalin、Jakarta 放行，
  其余类只从扩展 jar 自身 `findClass`，**模组类不可见**，`Class.forName("…ToolHost")` 一定失败（日志表现为「未找到工具核心」+ 接口 503）。
  解决：沿类加载器链（上下文、扩展加载器、其父链、反射读 `coreClassLoader` / `apiClassLoader` 字段）逐个试，
  最后用 `FabricLoader` 取模组路径自建 `URLClassLoader` 兜底；拿到同一个 `ToolHost` 单例后转发。
- **扩展页地址**：侧边栏入口是 `/panel/ext/caihongcity-tool/`；页面资源也可由 `/api/extension-res/<id>/` 输出。
  因此页面里不能写死 `/api/tool`，要按当前路径识别三种基址（`/api/tool`、`/api/extension/<id>`、`/api/extension-res/<id>` → 统一成 `/api/extension/<id>`）。
- **认证**：`POST /api/auth/`，body `{"accessKey":"<key>"}`（不是独立模式的 `{"key":…}`），成功写 JWT cookie；
  之后 `/api/extension/caihongcity-tool/*` 全部可用，未登录返回 401。
- **密钥文件**：首启生成 `opanel/INITIAL_ACCESS_KEY.txt`（两行注释 + 「明文 key + 空格 + bcrypt」）；
  密钥生效后 OPanel 会删掉该文件，务必在首次登录前记录下来；忘记时清空 `accessKey` 并重启即可重新生成。
- **实测结果**：`/api/extension/caihongcity-tool/status` → `{"extension":"caihongcity-tool","host":"ready","opanel":"2.2.13"}`；
  `state` / `bindings` / `bindings/history` / `bindings/routes` 均正常；侧边栏「线路图工具」页面可编辑文件、预览成品页（iframe 走 8888 的 `/caihong/index.html`）。
