# ServerLang 兼容（控制台汉化）

> 对应仓库：`oolongmen-labs/serverlang`（服务端模组，`environment: server`，mod id `serverlang`）。
> 一句话：我们的命令文案从「硬编码中文」改成「key + 中文兜底」，装了 ServerLang 就自动注册
> `en_us` / `zh_cn` 两张表，控制台跟着 `/serverlang set <语言>` 走；没装则和以前完全一样，仍是中文。

## 1. 链路

```
命令实现 ──L10n.t(key, 中文兜底, args)──> Text(key + 兜底)
                                            │
                    ┌───────────────────────┴───────────────────────┐
            没装 ServerLang                                    装了 ServerLang
        客户端/服务端认不得 key                            启动时 L10n.registerIntoServerLang()
        → 显示中文兜底（原行为）                          → 注册 en_us / zh_cn 两张表
                                                          → 控制台按 /serverlang set 输出
```

| 环节 | 状态 | 证据 |
| --- | --- | --- |
| `L10n.t` 生成带兜底组件 | ✅ 已实现 | 三个模块各一份 `L10n` |
| 未装 ServerLang 时显示中文 | ✅ 实测 | 控制台 `caihong chat url` → `聊天室：http://localhost:8890/chat/` |
| 装了 ServerLang，`zh_cn` | ✅ 实测 | 同上，中文 |
| 装了 ServerLang，`en_us` | ✅ 实测 | `Chatroom: http://localhost:8890/chat/`、`This command can only be run in game by the player themselves (prevents execute spoofing)` |
| `serverlang missing` 无我们的 key | ✅ 实测 | 切语言后未见任何 `caihongcity.*` 缺失记录 |

## 2. 覆盖范围

| 覆盖 | 不覆盖 |
| --- | --- |
| `sendFeedback` / `sendError` 的玩家与命令方块回执 | SLF4J 日志（`LOGGER.info/warn`）——ServerLang 只钩 `MinecraftServer#sendMessage(Text)`，日志行不经过它，这是它的设计边界 |
| 控制台执行命令的输出 | 崩溃报告、异常栈、Fabric Loader 输出 |
| 语言：`en_us`、`zh_cn` | `zh_tw` 等其余语言 —— 会走 ServerLang 的 `fallbackLanguage`（默认 `en_us`） |

已有文案（共 17 条）：

| 模块 | key | 条数 |
| --- | --- | --- |
| 门户 | `caihongcity.portal.acct.*` | 14 |
| 聊天室 | `caihongcity.chatroom.url` | 1 |
| 地图 | `caihongcity.map.cmd.*` | 2 |

首次进服的双语欢迎语、OPanel 缺失提示这类**玩家侧**提示保持原样（它们本来就是中英各发一条），不参与注册。

## 3. 语言表放在哪（踩过的坑）

```
caihongcity-<模块>/src/main/resources/assets/<modid>/serverlang/en_us.json
caihongcity-<模块>/src/main/resources/assets/<modid>/serverlang/zh_cn.json
```

**不要**放在 `assets/<modid>/lang/`。实测：Fabric 专用服务端会把 mod 的 `lang/en_us.json` 载入服务器语言表，于是**没装 ServerLang 的服也会把中文换成英文**（我们第一版就掉进去了，日志里 `Chatroom: http://…` 而中文兜底根本没生效）。
放到 `serverlang/` 目录后，原版语言加载器不认识这个路径，只有 `L10n.registerIntoServerLang()` 会读它。

## 4. 怎么加一条新文案

1. 写代码：`source.sendError(L10n.t("acct.xxx", "中文兜底 %s", arg));`
2. 在模块的 `serverlang/en_us.json`、`zh_cn.json` 各加一条，key 为 `caihongcity.<模块>.acct.xxx`，占位符用 `%s`。
3. `./gradlew :caihongcity-<模块>:build`，进服跑 `/serverlang set en_us` 看一眼即可。

key 前缀与目录必须一致，`L10n.registerIntoServerLang()` 只注册带前缀的条目，前缀之外的不会外泄到别人的语言表。

## 5. 依赖关系

`fabric.mod.json` 里只写 `"recommends": {"serverlang": "*"}`，**不写 depends**：没装 ServerLang 完全正常，装了才多一层控制台语言。注册全程反射，构建期不需要 ServerLang 的 jar。

反射按下面的顺序适配，两个版本的 ServerLang 都能用：

| 步骤 | 做法 | 为什么 |
| --- | --- | --- |
| 找类 | 依次试 `com.lamian.serverlang.api.ServerLangApi`（0.2 起）、`io.github.railwayloverlm.serverlang.api.ServerLangApi`（0.1 及更早） | 对方换过一次包名，服务器不一定同步升级 |
| 找方法 | 先找 `registerAll(String, Map)`，没有再退回 `register(String, String, String)` | 一次交整张表，少几百次反射；老版本没有 `registerAll` |
| 读版本 | 反射读 `API_VERSION` 静态字段，写进日志 | 出问题时一眼看出对方是哪版 |
| 自检 | 注册完调用一次 `hasTranslation(language, key)`，返回 `false` 时 WARN | 注册被静默忽略时能立刻发现 |

注意 ServerLang 0.2 起是 Architectury 双端构建，**服务端装上它就必须同时装 Architectury API 9.2.14 的对应加载器版本**（Fabric 还要 Fabric API），否则 Loader 会因为 `architectury` 依赖不满足直接拒绝启动。这是它的硬依赖，不是我们的。

## 6. 复验命令

```bash
# 服务端 mods/ 里放：fabric-api、architectury-<ver>-fabric.jar（0.2 起必需）、serverlang-fabric-<ver>+mc1.20.1.jar、我们的模块
# config/serverlang.json 先设 {"language": "en_us", ...}
> caihong chat url
Chatroom: http://<地址>/chat/
> account create abc
This command can only be run in game by the player themselves (prevents execute spoofing)
> serverlang set zh_cn
> caihong chat url
聊天室：http://<地址>/chat/
> serverlang missing
（不应出现任何 caihongcity.* key）
```

把 `mods/serverlang-*.jar` 移走再跑一遍，输出应回到中文（兜底生效）。

## 7. 与 serverlang 最新接口对齐（2026-12-13，commit `ff5927b`，API 0.2）

这次是**破坏性变更**，我们的 `L10n` 已按新接口重写（三份代码同构，只差 key 前缀）：

| 变化 | 我们的处理 |
| --- | --- |
| 包名 `io.github.railwayloverlm.serverlang.api` → `com.lamian.serverlang.api`（中间还短暂叫过 `com.lamian.translation`） | 类名候选列表同时保留新旧两个包名，先新后旧；找得到旧包名就退化为旧行为，不会因为服务器没升级而失联 |
| `API_VERSION` 由 `0.1` 升到 `0.2` | 启动日志打出来：`已向 ServerLang（API 0.2）注册 28 条控制台文案（en_us, zh_cn）`。读不到版本写「未知」 |
| 删掉有歧义的 `translate(String language, String key, Object...)` 和定长 `translate(String, Object)` | 我们只调 `register` / `registerAll`，不碰 `translate`，无影响。以后要在代码里手动渲染，用 `translateIn(language, key, args)` |
| 新增 `registerAll(String language, Map<String,String>)` | 优先用它，一张表一次交过去；失败自动退回逐 key `register` |
| 新增 `send(CommandOutput, key, args...)`、`resolve(Text)`、`hasTranslation` | `hasTranslation` 拿来做注册自检；`send` 我们不用——回执照旧走 `Text` + 中文兜底，这样没装 ServerLang 时玩家看到的仍是中文 |
| 构建改成 Architectury 一份源码出 Fabric/Forge，`fabric.mod.json` 新增 `depends: {"architectury": "*"}` | 与我们无关（我们是 Fabric-only、只 `recommends`），但装它的时候要连 Architectury API 一起装 |

`register(key, language, pattern)` 的参数顺序没变，`fabric.mod.json` 的 mod id 仍是 `serverlang`，配置路径 `config/serverlang.json`、语言资源路径 `assets/<modid>/serverlang/*.json`、`/serverlang` 子命令也都没变，所以 `isModLoaded("serverlang")` 和语言表位置不用动。

语言表分层（README 原文）：API 注册 → `config/serverlang/lang/*.json` → 内置语言文件 → 动态 provider → 兜底语言（默认 `en_us`）→ 原始 key。我们的 17 条 key 都在第一层，控制台选 `zh_tw` 时会落到 `en_us` 兜底（显示英文），要繁体就再补一张 `zh_tw.json`。

复验（2026-12-13，`ff5927b` 自建 `serverlang-fabric-0.1.0+mc1.20.1.jar` + `architectury-9.2.14-fabric.jar`）：

```
启动日志  已向 ServerLang（API 0.2）注册 28 条控制台文案（en_us, zh_cn）   ← 门户
          已向 ServerLang（API 0.2）注册 2 条控制台文案（en_us, zh_cn）    ← 聊天室
          已向 ServerLang（API 0.2）注册 4 条控制台文案（en_us, zh_cn）    ← 地图
> serverlang set en_us
> caihong chat url      → Chatroom: http://localhost:8890/chat/
```

回退验证：把旧版（`0f0554c`，`io.github.railwayloverlm.serverlang.api`，没有 `registerAll`）换进 `mods/`，日志变成 `已向 ServerLang（API 0.1）注册 28 条…`，`caihong chat url` 依旧 `Chatroom: http://localhost:8890/chat/`，说明逐 key 分支也通。

## 8. 更早的一次对齐（2026-12-12，commit `0f0554c`）

那一版改的是查找顺序和几个重载：查找顺序变成「当前语言 → 动态 provider → 兜底语言 → 原始文本」；`en_us` 打包完整原版语言文件（6217 条）当最后兜底；修掉两参 `translate(key, arg)` 误绑。对当时的我们只有「`zh_tw` 落到 `en_us`」这一条实际影响，现已并入上一节。
