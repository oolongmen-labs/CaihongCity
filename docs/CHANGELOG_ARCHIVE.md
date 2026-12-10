# 变更记录归档（彩虹市）

README「变更记录」只保留最近 20 条，更早的整段移到这里，按年份分段。新增归档时往对应年份末尾追加。

## 2026

- 2026-12-04：交通新增线路图工具（独立程序，不新建 Gradle 模块）：`doctor` / `import-page` / `import-rmp` / `tool`，控制台 `/caihongtransit` 与离线 `java -jar` 共用同一份代码；工具随模组 jar 分发并在首启释放到 `config/caihongcity-map/tools/`；支持导入 RMP 线路图（归一化 + 样式支持清单 + 校验）。设计见 `docs/RMP_IMPORT_DESIGN.md`。

- 2026-12-04：交通默认使用内置页面（无自定义页时不再回落 MTR 原版页），新增 `config.json` 开关与启动时的指引/源文件自动生成 + 控制台提示。

- 2026-12-04：三个子项目补齐模组图标（`assets/*/icon.png`，512×512，参考彩虹市市徽），写入 `fabric.mod.json`；交通新增中英双语发布文案 `caihongcity-map/MODRINTH.md`。

- 2026-12-03：新增交通模块 `caihongcity-map`（接管 MTR 线路图网页）；落地二维线路图基础版页面；新增自定义说明 `caihongcity-map/CUSTOMIZE.md`。

- 2026-12-03：根 README 补上交通模块条目与本节的简介。
