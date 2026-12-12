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
└─ 线程池（默认 3）逐项：GET → .part → 校验 size + sha1 → .bak → 原子替换
   失败重试 1 次；mods/ 有改动 → 结束提示需重启
```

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
| 任意目录写入 | `allowed_dirs` 白名单（默认 `resourcepacks/`、`shaderpacks/`、`config/`、`defaultconfigs/`、`mods/`），不在表内标 `BLOCKED` |
| 半成品文件 | 只写 `.part`，校验通过才替换；失败删 `.part` |
| 覆盖丢失 | 默认先备份 `.bak` |
| 清单被篡改 | **未做签名**。当前靠 HTTPS；后续可加 ed25519 + 客户端内置公钥 |
| 远程代码 | `mods/` 可写等于可远程投喂 jar。缓解：不自动下载、要玩家点按钮、哈希校验、界面逐条列出目标路径 |

## 5. 托管工具

`tools/assets-host/AssetsHost.java`，单文件零依赖，JDK 17 直接跑：

- `scan`：遍历目录算 SHA-1/大小，生成 `manifest.json`（可交给 Nginx/门户静态目录）
- `serve`：内嵌 HTTP，`/manifest.json` 现算（size+mtime 缓存），支持 `Range`、`ETag`/304、禁目录列表

之所以不用 Go/Node：服务器上跑 MC 必然有 JRE，单文件源码启动零部署成本。

## 6. 已知不做 / 待办

| 项 | 状态 |
| --- | --- |
| 断点续传 | 未做；`serve` 端已支持 `Range`，客户端后续接入即可 |
| 清单签名 | 未做 |
| 自动启用资源包（改 `options.txt`） | 不做，避免动玩家设置 |
| 删除清单外文件 | `remove_unknown` 仅占位，未实现 |
| `state.json` 的 owner/冲突仲裁 | 未做（多整合包共用 `resourcepacks/` 时会互相覆盖，需要时再加） |
| 镜像地址 / 多清单合并 | 未做，单 `manifest_url` |

## 7. 实机验证清单

1. 起 `serve`，客户端填 `http://<服务器>:8099/manifest.json`，重启客户端 → 日志出现「资源清单已就绪」
2. 打开界面 → 列表显示 `[缺失]`，点「同步资源」→ 文件出现在 `resourcepacks/`
3. 再点一次 → 全部 `[一致]`，无下载动作
4. 服务端改一个文件重扫 → 客户端重新拉清单 → 该条变 `[不同]`，下载后回 `[一致]`
5. 清单里塞一条 `path: "../../evil.txt"` → 整份清单解析失败并提示
6. 清单里塞一条 `path: "saves/x.dat"` → 显示 `[禁止]`，不落盘