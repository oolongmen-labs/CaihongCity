# 彩虹市货币面值 API（CurrencyApi）

> **⚠️ 已作废（2026-12-27）**：钢云纪元取消了与彩虹市的货币兼容，彩虹市是把彩虹币改成「抽象数据」而非物品的创造模式整合包，货币模块已清空为**展品态**——`api/CurrencyApi`、`compat/SteelCloudCompat`、`FirstJoinGrant` 全部删除，下面记录的 API 与跨模组契约**不存在了**，只作历史参考。现存物品与钱包仅供展览，NBT 结构未变所以旧存档照旧可用。

本子项目提供两样东西：彩虹币物品（`caihongcity:chb`）与钱包（`caihongcity:wallet`），以及一个可以在独立运行时定义“物品面值”的 API。

## 一、面额阶梯（与钢云纪元逐值对齐）

阶梯固定为 **100 / 50 / 20 / 10 / 5 / 1**（降序），代码里是 `CurrencyApi.DENOMINATION_LADDER`，必须与钢云纪元 `RainbowCurrency.LADDER` 完全一致。

- 物品栈 NBT 里放 `Denomination=<int>`；面额相同才堆叠——`ItemStack.canCombine` 用 `Objects.equals` 比较 NBT，不同面额的纸币天然不叠。
- 物品的“默认面额”（新造一张时的缺省值，彩虹币 = 100）由 `CurrencyApi.register(itemId, defaultValue)` 登记，且必须落在阶梯内。
- `CurrencyApi.create(...)` 只接受阶梯内的面额，其它值直接 `IllegalArgumentException`，避免产出钢云读不懂的纸币。
- `denominationOf(...)` 读 NBT；NBT 写了阶梯外的值时返回 **0**，不回退默认值。这与钢云 `CurrencySpec#denominationValueOf` 同口径：一张野面额纸币在两边都算 0 值，不会出现两套解释。

取面额的唯一入口：

```java
int d = CurrencyApi.denominationOf(stack);              // 优先 NBT，其次默认值，非货币或阶梯外返回 0
ItemStack note = CurrencyApi.create(CurrencyItem, 50, 3); // 造 3 张面额 50（面额必须在阶梯内）
long value = CurrencyApi.totalValue(note);              // 50 × 3
boolean ok = CurrencyApi.isAllowedDenomination(33);     // false
```

> 要新增面额，必须两边同时改：彩虹市 `CurrencyApi.DENOMINATION_LADDER` 与钢云纪元 `RainbowCurrency.LADDER`。只改一边，另一边会把该面额当成 0。

## 二、和钢云纪元的关系：装了就不启用

`CurrencyApi.isStandalone()` 在启动时按 `FabricLoader.isModLoaded("steelcloud-core")` 判一次：

| 环境 | 面额权威 | 行为 |
| --- | --- | --- |
| 只装彩虹市 | `CurrencyApi` | 按 NBT 定义面额，独立结算 |
| 装了钢云纪元 | `steelcloud-core` 的 `CurrencyService` | `CurrencyApi` 停用（`isStandalone()` 为 false），彩虹市只保留物品与钱包容器 |

物品 id 两边完全一致（`caihongcity:chb`）：装了彩虹市，钢云纪元不再重复注册（重复 id 会崩 Registry）。彩虹市这边也做了对称保护——注册前先 `Registries.ITEM.get(id)`，若该 id 已被注册则复用，绝不重复注册。

### 初始化顺序与 CurrencySpec 补注册

钢云的 `RainbowCurrency.register()` 在它自己的 `onInitialize()` 里读 `Registries.ITEM.get(caihongcity:chb)`；Fabric 不保证模组初始化顺序，钢云先跑时会读到 AIR、记一条 WARN 后直接返回，**连 CurrencySpec 都不注册**（彩虹币在钢云经济里静默失效：钱包存不进、余额恒 0）。

彩虹市为此加了 `com/.../compat/SteelCloudCompat`：

1. 模组初始化末尾试一次——若钢云已完成初始化且 `caihongcity:chb` 的 CurrencySpec 缺席，按钢云公开 API 补注册；
2. `SERVER_STARTING` 再兜一次，覆盖“钢云后初始化”的情况；
3. 已存在则跳过，绝不覆盖钢云自己的定义。

实现用反射而不是编译期依赖：彩虹市对钢云必须是可选依赖（不装也能独立跑）。任何失败只记日志，不影响启动。

## 三、钱包数据格式

`WalletItem` 的 NBT 与钢云 `SteelWalletItem` 共用同一个结构（条目多一个 `currency`）：

```
Contents: [
  { currency: "caihongcity:chb", id: "caihongcity:chb", denom: 100, count: 50 },
  { currency: "caihongcity:chb", id: "caihongcity:chb", denom: 50,  count: 3  }
]
```

- 按 (物品 id, 面额) 分组，同 id 不同面额是两条记录；
- `currency` = 货币 id，本模组里与物品 id 相同（`caihongcity:chb`），与钢云条目字段对齐，两个钱包内容语义一致；
- 读到旧格式（缺 `currency`）时仍按 (id, denom) 匹配，并在下次写入/合并时补齐该字段；
- 余额 = Σ denom × count；旧数据缺 `denom` 时回退物品默认面额；
- 容量无限；`deposit` / `withdraw` / `balance` / `countOf` / `describeContents` 都是静态工具方法，供支付求解器和界面复用。

### 钱包界面（9×3 箱格）

普通右键打开原版 `minecraft:generic_9x3` 界面，格子背后是 `WalletInventory`：把 `Contents` 摊成若干最多 64 张的物品栈供直接拖放，每次 `setStack` 立刻写回钱包 NBT（中途下线/切维度不丢东西）。同面额超过 64 张会摊到多格，一页 27 格放不下的部分留在缓冲里、仍参与写回。潜行 + 右键仍是“快捷取出面额最大的一叠”。

这与钢云纪元 `steelcloud:wallet` 的交互一致，且共用同一套 NBT，所以两个钱包的内容可以互换。

### 面额显示：提示框 + 分级贴图

- 彩虹币提示框显示 `面额：%s 彩虹币`；`Denomination` 缺失或不在阶梯内时显示“面额未知”，不再静默按默认值糊过去。
- 钱包提示框按面额汇总（`100 × 50 = 5000 CHB`）并给出合计；空钱包显示“钱包是空的”。
- 贴图按面额分级：`CurrencyApi.create` 会把面额写进 `CustomModelData`，`models/item/chb.json` 按 `custom_model_data` 指向 `chb_1/5/10/20/50/100.json`，面额越高贴图越深。
- 创造模式标签页列出全部 6 种面额（每份带对应 `CustomModelData`），不再只有一个“无面额”的物品。
- 提示框在客户端实现（`client/CurrencyTooltipsClient`）。装了 `steelcloud-core` 时钢云已给 `caihongcity:chb` 加过面额行，本类自动跳过面额行以免重复；`caihongcity:wallet` 始终由本类负责（钢云只管它自己的钱包）。

## 四、语言文件

语言文件在 `assets/caihongcity/lang/{zh_cn,en_us}.json`（命名空间是 `caihongcity`，不是模组 id）。放错目录会导致物品名、钱包提示全部显示原始 key，钢云纪元 `Text.translatable("item.caihongcity.chb")` 的货币名也会一起失效。

## 五、开局发放

首次进服发 **1 个钱包 + 50 张 100 面额彩虹币（合计 5000）**，存进钱包而不是散在背包里。

- 钩子：`FirstJoinGrant`，监听 `ServerPlayConnectionEvents.JOIN`。
- **与钢云纪元互斥**：装了 `steelcloud-core` 时本钩子直接返回，由钢云 `FirstJoinGrant` 发放，避免发两份；判定写在每次进服时而不是初始化时，模组加载顺序不影响结果。
- **幂等**：领过的玩家 UUID 记在 `GrantedPlayersState`，落在存档 `<world>/data/caihongcity_currency.dat`（原版 `PersistentState`）。状态属于存档，换存档会重新发。
- 背包满时钱包掉在脚下，不吞钱。

## 六、还没做的

- 支付求解器（净转移 + 两阶段 DP、`AmountTooLarge`、商人零钱池、溢出掉落 `owner` / `pickupDelay=10`）——彩虹币在彩虹市里的用途与钢云纪元不同（不用于柜台交易），这块按需再说
