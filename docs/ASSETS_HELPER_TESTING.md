# 资源助手测试指南（caihongcity-assets）

分三层测，别混着来：

| 层 | 要证的事 | 谁来测 |
| --- | --- | --- |
| 服务端 | 托管工具算的哈希、给的清单、`Range`/`ETag`、签名都对 | `curl` + 本机，不需要游戏 |
| 客户端 | 界面能开、勾选对、文件真落到版本文件夹、越界被拒 | 真人进游戏 |
| 端到端 | 改了服务端文件，客户端能认出来并只下变的那几个 | 真人进游戏 |

---

## 一、五分钟冒烟（不用准备资源）

仓库自带一份可跑的最小资源：`tools/assets-host/example/`（两个小文件 + 已生成的清单）。

```bash
# 1) 起托管（端口随便挑一个没占用的）
cd tools/assets-host
java AssetsHost.java serve --dir ./example --listen 8097

# 2) 另一台机器/另一个终端验证服务端
curl -s http://<服务器IP>:8097/manifest.json
curl -s -o /dev/null -w "%{http_code} %{size_download}\n" http://<服务器IP>:8097/resourcepacks/sample.txt
```

客户端：

1. `caihongcity-assets-0.1.0.jar` 放进**客户端** `mods/`（服务端不要装）
2. 启动游戏 → 模组菜单（或界面「设置」）→ 填 `manifest_url` = `http://<服务器IP>:8097/manifest.json`，`public_key` 留空
3. 回主界面，左下角点「资源助手」→ 列表里两条都该是 `[缺失]` 且已勾选
4. 点「下载所选」→ 进度走完，状态行显示「下载 2 个，失败 0 个」
5. 游戏目录里应该有：
   - `.minecraft/versions/<版本>/resourcepacks/sample.txt`
   - `.minecraft/versions/<版本>/config/caihongcity-assets-example/demo.json`

第 5 步就是**最重要的一条判据**：文件要落在**当前版本文件夹**里。没开版本隔离的话根目录就是 `.minecraft/` 本身，出现 `versions/<版本>/` 才对。

---

## 二、服务端自测（不需要游戏）

```bash
cd tools/assets-host

# 清单与哈希：两次 scan 的 sha1 必须一致
java AssetsHost.java scan --dir ./example --out /tmp/a.json
java AssetsHost.java scan --dir ./example --out /tmp/b.json
diff <(grep -o '"sha1": "[0-9a-f]*"' /tmp/a.json) <(grep -o '"sha1": "[0-9a-f]*"' /tmp/b.json)

# Range：应当返回 206 且只给请求的那几个字节
java AssetsHost.java serve --dir ./example --listen 8097 &
curl -s -r 0-9 -o /tmp/head.bin -w "status=%{http_code} bytes=%{size_download}\n" http://127.0.0.1:8097/resourcepacks/sample.txt

# 越界与目录列表：都应 404
curl -s -o /dev/null -w "%{http_code}\n" "http://127.0.0.1:8097/../priv.key"
curl -s -o /dev/null -w "%{http_code}\n" "http://127.0.0.1:8097/"

# 签名：keygen → 带 --sign-key 起服务 → 独立程序验签
java AssetsHost.java keygen --out /tmp/priv.key
java AssetsHost.java serve --dir ./example --listen 8097 --sign-key /tmp/priv.key &
curl -s http://127.0.0.1:8097/manifest.json      -o /tmp/m.json
curl -s http://127.0.0.1:8097/manifest.json.sig  -o /tmp/m.sig
```

验签用任意 Ed25519 实现（Java 自带即可）：

```java
byte[] data = Files.readAllBytes(Path.of("/tmp/m.json"));
byte[] sig  = Base64.getDecoder().decode(Files.readString(Path.of("/tmp/m.sig")).trim());
PublicKey key = KeyFactory.getInstance("Ed25519")
        .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode("<keygen 打印的公钥>")));
Signature s = Signature.getInstance("Ed25519");
s.initVerify(key); s.update(data);
System.out.println(s.verify(sig));   // true
```

再改 `m.json` 里任意一个字符重验，必须是 `false`。

---

## 三、客户端用例

> 每条都记下「证据」：日志行（`logs/latest.log` 搜 `CaihongAssets`）、界面文字、磁盘路径。
> 版本隔离测试建议另建一个 `.minecraft/versions/123/` 玩一次，确认文件落在 `123/` 里面。

### T1 清单加载

- 前置：`manifest_url` 已填，`startup_mode=manifest_only`
- 步骤：启动客户端
- 预期：日志 `资源清单已就绪：版本 …，N 个文件`；不产生任何下载
- 反例：地址错 → 日志 `拉取清单失败：…`，界面状态行红字显示原因，游戏不受影响

### T2 三个入口

| 入口 | 预期 |
| --- | --- |
| 标题屏幕左下角「资源助手」 | 打开「彩虹市 · 下载文件」 |
| 进世界后物品栏界面左下角同名按钮 | 同上，且不暂停游戏（`shouldPause=false`） |
| `/caihong assets` | 同上；`/caihong assets sync` 打开后自动开始下载 |
| 按键（`open_key` 设成 `K`） | 按 K 打开 |

### T3 默认勾选

- 预期：只有「合规 + 本地不存在」的项被勾上；`[不同]`、`[一致]` 项默认不勾
- 判据：标题下「已选 N 个 / 待下载 M 个」里 N 等于缺失且合规的条数

### T4 下载与落盘

- 步骤：勾好 → 点「下载所选」
- 预期：逐条进度；完成后「下载 N 个，失败 0 个」；文件出现在版本文件夹对应路径
- 判据：`sha1sum <文件>` 与清单里的 `sha1` 一致（Windows 用 `certutil -hashfile <文件> SHA1`）

### T5 幂等（第二次不该再下）

- 步骤：再点一次「重新拉取清单」→ 看列表
- 预期：全部 `[一致]`（若开了 `show_same`），待下载 0 个；点下载提示「没有勾选任何文件」

### T6 变更只下变了的那条

- 步骤：服务端改 `example/resourcepacks/sample.txt` → 重新 `scan`（`serve` 模式则不用，现算）→ 客户端「重新拉取清单」
- 预期：只有那条变 `[不同]`，其余仍 `[一致]`；下载后回 `[一致]`
- 判据：未改的文件 `mtime` 不变（说明没被重写）

### T7 断点续传

- 步骤：找一个几十 MB 的文件加进 `example/` → 重新 `scan` → 客户端开始下载 → 中途**断网或直接杀进程**
- 预期：目标目录留下 `<文件名>.part`；重开客户端/重新点下载，日志出现 `从 N 字节处续传：<路径>`，N 等于 `.part` 现有大小
- 判据：完成后哈希一致；`.part` 消失
- 前提：服务端支持 `Range`（本仓库 `serve` 支持；nginx 默认也支持）

### T8 签名

| 场景 | 预期 |
| --- | --- |
| `public_key` 为空 | 不验签，正常加载，日志无「签名校验通过」 |
| `public_key` = `keygen` 的公钥，服务端 `--sign-key` | 日志 `清单签名校验通过（公钥 xxxx…）` |
| 改了 `manifest.json` 一个字节（服务端直接手改文件） | 日志 `清单签名校验失败，拒绝使用`，界面红字，列表为空 |
| 公钥填了但服务端没 `.sig` | 同上，报 `HTTP 404`，不加载清单 |
| 公钥乱填 | 设置页保存时就提示「签名公钥不是合法的 base64」 |

### T9 越界必须被拒（**重点**）

手工造一份清单，把 `path` 写成越界值：

```json
{"version":"t","files":[
  {"path":"../evil.txt","sha1":"0000000000000000000000000000000000000000","size":1},
  {"path":"C:/Windows/evil.txt","sha1":"0000000000000000000000000000000000000000","size":1}
]}
```

- 预期：第一份清单**整份解析失败**（`..` 在解析阶段就被拒），界面红字；换成 `saves/x.dat` 这种「在版本文件夹内但目录奇怪」的路径，则应正常出现在列表（默认合规范围是全放开）
- 判据：游戏目录外层**绝对不能**出现 `evil.txt`

### T10 不合规只提示、不拦

- 步骤：设置页把「允许写入 mods/」关掉 → 清单里有 `mods/xxx.jar` → 列表里该行前缀出现 `⚠`
- 预期：点选该行，状态行黄字提示「…不在合规范围内…仍可下载」；点「下载所选」照样下载
- 判据：`mods/xxx.jar` 真的落盘；重启游戏后模组被加载（记得先备份存档）

### T11 版本过滤

- 步骤：清单条目 `mc: ["1.20.4"]`，客户端是 1.20.1
- 预期：该条 `[跳过]`（需开 `show_skipped` 才可见），不下载、不报错

### T12 设置页与配置生效

- 步骤：改 `threads=1`、`timeout=5`、`open_key=K`、`language=en_us` → 保存
- 预期：`config/caihongcity-assets/config.json` 立即更新；界面文案变英文；按 K 能开界面；重新拉清单用的是新超时
- 附加：直接手改配置文件再重启，值应生效；写非法值（`threads=99`）应被夹回上限

---

## 四、判据速查

| 现象 | 看哪里 |
| --- | --- |
| 清单有没有拉成功 | `logs/latest.log` 搜 `资源清单已就绪` / `拉取清单失败` |
| 文件下到哪了 | 版本文件夹（`.minecraft/versions/<版本>/` 或 `.minecraft/`）下对应相对路径 |
| 是不是真的增量 | 未变文件 `mtime` 不变、无 `.bak` 生成 |
| 是不是真续传 | 日志 `从 N 字节处续传`；`.part` 大小递增 |
| 备份策略 | `backup_keep=1` → `<文件>.bak`；>1 → `<文件>.bak.20261212-153000` |
| 越界有没有被拦住 | 界面底部「另有 N 条越过版本文件夹的条目已被拒绝」；磁盘外层无新文件 |

## 五、排错

| 症状 | 多半是 |
| --- | --- |
| 界面一直「清单还没有加载好」 | `manifest_url` 空 / 服务器 404 / 防火墙挡了端口 |
| 全部 `[跳过]` | 清单 `mc` 与本机版本不匹配（注意是 `1.20.1` 而不是 `1.20`） |
| 一直显示 `[不同]` 且反复重下 | 服务端每次生成的字节不同（如清单里塞了时间戳）；或文件名大小写不一致 |
| 下到一半 `[失败]`，报「哈希不符」 | 服务端文件在下载途中被改；重新 `scan` 后重试 |
| 签名一直失败 | 公钥不是 `--sign-key` 那一把；或改用 `scan` 生成的静态 `.sig` 但清单被手改过 |
| 下载了模组但游戏里没有 | `mods/` 需要**重启游戏**才加载；界面结束时会提示 |
| 开了版本隔离却找不到文件 | 文件在 `versions/<版本>/` 里，不在 `.minecraft/` 根下 |

## 六、自测记录（每次发版前填）

| 用例 | 环境（客户端版本 / 服务端 OS） | 结果 | 备注 |
| --- | --- | --- | --- |
| T1–T5 | | | |
| T6–T7 | | | |
| T8 | | | |
| T9–T11 | | | |
| T12 | | | |