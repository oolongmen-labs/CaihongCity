# 变更记录归档（彩虹市）

README「变更记录」只保留最近 20 条，更早的整段移到这里，按年份分段。新增归档时往对应年份末尾追加。

## 2026

- 2026-12-11：地图模组新增 **OPanel 兼容检查**（`OpanelCompat`）：装了 OPanel 但 `opanel/extensions/` 里没有 `caihongcity-map-opanel-*.jar` 时，启动打 WARN 横幅、有权限玩家进服收到中英双语提示，每次进服重新检查。**不合并 OPanel 扩展进地图模块**（许可与类加载器隔离都不划算），继续以独立扩展 jar 分发。

- 2026-12-11：**用户可见数值全部进配置**（只走服务端配置文件，不加命令）：聊天室新增 `standalone_bind`、`nickname_max_length`、`stream_ping_seconds`、`stream_queue_size`、`sse_retry_ms`、`require_login_to_read`；门户新增登录限速与验证链接次数；老配置缺失键自动补写。

- 2026-12-11：门户拆出**大厅 `/lobby` 与登录 `/login`** 两个页面，均支持整页替换（`config/caihongcity-portal/pages/*.html`，改完刷新即生效，缺失回落内置页）；新增 `Portal.registerModule(id, title, path, requiresLogin, handler)` 与 `Portal.ensureLogin()`，需登录页面统一 302 到 `/login?next=` 并在登录后回跳，`next` 只认站内路径；门户新增 `login_max_attempts`、`login_window_seconds`、`pending_max_attempts`、`pages` 配置，老配置自动补写新键。实机验证：大厅 → 聊天室 → 跳登录 → 登录 → 自动回到 `/chat/`，同一 Cookie 三页一致。

- 2026-12-10：门户新增 **地图反代**：`dynmap`、`squaremap`、以及未装彩虹市地图时的 `MTR` 原版网页统一由门户端口以 `/dynmap/`、`/squaremap/`、`/mtr/` 前缀对外，无需登录；配置见 `config/caihongcity-portal/proxy.json`，WebSocket 降级为轮询，门户首页新增「地图入口」。

- 2026-12-10：新增 **链路状态文档** `docs/STATUS.md`：按「产物 → 传输 → 消费端」拆出门户、地图反代、地图/线路图、聊天室、交通、投影仪、货币、跨仓库兼容、存档、构建共 10 条链路，逐环标 ✅/🟡/🟠/⛔，附 P0/P1/P2 实机清单与实测记录表；README 文档索引已加链接。同时统一文档机制：**更新日志固定放文档末尾**，只保留最近 20 条，多出的归档到 `docs/CHANGELOG_ARCHIVE.md`。

- 2026-12-09：新增 **彩虹市：聊天室**（`caihongcity-chatroom`，id `caihongcity_chatroom`）：游戏内玩家聊天实时同步到网页并落盘（`config/caihongcity-chatroom/history.jsonl`，只留最近 1024 条），网页发言**不回传**游戏、不写服务端日志；装了门户时挂在门户 `/chat/` 并复用门户账号（可选前置），没装则自带 `8891` 端口用昵称登录；两种模式都允许匿名只读。

- 2026-12-07：清理历史分支 `feat/texture-parity`（与 main 无共同祖先的旧快照，内容已被 main 取代）。
  其中唯一未进 main 的文件 `docs/VERSIONING.md` 已补到 main 并登记进文档索引；分支本身已删除。

- - 2026-12-06：**修复投影仪挖了不掉 / 加载器口径统一**。
  `caihongcity-projector:projector` 硬度 20 却既不要求工具、也不在任何 `mineable` 标签里，徒手挖等于白挖；
  现在加 `requiresCorrectToolForDrops()` 并登记 `data/minecraft/tags/blocks/mineable/pickaxe.json`（任意镐，不设等级门槛），
  掉落表 `data/caihongcity_projector/loot_tables/blocks/projector.json` 原本正确、未改。
  同时五个模块的 `fabricloader` 下界与 `gradle.properties` 的 `loader_version` 统一为 **0.16.10**（原 0.15.0 / 0.15.11 混杂），与钢云纪元、BottleCapMod 对齐，一个 loader 版本即可装齐三个模组。

- 2026-12-06：模组拆分：原「彩虹市：交通」整体改名为 **彩虹市：地图**（`caihongcity-map`，mod id `caihongcity_map`，配置 `config/caihongcity-map/`，OPanel 扩展改名 `caihongcity-map-opanel`，扩展 id 与页面地址不变）；新建独立骨架 **彩虹市：交通**（`caihongcity-transit`，id `caihongcity_transit`，不依赖地图）。

- 2026-12-06：门户加入 **Microsoft 正版登录**（授权码 + PKCE + Web 回调）与可选前置说明；新增 **彩虹市：网页门户**（`caihongcity-portal`，id `caihongcity_portal`，端口 8890）：专用服务端限定、
  统一网页宿主与子页面注册、`/account create|change` + 浏览器 Yggdrasil 验证、PBKDF2 账号存储、登录会话与 CSRF/Origin 校验；
  拦截 `execute` 冒充；微软验证走 Azure Web 应用授权码 + PKCE + HTTPS 回调，每个服主配置自己的 client id/secret。见 [`docs/PORTAL_DESIGN.md`](docs/PORTAL_DESIGN.md)。

- 2026-12-06：建立文档索引：根 README 只做总索引，跨模块/契约/运维文档放 `docs/`，模块安装与使用放各模块 README；新增/移动文档须同步索引与“什么时候看”。

- 2026-12-06：`caihongcity-map` 的 MTR 依赖从 `>=4.0.5` 收窄为 `>=4.0.5 <4.1.0`：`WebserverMixin` 打的是 MTR 内部类
  `org.mtr.core.servlet.Webserver#addServlet`（`defaultRequire: 1`），大版本换了内部结构就是启动崩服，不如让加载器前置报「依赖不满足」。
  同时把该 mixin 的 `@Mixin(targets = "...")` 改成 `@Mixin(value = Webserver.class, remap = false)`，消除「public 类应写在 value」的编译告警，行为不变。

- 2026-12-04：交通新增线路图工具（独立程序，不新建 Gradle 模块）：`doctor` / `import-page` / `import-rmp` / `tool`，控制台 `/caihongtransit` 与离线 `java -jar` 共用同一份代码；工具随模组 jar 分发并在首启释放到 `config/caihongcity-map/tools/`；支持导入 RMP 线路图（归一化 + 样式支持清单 + 校验）。设计见 `docs/RMP_IMPORT_DESIGN.md`。

- 2026-12-04：交通默认使用内置页面（无自定义页时不再回落 MTR 原版页），新增 `config.json` 开关与启动时的指引/源文件自动生成 + 控制台提示。

- 2026-12-04：三个子项目补齐模组图标（`assets/*/icon.png`，512×512，参考彩虹市市徽），写入 `fabric.mod.json`；交通新增中英双语发布文案 `caihongcity-map/MODRINTH.md`。

- 2026-12-03：新增交通模块 `caihongcity-map`（接管 MTR 线路图网页）；落地二维线路图基础版页面；新增自定义说明 `caihongcity-map/CUSTOMIZE.md`。

- 2026-12-03：根 README 补上交通模块条目与本节的简介。

- 2026-12-06：交路绑定支持**自选起点与终点**（默认取交路首末站、绑到终点即止），RMP 段比 MTR 段长时直接报「绑定失败」
  并给出中文原因，MTR 段更长时列出不会被绑定的站名；两个页面（线路图页 8888 / 工具页 3000）的**所有下拉菜单都带搜索框**；
  线路图页的可见性计算收敛为「跨档位边界整体算一次 + 每帧只算视口内车站」，缩放时不再全量重算。

- 2026-12-06：绑定历史改成**时间线 + 游标**：撤回只是把光标往回挪（不删记录），可 `重做`（`Ctrl+Shift+Z` / `Ctrl+Y`），
  也能在「绑定时间线」里跳到任意一步；只有在撤回状态下做新操作时才丢弃光标之后的记录。快捷键 `Ctrl+Z` 撤回。

- 2026-12-06：新增 `caihongcity-map-opanel` 子项目（GPL-3.0）与线路图工具网页化设计 [`docs/OPANEL_TOOL_DESIGN.md`](docs/OPANEL_TOOL_DESIGN.md)；确定与 OPanel 2.2.x 的兼容方式（扩展页 + 独立端口二选一），仓库其余部分转为 MIT。

- 2026-12-06：线路图工具扩展在 **OPanel 2.2.13** 上真机装通：修正扩展类加载器看不到模组类的问题（沿类加载器链 + Fabric 模组路径兜底），
  修正扩展页在 `/panel/ext/…` 与 `/api/extension-res/…` 下的接口基址识别；实测侧边栏入口、状态接口 `host: ready`、绑定/时间线接口均正常。

- 2026-12-06：交路绑定不再因「RMP 段比 MTR 段长」拒绝：按较短一段对位绑完，剩下的不绑定并在预览里列出站名。

- 2026-12-06：线路图页可见性彻底改成**两档**——「全览」（整张线网完整落在可见范围内，只显示最高优先级车站）
  与「局部」（线网超出可见范围，只实时计算/绘制视口内元素），删除所有「全量可见性计算」与旧的 `bands` 比例分档；
  缩放范围改为「最小＝整张图刚好占屏幕高/宽 2/3、最大＝精确 `maxZoom`（默认 6）」，滚轮/按钮/接口统一走同一套上下限；
  每次进入页面自动用「适中」比例（全览比例 × 1.6）；`window.CaihongMap` 补齐视图/缩放/可见性/维度/玩家等接口，
  并提供 `window.M` 别名（固定维护在 `caihongcity-map/CUSTOMIZE.md`）。

- 2026-12-06：图例元素（`legend: true` 或 `legend.json` 的 keys，减去 `disable`）彻底退出绑定候选：
  「线路图车站」下拉与「按站名重建」都不再出现图例节点（实测 116 → 104，13 个里 1 个已被 `disable` 放回）。

- 2026-12-06：线路图页搜索按「为什么看不见」区分：种类被关掉的站**仍能搜到**，打开时自动打开相关种类并标提示；
  被铁路仪表板「在线路图上隐藏」的站不再出现在搜索结果里（两种混合时以能否恢复显示为准）。

- 2026-12-06：首启自动迁移 `config/caihongcity-transit/` → `config/caihongcity-map/`（仅当旧目录含 `map/`，避免误搬新交通的配置；重命名失败退化为递归复制，保留旧目录不删）。

- 2026-12-12：门户大厅首页改为**按钮卡片**（子页面 / 地图入口 / 其他入口），新增 `Portal.registerLink(...)` 让其他模组把自己的网址提供为首页按钮、配置新增 `links` 数组供服主手写入口（非法地址拒绝），大厅内置页支持按哈希智能升级（未修改则自动更新）。门户 README 新增「页面一览」表。

- 2026-12-12：设备码登录改**长轮询**（`/api/device/poll?wait=1`，服务端最多等 20 秒），浏览器空闲请求由约 12 次/分钟降到约 3 次/分钟；`DeviceFlowStore` 增加过期清理，玩家关页面不会把条目留在内存。网页会话改为**落盘持久化**（`config/caihongcity-portal/sessions.json`，权限 `600`），`session_days` 按天配置（默认 30，1–365），**服务端重启不再掉登录**，改密仍立即吊销该账号全部会话。`STATUS.md` 新增设备码登录 12 条测试表。

- 2026-12-12：门户新增 **LittleSkin 设备码登录** `provider=yggdrasil_connect`：服主各自注册 LittleSkin OAuth 应用并填 `client_id`，玩家在 LittleSkin 官方页面登录并选角色，门户按 OAuth 设备码流轮询，ID 令牌按 JWKS 验签（RS256/PS256/ES256，校验 `iss`/`aud`/`exp`）后从 `selectedProfile` 取 UUID 与游戏角色比对；**门户全程不接触密码**，2FA 账号也能用。新增 `/api/device/start`、`/api/device/poll`，验证页新增验证码展示与自动轮询，配置新增 `yggdrasil_connect` 块（缺键自动补写）。新增 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](docs/PORTAL_YGGDRASIL_CONNECT.md)，门户 README 合并重复章节并把变更记录移到末尾。

- 2026-12-12：资源助手按确认的形态落地：`path` 相对**当前游戏目录**（版本隔离开启时即 `versions/<版本>/`），清单新增 `name`（**清单名优先于 URL 名**）、`base_url`、`mc` 版本过滤；落盘加 `allowed_dirs` 白名单（默认放行 `resourcepacks/`、`shaderpacks/`、`config/`、`defaultconfigs/`、`mods/`，越界条目显示 `[禁止]`）；下载失败自动重试一次，`mods/` 有改动结束时提示重启；配置项全部可通过《模组菜单》（编译期可选依赖）或界面「设置」修改并即时保存。新增托管工具 `tools/assets-host/AssetsHost.java`（单文件零依赖）：`scan` 生成清单、`serve` 内嵌只读 HTTP（清单现算、支持 `Range` 与 `ETag`、禁目录列表）。

- 2026-12-12：资源助手支持**清单签名（Ed25519）**：`tools/assets-host` 新增 `keygen`（私钥写文件、公钥打印），`scan`/`serve` 加 `--sign-key` 后产出 `manifest.json.sig`；客户端新增配置 `public_key`（配置文件或《模组菜单》设置页可改，支持整段 PEM 粘贴），非空即强制验签，`.sig` 缺失或验不过整份拒绝；签名模式下 `serve` 的清单版本号改用「文件数 + 最新 mtime」指纹，保证每次现算的字节一致。已用独立程序验证：正常清单 `verify=true`、改一字节 `false`。

- 2026-12-12：资源助手支持**断点续传**：中断后保留 `*.part`，下次按已有长度发 `Range: bytes=N-` 接着下；服务器回 206 追加、回 200（不支持 Range）从 0 重写、回 416（远端换过文件）删半成品重来；只有长度/哈希校验失败才判定需要整条重下，网络异常最多重试 3 次（0.6s/1.2s 退避）。`tools/assets-host serve` 端本就支持 `Range`，两端已可直连。

- 2026-12-12：资源助手**全部可调项进配置**（配置文件 / 《模组菜单》/ 界面设置三页，保存即生效）：下载侧 `threads`、`timeout_seconds`、`max_retries`、`retry_backoff_ms`、`proxy_url`、`backup_before_overwrite`、`backup_keep`（0/1/多份带时间戳并自动裁剪）、`cleanup_part`、`part_keep_days`；安全侧 `allowed_dirs`、`allowed_extensions`、`allow_mods`；启动侧 `startup_mode`（只拉清单 / 拉清单并比对 / 都不做，旧键 `auto_check_on_start` 自动映射）；界面侧 `open_key`（按键名直接写进配置，`K`/`F7`/`right_shift` 均可）、`show_same`、`show_skipped`、`max_rows`、`language`（中英）。新增 `Net` 统一出口（超时/UA/代理），全部界面文案走 `Lang`，不再有写死的中文。

- 2026-12-12：资源助手改为**清单式勾选下载**：新增「下载文件」界面（标题屏幕左下角按钮、物品栏界面左下角按钮、`/caihong assets`，`/caihong assets sync` 打开即下），每行一个复选框，默认勾选「合规 + 本地不存在」的文件，支持全选/清空/滚轮翻页；勾到不合规项给提示但不阻止下载。合规范围默认改为**所有目录 + 所有后缀**（`allowed_dirs`、`allowed_extensions` 留空即全放开，`allow_mods` 关掉只影响提示）。同时**删除 `root` 配置**：落盘根永远是当前版本文件夹，`..`/绝对路径/盘符与越界一律硬拒绝，这三条没有任何开关。

- 2026-12-12：补**资源助手测试文档** [`docs/ASSETS_HELPER_TESTING.md`](docs/ASSETS_HELPER_TESTING.md)：服务端 `curl` 自测（两次 scan 哈希一致、`Range` 206、越界 404、签名验签）、12 条客户端用例（清单加载/三入口/默认勾选/落盘/SHA 一致/幂等/变更只下一条/断点续传/签名四种场景/越界拒绝/不合规仅提示/版本过滤/设置生效）、判据速查与排错表；仓库内置 `tools/assets-host/example/`（两个小文件 + 清单）供五分钟冒烟；`docs/STATUS.md` 新增第 11 条「资源助手」链路，`docs/COMMANDS.md` 记录 `/caihong assets` 为客户端命令。

- 2026-12-12：三个服务端模块（门户 / 聊天室 / 地图）**兼容 ServerLang（汉化控制台）**：命令回执改成 `L10n.t(key, 中文兜底, args)`，装了 ServerLang 时反射注册 `en_us` / `zh_cn` 语言表（`assets/<modid>/serverlang/*.json`），控制台按 `/serverlang set` 输出；没装则照旧显示中文。`fabric.mod.json` 只写 `recommends`，不硬依赖。踩到的坑写进 [`docs/SERVERLANG_COMPAT.md`](docs/SERVERLANG_COMPAT.md)：语言表若放 `assets/<modid>/lang/`，Fabric 专用服务端会把它并入服务器语言表，导致没装 ServerLang 也全变英文。测试服实测 `zh_cn` / `en_us` 双向通过、`serverlang missing` 无本模组 key。

- 2026-12-12：对齐 **serverlang `0f0554c`**（它这次改了查找顺序、新增 `translateIn`、修了两参 `translate` 误绑）：我们的 `register(key, language, pattern)` 签名未变，代码无需改动；复验 `en_us` / `zh_cn` 双向通过、`serverlang missing` 无本模组 key。已知差异：控制台选 `zh_tw` 会落到 `en_us` 兜底（要繁体需补一张 `zh_tw.json`）。细节见 [`docs/SERVERLANG_COMPAT.md`](docs/SERVERLANG_COMPAT.md) 第 7 节。

- 2026-12-12：门户 LittleSkin 登录新增**授权码流**（`flow=code`）：`/api/browser/start` + `/api/browser/callback`（`/api/microsoft/*` 保留别名），配置新增 `flow` / `client_secret` / `redirect_uri` / `authorization_endpoint` / `token_endpoint`，`auto` 时有 secret 走授权码流、无 secret 走设备码流；验证页按钮文案按 `title` 显示。详见 [`docs/PORTAL_YGGDRASIL_CONNECT.md`](docs/PORTAL_YGGDRASIL_CONNECT.md)。

- 2026-12-12：聊天室 `require_login_to_read` 默认改为 `true`（门户模式下看聊天需先登录）；门户新增页面 API `/portal-api.js`（`CaihongPortal.addLink` 等）与 `GET /api/links`，自定义大厅页一行即可加按钮。

- 2026-12-12：聊天室消息带头像（登录用户按服务器登录方式取 mc-heads / LittleSkin，失败退回首字方块），未登录发言显示为「访客」且无头像；`require_login_to_read=true` 改为「访客只读」而不拦访问。
- 2026-12-12：门户**默认不拦截**「需登录」子页面的访客：`requiresLogin` 降级为大厅角标，拦截能力保留为 `Portal.ensureLogin`，由模块自行调用。
- 2026-12-12：新增 [`docs/COMMANDS_REFERENCE.md`](docs/COMMANDS_REFERENCE.md) **命令总表**：`/account create|change`、`/caihong chat url`（`/chc` 别名）、`/caihongmap`（`/caihongtransit` 别名，7 个子命令 + 仅 CLI 的 `bind` 系列）、客户端 `/caihong assets[ sync]`，逐条写清端、权限、参数、效果与拒绝条件；并标注 `currency`/`projector`/`debug`/`caihong transit` 尚未实现。测试服实测 `/caihongmap help`、`/chc chat url`、未实现命令报错行为与 `pending_minutes=15`、`min_password_length=8` 默认值。
