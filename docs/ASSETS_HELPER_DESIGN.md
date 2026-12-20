# 资源助手设计（caihongcity-assets）

> 状态：**已实现，等待实机验证**。仅客户端，无服务端模组、无新增端口。
> 代码：`caihongcity-assets/`　托管工具：`tools/assets-host/`

## 1. 结论先说

- 模组只装客户端，`environment: client`，只有 client entrypoint
- 启动只拉「清单」（JSON，几 KB），**不自动下载资源**
- 玩家点「同步资源」才比对并下载，只下「缺失」与「内容不同」
- 目标根 = 当前游戏目录；版本隔离开启时 Fabric 给出的 gameDir 本身就是 `versions/<版本>/`，
  所以清单里的 `path` 直接相对它，无需额外判断隔离开关
- `mods/` 允许写（清单不自动下载、下载后要重启才生效），靠白名单 + 哈希兜底

## 2. 运行链路

```text
启动（auto_check_on_start=true）
└─ GET manifest_url → 解析 → 缓存版本与条目（不落盘任何资源）

玩家按键 / ModMenu → 界面
└─ 后台 SyncPlan.build：条目 mc 过滤 → 白名单校验 → 本地 SHA-1 比对
   ├─ 缺失 → MISSING       （下载）
   ├─ 现有但哈希不同 → CHANGED（下载）
   ├─ 一致 → SAME           （不动）
   ├─ 目标不在白名单/越界 → BLOCKED（不下载，界面标 [禁止]）
   └─ mc 不匹配 → SKIPPED    （界面标 [跳过]）

点「同步资源」
└─ 线程池（默认 3）逐项：GET（有 .part 就 Range 续传）→ 校验 size + sha1 → .bak → 原子替换
   网络中断保留 .part、最多重试 3 次（退避 0.6s/1.2s）；mods/ 有改动 → 结束提示需重启
```

## 2.1 可配置项（全部可在配置文件或《模组菜单》/设置页改）

| 组 | 项 |
| --- | --- |
| 常用 | `manifest_url`、`public_key`、`root`、`startup_mode`（只拉清单/拉清单并比对/都不做）、`language` || 网络与下载 | `threads`、`timeout_seconds`、`max_retries`、`retry_backoff_ms`、`proxy_url`、`backup_before_overwrite`、`backup_keep`、`cleanup_part`、`part_keep_days` |
| 安全与界面 | `allowed_dirs`、`allowed_extensions`、`allow_mods`（以上三项只管「合规提示」，默认空＝全合规）、`open_key`、`show_same`、`show_skipped`、`max_rows` |

**示例清单兜底**：`manifest_url` 留空时，客户端改读仓库自带的
`caihongcity-assets/examples/manifest.json`（`AssetsConfig.DEFAULT_MANIFEST_URL`，raw main 分支），
里面是一条真实可下的 Modrinth 资源包，用来让新装的人不用配任何地址就能看到「拉清单 → 比对 → 下载」
整条链路。填了 `manifest_url` 就以填的为准，清空又回到示例；设置页此时的输入框显示占位文字
「留空＝使用内置示例清单」，不会把默认地址写成用户输入。

**不可配置的硬边界**：落盘根永远等于当前游戏目录（版本隔离开启时即 `versions/<版本>/`）；
`..`、绝对路径、盘符一律拒绝；`root.resolve(target).normalize()` 后必须 `startsWith(root)`。
这三条没有开关，写代码时也不留绕过的分支。

设计约束：**界面上出现的每一个数字、开关、文案都来自配置或 {@code Lang}，不在 Screen 里写死**。

## 3. 清单契约

```json
{
  "version": "2026-12-12.1",
  "base_url": "https://assets.example.com/",
  "files": [
    {"path": "resourcepacks/caihong-1.20.1.zip", "name": "caihong-1.20.1.zip",
     "url": "9f3c1a2b.zip", "sha1": "<40位>", "size": 200000, "mc": ["1.20.1"]}
  ]
}
```

| 字段 | 必填 | 语义 |
| --- | --- | --- |
| `path` | 是 | 目标位置，相对游戏目录；`/` 结尾视为目录 |
| `name` | 否 | 落盘文件名，**优先于 URL 名**；`path` 是目录时必填 |
| `url` | 否 | 相对 `base_url` 或绝对地址；省略时用 `path` |
| `sha1` | 是 | 40 位小写十六进制，缺了整份清单拒绝 |
| `size` | 否 | 给了就校验长度 |
| `mc` | 否 | 适用版本数组，空=通吃 |

`base_url` 缺省时取清单 URL 所在目录。

## 4. 安全边界

| 面 | 处理 |
| --- | --- |
| 路径穿越 | `..`、前导 `/`、含 `:` 一律拒绝；`root.resolve(target).normalize()` 后再 `startsWith(root)` 校验 |
| 写到版本文件夹外 | 硬拒绝：`path` 归一化后必须仍在 `rootDir()` 内，否则判 `ESCAPED`，不进列表、不可勾选、不落盘 |
| 任意目录/后缀 | 合规性（`allowed_dirs` / `allowed_extensions` / `allow_mods`）只做提示与默认勾选，**不阻止下载**；默认三者都是「全放开」 |
| 半成品文件 | 只写 `.part`，校验通过才替换；失败删 `.part` |
| 覆盖丢失 | 默认先备份 `.bak` |
| 清单被篡改 | **已支持 Ed25519 签名**：`public_key` 非空即强制验签，`.sig` 缺失或验不过整份拒绝；留空则不验（兼容旧配置，日志会警告） |
| 远程代码 | `mods/` 可写等于可远程投喂 jar。缓解：不自动下载、要玩家点按钮、哈希校验、界面逐条列出目标路径 |

## 4.1 入口与勾选

| 入口 | 实现 |
| --- | --- |
| 标题屏幕 / 物品栏 | `fabric-screen-api-v1` 的 `ScreenEvents.AFTER_INIT`，在左下角加一个 80×20 的「资源助手」按钮（不用 Mixin，界面重建时自然重建） |
| 命令 | `ClientCommandRegistrationCallback`：`/caihong assets` 打开界面，`/caihong assets sync` 打开并立即下载默认勾选项（纯客户端命令，不需要权限） |
| 按键 | `open_key` 配置项，默认未绑定 |

勾选规则：默认只勾「合规 + 本地不存在」；「全选」勾所有待下载项；点到不合规项时状态行提示，但不拦。
下载只处理勾选项（`SyncJob` 现在接受任意 `List<Item>`，不再固定整份计划）。

## 5. 托管工具

`tools/assets-host/AssetsHost.java`，单文件零依赖，JDK 17 直接跑：

- `scan`：遍历目录算 SHA-1/大小，生成 `manifest.json`（可交给 Nginx/门户静态目录）
- `serve`：内嵌 HTTP，`/manifest.json` 现算（size+mtime 缓存），支持 `Range`、`ETag`/304、禁目录列表

之所以不用 Go/Node：服务器上跑 MC 必然有 JRE，单文件源码启动零部署成本。

## 6. 已知不做 / 待办

| 项 | 状态 |
| --- | --- |
| 断点续传 | **已支持**：客户端读到 `.part` 长度即发 `Range: bytes=N-`，206 追加、200 重写、416 删半成品重来；内容校验失败（长度/哈希）才丢弃，网络中断保留 |
| 清单签名 | 未做 |
| 自动启用资源包（改 `options.txt`） | 不做，避免动玩家设置 |
| 删除清单外文件 | `remove_unknown` 仅占位，未实现 |
| 多整合包冲突仲裁 | **不需要**：整合包各自是独立版本文件夹，本模组只碰 `gameDir`（=对应版本目录）内的文件，天然隔离 |
| 镜像地址 / 多清单合并 | 未做，单 `manifest_url` |
| 清单签名 | **已实现**：`keygen` 生成密钥、`--sign-key` 签名、客户端 `public_key` 验签（见 6.1） |

## 6.1 清单签名是什么（已实现）

清单是纯文本 JSON，任何人只要能改这条 URL 的响应（DNS 劫持、公共 WiFi 中间人、托管方账号被盗），
就能把 `path` 指到 `mods/xxx.jar` 并配一个自己算的 sha1——哈希校验在这里帮不上忙，因为**哈希也是他给的**。
签名要解决的是「这份清单确实是我发的」。

做法：托管工具生成清单时用私钥签名（ed25519），产出 `manifest.json` + `manifest.sig`；
客户端内置公钥，拉到清单后先验签，通过才解析。私钥留在服务器上，公开的是公钥，所以谁都能验、只有你能签。

落地方式：

| 端 | 做法 |
| --- | --- |
| 服务端 | `keygen --out priv.key` 生成 Ed25519 密钥对（私钥 PKCS#8 base64，公钥 X.509 base64） |
| 发布 | `scan`/`serve` 带 `--sign-key priv.key` → 产出 `manifest.json.sig`（64 字节签名 base64） |
| 客户端 | `public_key` 非空时先拉 `<manifest_url>.sig`，对清单**原始字节**验签，通过才解析 |

公钥可在配置文件或 ModMenu 设置页修改，支持整段 PEM 粘贴（自动去掉 `-----BEGIN-----` 行）。
签名模式下 `serve` 的清单版本号改为「文件数 + 最新 mtime」指纹，避免每次现算导致字节变化。

## 7. 验证

分服务端自测与客户端实机两层，逐条用例、判据、排错表都在
[`ASSETS_HELPER_TESTING.md`](ASSETS_HELPER_TESTING.md)。

最小闭环：`tools/assets-host/example/` + `serve` + 客户端填地址 → 下载 → 文件出现在
`versions/<版本>/` 对应路径。链路状态见 [`STATUS.md`](STATUS.md) 第 11 条。
