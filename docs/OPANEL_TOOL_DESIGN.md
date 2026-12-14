# 线路图工具：IP 白名单访问控制 + OPanel 只读查看

面向对象：`caihongcity-map`（MTR 附属模组）与子项目 `caihongcity-map-opanel`（OPanel 扩展）。

本文是当前定稿。它与旧版最大的区别在**能力边界**：

| 能力 | 现在 | 说明 |
| --- | --- | --- |
| 改 `index.html` / `theme.css` / `theme.js` / `rmp/render.js` / `priority.json` | **已删除** | 用户自己把文件放进 `config/caihongcity-map/map/`，或直接覆盖 `map/index.html` |
| 导入标准线路图（RMP）、维护车站绑定 | 保留，只在独立端口 | 游戏内命令 + 网页工具，网页工具要过 IP 白名单 |
| 工具登录 / 密钥 / 会话 | **已删除** | 不再与 OPanel 共用 `accessKey`，没有 cookie |
| 工具挂进 OPanel 面板 | **已删除** | 工具不再兼容 OPanel |
| 查看线路图 | 保留，且兼容 OPanel | 8888 的 `/caihong/index.html` 不变；OPanel 面板里有只读查看页 |

## 0. 决策记录

| 项 | 决策 |
| --- | --- |
| 工具端口 | `config/caihongcity-map/config.json` 的 `tool.port`，默认 **8899** |
| 监听地址 | 固定 `0.0.0.0`，不做监听范围开关；`tool.allow_lan` 键保留但不再生效 |
| 访问控制 | **客户端 IP 白名单**：本机（回环）始终放行，其余 IP 必须授权 |
| 授权方式 | 玩家在游戏内执行 `/caihongmap tool allow`，取**执行者当前连接 IP** |
| 有效期 | 固定 **7 天**，不提供参数；同一 IP 再执行一次即刷新 |
| 白名单存储 | `config/caihongcity-map/tool-access.json`（纯 JSON，可手改/删文件清空） |
| 控制台执行 `tool allow` | 拒绝并提示「请由游戏内玩家执行」——控制台没有连接地址，且本机本来就走回环放行 |
| 未授权响应 | `/` 返回说明页（含来访 IP 与命令提示），`/api/tool/*` 返回 `403` |
| OPanel 扩展 | 只提供只读查看页，嵌入 `http://<host>:<mtrPort>/caihong/index.html`，不注册任何后端路由 |
| OPanel 扩展依赖 | 仅 `cn.opanel:opanel-api:2.2.13`（`compileOnly`）；不再依赖 Javalin，不再反射模组类 |

## 1. 模块结构

```
caihongcity-map（MIT）
├─ src/tool/java/…/tool/web/
│   ├─ ToolServer     独立宿主：HttpServer + IP 白名单 + 静态页
│   ├─ ToolAccess     白名单读写、7 天过期、本机放行
│   ├─ ToolRouter     车站绑定与只读查询（无文件读写）
│   ├─ BindingStore / BindHistory / RouteCatalog / MtrApi / Revision
│   └─ ToolService    路径、绑定、MTR 端口发现
├─ src/tool/java/…/tool/  ImportRmp / ImportPage / Doctor / BindCli / Legend / ToolCli
├─ src/main/java/…/mixin/WebserverMixin   接管 MTR 首页（不变）
└─ src/main/java/…/command/MapCommand     /caihongmap …（含 tool allow）

caihongcity-map-opanel（GPL-3.0）
├─ CaihongToolExtension   @Extension 入口，只在加载时打一行日志
└─ resources/web/index.html  只读查看页（iframe + 端口可调）
```

## 2. IP 白名单

### 2.1 文件

`config/caihongcity-map/tool-access.json`：

```json
{
  "note": "线路图工具白名单：由 /caihongmap tool allow 写入，每条有效期 7 天；本机地址始终放行",
  "entries": [
    { "ip": "203.0.113.24", "player": "Edward", "grantedAt": 1765700000000, "expiresAt": 1766304800000 }
  ]
}
```

- `grantedAt` / `expiresAt` 是毫秒时间戳；`expiresAt = grantedAt + 7×24×3600×1000`。
- 文件损坏按空白名单处理，不影响启动；过期条目在启动与每次判定时顺手清掉并回写。
- 手工加一条也能生效：只要 `ip` 与 `expiresAt` 正确，其他字段可留空字符串。

### 2.2 判定

```
clientIp = HttpExchange.getRemoteAddress().getAddress().getHostAddress()
normalize: 去掉 %scope 后缀；::ffff:a.b.c.d → a.b.c.d

if 回环（127.0.0.0/8、::1）→ 放行
else if entries[clientIp].expiresAt > now → 放行
else → 403
```

不做 X-Forwarded-For 解析：工具默认不放在反向代理后面；若将来要放，需要显式加一个「信任的代理」配置，否则等于把白名单交给客户端伪造。

### 2.3 命令

| 命令 | 行为 |
| --- | --- |
| `/caihongmap tool allow` | 玩家执行：写入 `(player.getIp(), 玩家名, now, now+7d)`，回显 IP 与到期时间；控制台执行：拒绝 |
| `/caihongmap tool whitelist` | 列出仍在有效期内的条目（IP、玩家名、到期时间） |
| `/caihongmap tool` | 手动起工具（通常随服务端自动启动） |

权限沿用命令树根的 `hasPermissionLevel(2)`。

## 3. HTTP 契约

前缀：`/api/tool`（只有独立宿主）。所有接口都先过白名单。

| 方法 | 路径 | 作用 |
| --- | --- | --- |
| GET | `/state` | `{gameDir, mapDir, mtrPort, previewPath, revision, pageSource, bindings{count,networkStations,issues}}` |
| GET | `/revision` | 修订号（预览轮询用） |
| GET | `/bindings` | 绑定表 + 冲突列表 |
| POST | `/bindings` | `{rmpKey, mtrId, name}`，双向唯一 |
| DELETE | `/bindings?rmpKey=` | 解绑 |
| POST | `/bindings/dedupe` | 清理多对一 |
| POST | `/bindings/rebuild-by-name` | 按站名重建（歧义跳过） |
| GET | `/bindings/stations` | 两侧车站清单 |
| GET | `/bindings/routes` | `{rmp:[…], mtr:[…]}` 交路清单（`id` 形如 `rmp:7:f`） |
| POST | `/bindings/plan` | 整条交路对位预览 |
| POST | `/bindings/route` | 整条交路写入 |
| GET | `/bindings/history` | 时间线 `{capacity, cursor, maxSeq, canUndo, canRedo, items[]}` |
| POST | `/bindings/undo` `/bindings/redo` | 撤回 / 重做 |

已删除：`GET/PUT /files`、`POST /files/restore`、`POST /session`、`DELETE /session`。

## 4. 不再提供的功能（以及为什么）

1. **网页编辑样式/页面**：样式是给服务器所有者一次性调好的东西，网页编辑器带来的备份、回滚、白名单文件维护成本远大于收益；`map/` 下的文件本来就是「放进去即生效」的直读模型。
2. **独立登录**：白名单已经回答了「谁能进来」，再加一层密钥只会多一份需要同步的秘密；且原实现的密钥复刻 OPanel 的 `accessKey`，在「不再兼容 OPanel」后失去意义。
3. **OPanel 里的写操作**：OPanel 扩展的类加载器隔离一直需要反射兜底；把写能力搬到独立端口后，扩展只剩一个 iframe，隔离问题消失。

## 5. 预览

- MTR 端口从 `config/mtr.json` 的 `webserverPort` 读，缺失回落 8888。
- 工具页右栏 `<iframe src="http://<host>:<mtrPort>/caihong/index.html">`，跨源只渲染。
- OPanel 查看页同理，端口可在页面顶部改（存 `localStorage`），并提供「新标签打开」。

## 6. 启动时序

```
SERVER_STARTED
├─ OpanelCompat.logStartupState()   // 仅当日志：装了 OPanel 但缺查看扩展时给 WARN
└─ ToolBootstrap.start()
    └─ ToolServer.start()
        ├─ 清理过期白名单
        ├─ 监听 0.0.0.0:tool.port
        └─ 端口被占 → 打印占用说明，不影响游戏
```

与 OPanel 的 3000 端口没有互斥关系：两者并存，各用各的端口。

## 7. 构建与发布

- 两个产物：`caihongcity-map-<ver>.jar`（Fabric 模组，MIT）与 `caihongcity-map-opanel-<ver>.jar`
  （OPanel 扩展，GPL-3.0，放 `opanel/extensions/`）。
- 扩展只依赖 `cn.opanel:opanel-api:2.2.13`（`compileOnly`），不再引入 Javalin、不复用主模组的 `tool/` 资源。

## 8. 验收（服务端等效命令）

| 场景 | 命令 | 预期 |
| --- | --- | --- |
| 本机访问 | `curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8899/` | `200` |
| 非白名单 IP | 从另一台机器 `curl http://<服务器>:8899/` | HTML 说明页 + 提示执行 `tool allow` |
| 非白名单 API | `curl -i http://<服务器>:8899/api/tool/state` | `403` |
| 玩家授权 | 游戏内 `/caihongmap tool allow` | 回显 IP 与到期时间；`tool-access.json` 出现条目 |
| 授权后访问 | 同一 IP `curl -s http://<服务器>:8899/api/tool/state` | `200` + JSON |
| 白名单列表 | `/caihongmap tool whitelist` | 列出条目 |
| 过期 | 手改 `expiresAt` 为过去时间后重启 | 启动日志「已清理 1 条过期白名单」 |
| 查看兼容 | 浏览器开 `http://<服务器>:8888/caihong/index.html` | 正常；OPanel 面板「线路图」页同样正常 |
| 样式手放 | 在 `map/theme/` 写 `theme.css`，`default_page=official` | 8888 官方页被注入新样式 |

## 9. 风险

1. **白名单是唯一的门禁**：能连到 8899 的人只要不在白名单就进不来；但这也意味着必须保证 8899 没有被反代绕过（不要把 8899 直接暴露在一个不做来源校验的网关后）。
2. **玩家 IP 可能是运营商 NAT 出口**：同一出口下的人会共享授权；这是「按 IP」而非「按账号」的固有限制，7 天有效期把影响限制在时间窗内。
3. **OPanel 版本漂移**：扩展只用 `@Extension` + `extension.json`，2.x 内稳定；3.x 未知。
4. **端口冲突**：8899 被占用时工具不可用（游戏不受影响），日志会写明改 `tool.port` 的方法。

## 10. OPanel 真机事实（2.2.13 / Fabric 1.20.1）

- Loader 门槛：OPanel 2.2.13 要求 `fabricloader >= 0.16.14`，1.20.1 默认模板 0.15.11 会直接拒启。
- 扩展安装：`opanel/extensions/` 下放 jar；`extension.json` 的 `extId=caihongcity-tool`，
  `pages[].url="/"` → 侧边栏入口 `/panel/ext/caihongcity-tool/`。
- 扩展静态资源：jar 内 `web/` 目录由 `/panel/ext/<id>/...` 或 `/api/extension-res/<id>/...` 提供，
  该路径本身不鉴权 —— 因此查看页里不能放任何敏感数据（现在也确实没有）。
- 认证：OPanel 侧 `POST /api/auth/`，body `{"accessKey":"<key>"}`；这只影响 OPanel 自己的面板，与线路图工具无关。
- 扩展加载器隔离：扩展 jar 内的类只对 `cn.opanel.api.*` 可见。这是现在扩展不再碰主模组类的直接原因。