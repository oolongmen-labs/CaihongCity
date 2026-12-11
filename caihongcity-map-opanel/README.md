# 彩虹市：OPanel 扩展（caihongcity-map-opanel）

把「线路图工具」作为一页挂进 [OPanel](https://github.com/opanel-mc/opanel) 的仪表板。

- 只在**装了 OPanel** 时需要；没装时由 `caihongcity-map` 自带的独立端口提供同一套功能。
- 依赖 OPanel 扩展 API `cn.opanel:opanel-api:2.2.x`（`compileOnly`）。
- 运行期通过反射调用主模组的 `com.caihongcity.map.tool.web.ToolHost`，不硬链接主模组类。

## 安装

1. 服务端已安装 OPanel 2.2.x 与 `caihongcity-map`。
2. 把本模块产出的 `caihongcity-map-opanel-<ver>.jar` 放进服务器根目录的 `opanel/extensions/`。
3. 重启服务器，OPanel 侧边栏「扩展」分组里出现**线路图工具**。

扩展的页面与接口都在 OPanel 的登录态之下：未登录访问 `/api/extension/caihongcity-tool/state` 返回 401。

## 忘记安装时的提示

地图模组会自己检查：装了 OPanel 但 `opanel/extensions/` 下没有 `caihongcity-map-opanel-*.jar` 时，
启动日志打 WARN 横幅，有权限的玩家（权限等级 ≥ 2）进服时收到一次中英双语提示。
每次进服重新检查，装完 jar 直接重载扩展即可，不必重启服务器。

## 构建

```bash
./gradlew :caihongcity-map-opanel:build
```

产物：`caihongcity-map-opanel/build/libs/caihongcity-map-opanel-<ver>.jar`
（需要能访问 Maven Central；主模组的构建可以照旧 `--offline`）

## 许可

本子项目因链接 GPL-3.0 的 `opanel-api`，整体以 **GPL-3.0** 发布，全文见 [`LICENSE`](LICENSE)。

这只覆盖本目录产出的扩展 jar，不影响仓库其余部分（MIT，见根目录 `LICENSE`）。
