# 彩虹市货币面值 API（CurrencyApi）

本子项目提供两样东西：彩虹币物品（`caihongcity:chb`）与钱包（`caihongcity:wallet`），以及一个可以在独立运行时定义“物品面值”的 API。

## 一、面额走 NBT，不走注册代码

早期实现把面值写死在注册处（“彩虹币 = 100”），同一种物品只能有一个面值。现在改成：

- 物品栈 NBT 里放 `Denomination=<int>`；
- 面额相同时才能堆叠——这条不需要 mixin：`ItemStack.canCombine` 用 `Objects.equals` 比较两个栈的 NBT，`PlayerInventory` 的合并逻辑也走它，所以不同面额的纸币天然不会叠在一起；
- 物品的“默认面额”（新造一张时的缺省值，彩虹币 = 100）由 `CurrencyApi.register(itemId, defaultValue)` 登记，只作缺省，不参与判断面额归属。

取面额的唯一入口：

```java
int d = CurrencyApi.denominationOf(stack);   // 优先 NBT，其次默认值，非货币返回 0
ItemStack note = CurrencyApi.create(CurrencyItem, 50, 3); // 造 3 张面额 50
long value = CurrencyApi.totalValue(note);   // 50 × 3
```

## 二、和钢云纪元的关系：装了就不启用

`CurrencyApi.isStandalone()` 在启动时按 `FabricLoader.isModLoaded("steelcloud-core")` 判一次：

| 环境 | 面额权威 | 行为 |
| --- | --- | --- |
| 只装彩虹市 | `CurrencyApi` | 按 NBT 定义面额，独立结算 |
| 装了钢云纪元 | `steelcloud-core` 的 `CurrencyService` | `CurrencyApi` 停用（`isStandalone()` 为 false），彩虹市只保留物品与钱包容器 |

设计意图：彩虹市要能单独当一个小型经济模组跑，但一旦进入钢云纪元整合包，经济规则（税率、额度、物价表、死亡阈值禁售）都在钢云纪元，彩虹市不能和它抢定义权，否则同一个 `caihongcity:chb` 会出现两套面额解释。

> 待办：钢云纪元的 `CurrencySpec` 目前显式禁止“同一 Item 对应多个面额”（构造器里用 `seenItems` 校验）。要支持 NBT 面额，需要给它加一个“面额由 NBT 提供”的规格分支（例如 `CurrencySpec#dynamicDenomination(nbtKey)`），`CurrencyService#getBalance` 扫描物品栏时按栈取值。这一步在钢云纪元仓库做。

## 三、钱包数据格式

`WalletItem` 的 NBT：

```
Contents: [
  { id: "caihongcity:chb", denom: 100, count: 50 },
  { id: "caihongcity:chb", denom: 50,  count: 3  }
]
```

- 按 (物品 id, 面额) 分组，同 id 不同面额是两条记录；
- 余额 = Σ denom × count；旧数据缺 `denom` 时回退物品默认面额；
- 容量无限；`deposit` / `withdraw` / `balance` / `countOf` / `describeContents` 都是静态工具方法，供支付求解器和界面复用。

## 四、还没做的

- 支付求解器（净转移 + 两阶段 DP、`AmountTooLarge`、商人零钱池、溢出掉落 `owner` / `pickupDelay=10`）
- 钱包 GUI（当前是“另一只手拿货币右键存入 + 余额提示”的过渡交互）
- 开局发放（1 个钱包 + 50 张 100 面额）的钩子
