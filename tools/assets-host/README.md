# 资源托管工具（`tools/assets-host`）

单文件、零依赖，JDK 17 直接跑（不需要编译，也不需要 MC 服务端）：

```bash
# 只生成清单，交给 Nginx / 门户静态目录 / 任何 web 服务托管
java AssetsHost.java scan --dir ./assets --base-url https://assets.example.com/ --out ./manifest.json --mc 1.20.1

# 自己起一个只读 HTTP（8099），清单每次请求现算，改文件立即生效
java AssetsHost.java serve --dir ./assets --listen 8099
```

## 目录约定

`--dir` 指向「游戏目录的镜像」，子目录名就是清单里的 `path`：

```
assets/
├── resourcepacks/caihong-1.20.1.zip   → path "resourcepacks/caihong-1.20.1.zip"
├── mods/xxx-1.0.jar                   → path "mods/xxx-1.0.jar"
└── config/caihongcity-portal/proxy.json
```

文件名不做任何改写，CDN 想用哈希名的话，把文件重命名成哈希名、在清单里补 `name` 即可
（`name` 优先于 URL 名，这一版工具不自动填，手改或后续加 `--name-map`）。

## 签名（可选）

```bash
java AssetsHost.java keygen --out priv.key                 # 私钥写文件，公钥打印出来
java AssetsHost.java scan  --dir ./assets --sign-key priv.key   # 额外产出 manifest.json.sig
java AssetsHost.java serve --dir ./assets --sign-key priv.key   # 请求 /manifest.json.sig 时现签
```

私钥别提交到仓库、别放可被下载的目录。公钥是公开的，贴进客户端 `public_key` 即可。
签名模式下清单版本号由目录内容指纹决定（不用时间戳），否则每次现算的字节不同、签名一直变。

## 自带示例

`example/` 里有两个小文件和已生成的清单，起服务就能联调：

```bash
java AssetsHost.java serve --dir ./example --listen 8097
# 客户端 manifest_url 填 http://<服务器IP>:8097/manifest.json
```

想验证「改了文件客户端能不能认出来」，改 `example/resourcepacks/sample.txt` 任意一行即可。

## 参数

| 参数 | 说明 |
| --- | --- |
| `--dir` | 资源目录（必填） |
| `--base-url` | 清单里 `url` 的前缀；`serve` 省略时按请求的 `Host` 自动拼 |
| `--out` | `scan` 的输出路径，默认 `--dir` 下的 `manifest.json` |
| `--version` | 清单版本号，默认时间戳 |
| `--mc` | 给所有条目打 MC 版本标签，逗号分隔，可省略 |
| `--listen` | `serve` 的端口，默认 8099 |
| `--sign-key` | Ed25519 私钥文件；给了就产出/提供 `manifest.json.sig` |

## serve 的行为

- `GET /manifest.json`（或 `GET /`）→ 现算清单，按 `size + mtime` 缓存哈希，改文件不用重启
- 其他路径 → 只发真实存在的文件，禁止目录列表与 `..`
- 支持 `Range`（断点/分片）与 `ETag` / `If-None-Match`（304）
- 跳过 `manifest.json`、`*.part`、`*.bak`

## 安全提醒

清单能写 `mods/`（客户端已放行），谁控制这份清单，谁就能决定玩家装什么模组。
所以：清单只放自己的机器上、只走 HTTPS，别把 `--dir` 指到可被匿名上传的目录。