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

`fabric.mod.json` 里只写 `"recommends": {"serverlang": "*"}`，**不写 depends**：没装 ServerLang 完全正常，装了才多一层控制台语言。注册走反射（`Class.forName` + `getMethod("register", String, String, String)`），所以构建期不需要 ServerLang 的 jar。

## 6. 复验命令

```bash
# 服务端 mods/ 里放：fabric-api、serverlang-<ver>+mc1.20.1.jar、我们的模块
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

## 7. 与 serverlang 最新接口对齐（2026-12-12，commit `0f0554c`）

对方这次改的是**查找顺序和几个重载**，`register(String key, String language, String pattern)` 签名没变，所以我们不用改代码；但有三点要知道：

| 变化 | 对我们的影响 |
| --- | --- |
| 查找顺序改为「当前语言 → 动态 provider → 兜底语言 → 原始文本（`Text` 自带 fallback）」 | 我们注册的 `en_us` / `zh_cn` 两张表位置不变；控制台选 `zh_tw` 这类我们没注册的语言时，会先落到 `fallbackLanguage`（默认 `en_us`）→ 显示英文，而不是中文兜底。要繁体就再补一张 `zh_tw.json`，逻辑不用动 |
| `en_us` 现在打包完整原版语言文件（6217 条）当最后兜底 | 我们的 key 不在原版里，所以「没注册成功」时仍会走到 `Text` 的中文兜底，不会被它吃掉 |
| 新增 `translateIn(...)`、修掉两参 `translate(key, arg)` 误绑到 language-first 重载返回 null 的问题 | 我们只调 `register`，不碰 `translate`，无影响；以后若要在代码里手动渲染文案，用 `translateIn` 或单参版本，别写 `translate("a", "b")` |

复验（用 `0f0554c` 构建、2026-12-12 测试服）：

```
> caihong chat url      → Chatroom: http://localhost:8890/chat/          （en_us）
> account create x      → This command can only be run in game by the player themselves (prevents execute spoofing)
> serverlang missing    → No missing translation keys recorded since startup.
> serverlang set zh_cn
> caihong chat url      → 聊天室：http://localhost:8890/chat/
> account create x      → 该命令只能在游戏内由玩家本人执行（防止 execute 冒充）
```

`API_VERSION` 仍是 `0.1`，我们的反射只按方法名 + 三个 `String` 参数匹配，对方加方法不影响。
