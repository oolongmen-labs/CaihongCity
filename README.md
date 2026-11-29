# CaihongCity

彩虹市：独立于钢云纪元的货币与城市玩法，多模块子母项目。

## 模块

| 模块 | id | 职责 |
| --- | --- | --- |
| 货币 | `caihongcity-currency` | 彩虹币物品、钱包、面额与支付（可在其他整合包单独引用） |

后续模块（待建）：城市、商业、交通。

## 彩虹币

- 物品 ID：`caihongcity:chb`（Mc 的 Identifier 强制小写，**不能**写成 `caihongcity:CHB`），代码常量名仍用 `CHB`
- 面额：100
- 命名空间固定在 `caihongcity`，不借用钢云纪元的命名空间

钢云纪元的社会模块会探测本模组：装了 `caihongcity-currency` 就不再重复注册彩虹币。

## 构建

```bash
./gradlew build
./gradlew :caihongcity-currency:build
```

JDK 17；wrapper 用 Gradle 8.10 官方分发源。
