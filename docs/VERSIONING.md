# 版本号规则

适用于本仓库：**母项目与全部子项目共用一个版本号**（`gradle.properties` 的 `mod_version`，根 `build.gradle` 统一下发）。当前 `1.0.0`。

## 1. 格式

```
MAJOR.MINOR.PATCH        1.0.0
预发布：1.0.0-beta.1 / 1.0.0-rc.1
```

- 版本号不带 Minecraft 版本，MC 版本由 `gradle.properties` 的 `minecraft_version` 决定，产物名可追加 `+1.20.1`。
- 子项目 `fabric.mod.json` 的 `version` 用 `${version}` 展开，不要在资源文件里写死数字。

## 2. 开发线规则

**开发中的版本号 = 下一个正式版的版本号**，不用 `-SNAPSHOT`、不用 `0.x`。

- 现在母项目与子项目都是 `1.0.0`（开发中）。
- `1.0.0` 发布后，下一个测试版改成 `1.1.0`，由维护者通知，不自动跟随提交。
- 开发构建不改号；要区分测试包时才加 `-beta.N`。

## 3. 递增规则

| 段 | 何时 +1 | 说明 |
|---|---|---|
| MAJOR | 存档/物品 NBT/对外 API 语义不兼容 | 正式版起承诺兼容，原则上不动 |
| MINOR | 进入下一轮功能开发 | `1.0.0 → 1.1.0` |
| PATCH | 同一 MINOR 内的 bugfix | `1.1.0 → 1.1.1`，不夹带新功能 |

- `-beta.N` 允许改 NBT 与存档；`-rc.N` 内容冻结，只修崩溃/丢数据。

## 4. 跨仓库契约（与钢云纪元）

版本号各自独立，但以下内容属于**跨仓库契约**，改动必须两边同步、并在两边文档同一次提交里记录：

- 彩虹币物品 id `caihongcity:chb`（全小写）与面额阶梯 `100/50/20/10/5/1`
- NBT 键 `Denomination`
- 钱包条目格式 `Contents: [{currency, id, denom, count}]`

`caihongcity 1.x` 承诺与 `steelcloud-era 1.x` 系列互相兼容；任何一边要破坏上述契约，都必须先提 MAJOR 并给出迁移方案。

## 5. 发版检查清单

1. `gradle.properties` 的 `mod_version`
2. 两个子项目 `fabric.mod.json` 的 `depends`（`caihongcity-currency` 的版本范围）
3. `README.md` 更新记录、`docs/` 里受影响的契约文档
4. `./gradlew build` 通过；单独 `:caihongcity-currency:build` 也通过
5. 打 tag `v1.0.0`；Release 写明与钢云纪元的兼容版本窗口

## 6. 历史

- `0.1.0`（至 2026-12-06）：项目起步，货币模块先行，不承诺兼容。
- `1.0.0`：第一个目标正式版，自此按本文规则执行。
