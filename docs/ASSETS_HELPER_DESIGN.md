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
| 常用 | `manifest_url`、`public_key`、`root`、`startup_mode`（只拉清单/拉清单并比对/都不做）、`language` |
| 网络与下载 | `threads`、`timeout_seconds`、`max_retries`、`retry_backoff_ms`、`proxy_url`、`backup_before_overwrite`、`backup_keep`、`cleanup_part`、`part_keep_days` |
| 安全与界面 | `allowed_dirs`、`allowed_extensions`、`allow_mods`、`open_key`、`show_same`、`show_skipped`、`max_rows` |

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
| 任意目录写入 | `allowed_dirs` 白名单（默认 `resourcepacks/`、`shaderpacks/`、`config/`、`defaultconfigs/`、`mods/`）+ `allowed_extensions` 后缀白名单 + `allow_mods` 独立开关，任一不满足即 `BLOCKED` |
| 半成品文件 | 只写 `.part`，校验通过才替换；失败删 `.part` |
| 覆盖丢失 | 默认先备份 `.bak` |
| 清单被篡改 | **已支持 Ed25519 签名**：`public_key` 非空即强制验签，`.sig` 缺失或验不过整份拒绝；留空则不验（兼容旧配置，日志会警告） |
| 远程代码 | `mods/` 可写等于可远程投喂 jar。缓解：不自动下载、要玩家点按钮、哈希校验、界面逐条列出目标路径 |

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

## 7. 实机验证清单

1. 起 `serve`，客户端填 `http://<服务器>:8099/manifest.json`，重启客户端 → 日志出现「资源清单已就绪」
2. 打开界面 → 列表显示 `[缺失]`，点「同步资源」→ 文件出现在 `resourcepacks/`
3. 再点一次 → 全部 `[一致]`，无下载动作
4. 服务端改一个文件重扫 → 客户端重新拉清单 → 该条变 `[不同]`，下载后回 `[一致]`
5. 清单里塞一条 `path: "../../evil.txt"` → 整份清单解析失败并提示
6. 清单里塞一条 `path: "saves/x.dat"` → 显示 `[禁止]`，不落盘
7. 下载大文件时中途断网/杀进程 → 留下 `*.part`；重开后日志出现「从 N 字节处续传」，完成后哈希一致