# 彩虹市：资源助手（`caihongcity-assets`）

**只装客户端**的补资源工具：启动时读一份远端 JSON 清单，玩家按一下按钮，只把「缺失」和「内容不同」的文件补上（资源包、光影、配置、模组都行）。

- 启动只拉清单（几 KB），**不自动下载任何资源**；资源由玩家点「同步资源」触发
- 比对用 SHA-1，一致的文件一个字节都不动
- 下载先写 `.part`，校验长度与哈希通过才替换；覆盖前按配置留 `.bak`
- 落盘位置限定在配置的白名单目录内，`..`、绝对路径、越界一律拒绝
- 装了《模组菜单》可直接在游戏里改配置；没装就从界面右上「设置」进

## 配置

`config/caihongcity-assets/config.json`（相对当前游戏目录；版本隔离开启时就是 `versions/<版本>/`）。
全部键都能在《模组菜单》或界面「设置」（三页）里改，保存即生效。

**常用**

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `manifest_url` | 空 | 清单 JSON 地址；为空时不会下载任何东西 |
| `public_key` | 空 | 清单签名公钥（X.509 base64）；留空＝不验签，填了就一定验 |
| `root` | `.` | 落盘根目录，`.`＝当前游戏目录 |
| `startup_mode` | `manifest_only` | `manifest_only` 只拉清单 / `check_only` 拉清单并自动比对（不下载）/ `manual` 都不做 |
| `language` | `zh_cn` | 界面语言 `zh_cn` / `en_us` |

**网络与下载**

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `threads` | `3` | 并发下载数，1–8 |
| `timeout_seconds` | `20` | 连接/读取超时，5–600 |
| `max_retries` | `3` | 单条失败重试次数，1–10 |
| `retry_backoff_ms` | `600` | 重试退避基数（第 n 次等 n×该值，上限 10s） |
| `proxy_url` | 空 | HTTP 代理，如 `http://127.0.0.1:7890`；空＝直连 |
| `backup_before_overwrite` | `true` | 覆盖前备份 |
| `backup_keep` | `1` | 备份份数：0 不备份、1 单个 `.bak`、>1 带时间戳 `.bak.时间` 并只留最近 N 份 |
| `cleanup_part` | `true` | 启动时清理过期残留 `.part` |
| `part_keep_days` | `7` | 残留 `.part` 保留天数，0＝全清 |

**安全与界面**

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `allowed_dirs` | `resourcepacks/`、`shaderpacks/`、`config/`、`defaultconfigs/`、`mods/` | 允许写入的目录白名单，不在表内标 `[禁止]` |
| `allowed_extensions` | `.jar`、`.zip`、`.json`、`.toml`、`.cfg`、`.txt`、`.properties`、`.nbt`、`.dat`、`.png`、`.mcmeta`、`.lang` | 允许的后缀；空数组＝不限制 |
| `allow_mods` | `true` | 关掉后即使 `allowed_dirs` 里有 `mods/` 也不许写 |
| `open_key` | 空 | 打开界面的按键，写 `K`、`F7`、`right_shift` 都行；空＝未绑定（仍可在原版按键绑定里设） |
| `show_same` | `false` | 列表是否显示 `[一致]` 项 |
| `show_skipped` | `false` | 列表是否显示 `[跳过]`（版本不适用）项 |
| `max_rows` | `12` | 列表行数，4–30 |
| `remove_unknown` | `false` | 预留：清单外文件是否清理，当前不启用 |

## 清单格式

```json
{
  "version": "2026-12-12.1",
  "base_url": "https://assets.example.com/",
  "files": [
    {"path": "resourcepacks/caihong-1.20.1.zip", "name": "caihong-1.20.1.zip",
     "url": "9f3c1a2b.zip", "sha1": "6702…40位…", "size": 200000, "mc": ["1.20.1"]}
  ]
}
```

- `path`：目标位置，相对当前游戏目录。以 `/` 结尾表示目录，此时必须给 `name`
- `name`：可选，**清单里的名字优先于 URL 里的名字**（CDN 用哈希名、本地用可读名）
- `url`：可选，相对 `base_url` 或写绝对地址；省略时按 `path` 拼
- `sha1`：必填，40 位小写十六进制；缺了整份清单拒绝
- `size`：可选，给了就多校验一次长度
- `mc`：可选，适用版本列表；与本机不符的条目直接跳过

## 清单签名

清单里的 `sha1` 也是清单给的，所以能改清单的人可以顺手把 `path` 指向 `mods/xxx.jar`——哈希拦不住。签名解决的是「这份清单确实由我发布」。

- 服务端：`java AssetsHost.java keygen --out priv.key` 生成一对 Ed25519 密钥，私钥留在服务器，公钥贴进客户端
- 发布：`scan`/`serve` 带 `--sign-key priv.key`，会额外产出 `manifest.json.sig`（对清单原始字节签名，64 字节 base64）
- 客户端：`public_key` 填公钥后，先拉 `<manifest_url>.sig` 验签，通过才解析；`.sig` 缺失或验不过直接报错，不加载清单
- 换钥要改客户端配置（ModMenu 里填也行），旧签名立即失效

## 界面状态

`[缺失]` 本地没有 → 下载；`[不同]` 哈希不一致 → 下载；`[一致]` 不动；
`[禁止]` 目标路径不在目录白名单或后缀白名单 → 不下载；`[跳过]` 本机版本不适用。

`mods/` 下新下载的文件要**重启游戏**才生效，完成后界面会提示。

## 边界

- 不做签名校验，内容可信度取决于托管方（建议只在 HTTPS 上放清单）
- 支持断点续传：中断后保留 `<文件名>.part`，下次从这个长度用 `Range` 接着下（服务器不支持 Range 时自动从头重来）；文件下完但哈希不符才删掉重下
- 不改 `options.txt`：资源包下载后仍需在游戏里手动启用

## 构建

```bash
./gradlew :caihongcity-assets:build
```

托管清单用同仓库的 [`tools/assets-host`](../tools/assets-host/README.md)。