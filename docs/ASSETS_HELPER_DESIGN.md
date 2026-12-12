# 资源助手设计（caihongcity-assets）

> 状态：**模板已入库，等待确认偏差**。本文只描述已实现的骨架、默认取舍，以及需要拍板的点（第 6 节）。
> 代码：`caihongcity-assets/`（仅客户端，`environment: client`）。

## 1. 目标与边界

- 目标：玩家装一次模组，启动后就知道「我这边的资源是不是最新的」；按一下按钮只下载缺的、改过的。
- 边界：只做客户端本地文件补齐，**不写服务端、不联机通信、不上传任何东西**。
- 非目标（至少第一版不做）：双向同步、删除多余文件、断点续传、增量补丁（bsdiff）、签名校验。

## 2. 运行链路

```text
客户端启动
└─ ClientLifecycleEvents.CLIENT_STARTED
   └─ 后台 GET manifest_url（只拿索引，不下载资源）
      ├─ 成功 → 缓存 Manifest（版本、文件列表）
      └─ 失败 → 记 manifestError，界面显示原因，不影响进游戏

玩家按键打开界面
└─ AssetsScreen.init
   └─ 后台线程 SyncPlan.build(manifest, root)
      └─ 逐条比对本地文件 SHA-1
         ├─ 不存在 → MISSING
         ├─ 存在但哈希不同 → CHANGED
         └─ 一致 → SAME（后续不动）
      └─ 回主线程刷新列表与统计

玩家点「同步资源」
└─ SyncJob.start（线程池，默认 3 并发）
   └─ 每项：GET url → 写 <file>.part → 校验 size + sha1
      → （按配置）备份 .bak → 原子替换
   └─ 全部结束回主线程：统计 + 重算计划
```

## 3. 关键取舍（已按默认实现，可推翻）

| 决定 | 当前做法 | 理由 |
| --- | --- | --- |
| 哈希算法 | SHA-1（40 位十六进制） | 与 CurseForge / Modrinth / 大多数资源包发布页一致，服主算清单成本最低 |
| 清单拉取时机 | 启动拉一次 + 界面可手动重拉 | 启动只拉几 KB 索引，不做自动下载，尊重「玩家手动按按钮」 |
| 落盘根目录 | 配置 `root`，默认游戏目录 | 资源包、config 都在游戏目录下，一个 `root` 就能覆盖 |
| 越界保护 | `path` 不允许 `..`、不允许绝对路径，落盘前再 `startsWith(root)` 校验 | 清单被换掉也不能写到游戏目录外面 |
| 覆盖策略 | 先 `.part` 校验再替换，覆盖前 `.bak` | 下载中断或哈希错时原文件完好 |
| 多余文件 | **不删**（`remove_unknown` 默认 false，当前实现未启用） | 误删玩家自己放的东西代价太大 |
| 并发 | 3 条线程 | 家用带宽下足够，也不至于把托管方打挂 |
| 界面 | 独立 Screen，按键打开（默认未绑定） | 不依赖 ModMenu/Cloth，保持零额外依赖 |

## 4. 已经落地的代码骨架

| 文件 | 职责 |
| --- | --- |
| `CaihongAssets` | 客户端入口：读配置、注册按键、启动拉清单、暴露 `manifest()` 给界面 |
| `AssetsConfig` | `config/caihongcity-assets/config.json` 读写，非法值回落默认 |
| `manifest/Manifest` | 清单解析与路径规范化（挡 `..`、统一 `/`、拼相对 URL） |
| `manifest/ManifestClient` | 清单 HTTP 拉取（异步） |
| `sync/LocalFiles` | 本地文件 SHA-1 |
| `sync/SyncPlan` | MISSING / CHANGED / SAME 三态比对结果 |
| `sync/SyncJob` | 线程池下载、长度与哈希校验、`.bak` 备份、原子替换、进度回调 |
| `ui/AssetsScreen` | 状态、计数、待下载列表（前 12 行）、三个按钮 |

## 5. 目前明确不做的

- 不改 `options.txt`，所以**下载完的资源包不会自动启用**
- 不校验清单来源（无签名）；只有 HTTPS
- 不做断点续传，失败整条重下
- 不做差量补丁，改一个字节也要整包重下

## 6. 需要你拍板的点

1. **清单托管在哪**：门户静态目录（`/assets/manifest.json`，和现有反代/门户同源）？GitHub Raw？还是独立 CDN？地址要不要支持「相对门户 public_url」自动拼？
2. **资源包要不要自动启用**：下载到 `resourcepacks/` 后，是否顺带改 `options.txt` 的 `resourcePacks` 列表（风险：动玩家设置）；还是只提示「去游戏里启用」？
3. **`root` 的安全范围**：是否允许清单写 `mods/`、`config/` 这类目录？还是只允许 `resourcepacks/`、`shaderpacks/`、`config/caihongcity-*/` 白名单？白名单更安全，但清单灵活性下降。
4. **是否要删多余文件**：如果资源包改版后文件变少，旧文件留着会不会影响加载？需要「清单内目录才允许清理」这种折中吗？
5. **哈希算法**：沿用 SHA-1，还是换成 SHA-256（更长但更稳）？
6. **清单是否要带版本/强制标记**：例如 `"mandatory": true` 的文件不下载就不让进服？还是纯提示？
7. **入口形式**：只按键打开够不够？要不要 ModMenu 配置页、或者在主菜单加一个按钮（需要 Mixin 注入）？
8. **多清单**：是否要支持「基础资源 + 某服务器专属资源」两份清单合并，还是一条 `manifest_url` 就够？

## 7. 后续里程碑（等确认后再动）

- M1：多项清单 / 白名单 root / 进度条与失败重试
- M2：资源包自动启用（若采纳）
- M3：`--check` 命令行自检（客户端 jar 也能在 CI 里跑比对，不启游戏）