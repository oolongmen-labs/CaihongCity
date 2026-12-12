# 彩虹市命令规范（Command Spec）

本仓库的命令按本文档统一命名。现有实现：`/caihongmap`（地图，`/caihongtransit` 为别名）；网页账号是唯一的根命令例外（见文末）。

## 一、唯一根命令

```
/caihong <module> <verb> [args...]
```

- 根命令固定 `caihong`，简写别名 `/chc`；**不**为每个模块单独抢根命令（`/currency`、`/projector` 这类通用名会和别的模组撞车）。
- `<module>` 用子项目的短名，与 `settings.gradle` 的 `include` 一一对应，去掉 `caihongcity-` 前缀：

| 子项目 | 命令模块名 | 状态 |
| --- | --- | --- |
| `caihongcity-currency` | `currency` | 已有物品，命令待补 |
| `caihongcity-projector` | `projector` | 已有方块，命令待补 |
| `caihongcity-map` | `map` | 已有 `/caihongmap`（`/caihongtransit` 为兼容别名） |
| `caihongcity-transit` | `transit` | 骨架，命令待玩法落地 |
| `caihongcity-chatroom` | `chat` | 已有 `/caihong chat url`（显示聊天网页地址） |
| `caihongcity-assets` | `assets` | 已有 `/caihong assets`（客户端命令，开下载界面） |

- 为什么不用一模块一根命令：`/help` 能集中成一组、权限在一处声明、命令方块里前缀统一、i18n 前缀统一。

## 二、词的顺序与命名

**动词前置**，沿用原版语义，不自造动词：

`give` / `take` / `set` / `get` / `clear` / `list` / `grant` / `reload`

例外的形态：**纯客户端**命令（如 `/caihong assets`）只在客户端注册，服务端不认识，也不需要权限——它只开界面，不改世界。

顺序固定为 **操作对象 → 主体 → 修饰**：

```
/caihong currency give <targets> <count> [denom]     ← 谁 → 多少 → 面额
/caihong projector set <pos> <location>              ← 哪个方块 → 图在哪
```

命名细则：

- 全小写，单词用下划线（与原版 `setblock` 一致，不用驼峰）；
- 模块名、动词名**不缩写**（`projector` 不写 `proj`）；
- 名词用单数（`player` 不是 `players`，选择器参数名除外）。

## 三、参数类型（Brigadier 内建，不自己造）

| 参数 | 类型 | 说明 |
| --- | --- | --- |
| 目标玩家 | `EntityArgument.players()` | 支持 `@a`、`@p`、`Steve` |
| 坐标 | `BlockPosArgument.blockPos()` | 支持 `~ ~ ~` 相对坐标 |
| 数量 | `IntegerArgumentType.integer(1)` | 只在末尾才用 `greedyString` |
| 面额 | 字面量（literal） | 不用 int：`1/5/10/20/50/100` 与 `Denominations` 阶梯逐值对应，打错直接被补全拦住 |
| 图片位置 | `StringArgumentType.greedyString()` | 放参数最后一位，避免 `pack:ns:path` 里的冒号被当分隔符 |

**面额用字面量而不是整数**是刻意的：面额阶梯是 `100/50/20/10/5/1`，阶梯外的值在彩虹币和钢云纪元两边都算 0 值。让 Tab 补全直接给合法值，比事后校验报错友好。

## 四、权限

| 场景 | 权限等级 | 例子 |
| --- | --- | --- |
| 查自己 | 0 | `/caihong currency balance` |
| 改自己状态 | 0 | （钱包取出走 GUI，不开命令） |
| 改他人 / 改世界 | 2（OP） | `/caihong currency give @a 100`、`/caihong projector set` |
| 调试/测试专用 | 3 | `/caihong debug ...` |

统一用 `requires(src -> src.hasPermissionLevel(n))`，不在方法体里再判一次。

## 五、反馈与返回值

- 全部走 `Component.translatable`，key 格式：`command.caihongcity.<module>.<verb>.<result>`
  例：`command.caihongcity.currency.give.success`、`command.caihongcity.projector.set.rejected_scheme`
- 颜色：成功 `green`，失败 `red`，说明性信息 `gray`；**不拼接裸字符串**，避免翻译断裂。
- 成功时必须 `return <变更数量>`，失败 `return 0`——命令方块靠这个判断成败，返回 0 会被当成执行失败。
- 失败必须带原因，不许静默：非法协议、超距、坐标没有方块实体，各自一个 key。

## 六、服务端等效测试命令（本项目硬要求）

按"玩家操作链路逐条实现"的推进方式，GUI 上的每一个写操作，服务端都要有一条**同构**命令可以复现，用于我在服务端验收、也用于你排障：

| 客户端操作 | 等效命令 |
| --- | --- |
| 投影仪 GUI 里保存图片位置 | `/caihong projector set <pos> <location>` |
| 打开 GUI 看当前图 | `/caihong projector get <pos>` |
| 清空图片 | `/caihong projector clear <pos>` |

约定：

- 等效命令走**和 GUI 完全相同的服务端处理路径**（同一个写入方法、同一套校验），不是另写一份逻辑——否则测出来的不算数；
- 所有会落盘的命令支持末位 `dryrun` 字面量：只跑校验、返回"将会怎样"，不写存档。
  例：`/caihong projector set ~ ~ ~ pack:caihongcity_projector:textures/slides/a.png dryrun`
- 校验失败时的错误 key 与 GUI 侧共用，保证"命令被拒"和"GUI 被拒"是同一句话。

## 七、MTR 相关

`caihongcity-map` 基于 MTR 做线路图页面，但 **MTR 自己的 `/mtr` 根命令不动**：我们的东西一律挂在 `/caihong transit` 下，避免和上游冲突、也方便上游升级时对账。

## 八、已定命令表

### currency

```
/caihong currency balance [<player>]                  查余额（缺省查自己）
/caihong currency give <targets> <count> [denom]      发钱，denom 缺省 100
/caihong currency take <targets> <count> [denom]      回收（会把阶梯外面额按 0 值处理）
/caihong currency grant <targets>                     首次发放（幂等，已发过的不重复给）
```

### projector

```
/caihong projector set <pos> <location>               写图片位置（等价于 GUI 保存）
/caihong projector get <pos>                          读当前图片位置与尺寸参数
/caihong projector clear <pos>                        清空
/caihong projector list [<radius>]                    列出附近所有投影仪及其状态
```

### transit（待建，占位）

```
/caihong transit ...
```

### debug

```
/caihong debug packet <pos> <location>                以玩家身份发一个更新包，测服务端校验
/caihong debug dump <pos>                             打印方块实体完整 NBT
```

`debug` 分支权限 3，正式发布时可整体关掉（保留代码，注册时按配置跳过）。

## 九、迁移说明

现有两个子项目**没有命令**，因此本规范落地时不需要任何重命名或兼容层；新增命令即为最终形态。


## 例外：网页账号 `/account`

`caihongcity-portal` 的账号命令固定在根 `/account`，不放进 `/caihong`：

```text
/account create <密码>
/account change <旧密码> <新密码>
```

原因：这是玩家账号操作，不归属某个玩法模块；且聊天栏提示要尽量短。两条命令都只允许玩家本人直接输入，
控制台、命令方块与 `execute as` 会被拒绝；执行后仍需在浏览器完成身份验证。
