# 彩虹市：OPanel 扩展（caihongcity-map-opanel）

在 [OPanel](https://github.com/opanel-mc/opanel) 的仪表板里放一页**只读的线路图查看**
（嵌入 MTR 的 `http://<服务器>:<mtrPort>/caihong/index.html`）。

- 只在**装了 OPanel** 时需要。查看之外的能力都不在这里：
  导入标准线路图、维护车站绑定请用游戏内 `/caihongmap` 命令，网页工具在独立端口（默认 8899，IP 白名单）。
- 依赖 OPanel 扩展 API `cn.opanel:opanel-api:2.2.x`（`compileOnly`）。
- **不引用主模组的任何类**：页面是 jar 内 `web/index.html`，端口在页面顶部可改（存浏览器本地）。

## 安装

1. 服务端已安装 OPanel 2.2.x（要求 Fabric Loader ≥ 0.16.14）。
2. 把本模块产出的 `caihongcity-map-opanel-<ver>.jar` 放进服务器根目录的 `opanel/extensions/`。
3. 重启服务器，OPanel 侧边栏「扩展」分组里出现**彩虹市线路图**。

页面本身随 OPanel 的登录态（未登录时 `/api/extension-res/caihongcity-tool/` 返回 401），
内容不含任何敏感数据——它只是一个 iframe，真正的数据在 MTR 的 8888 上。

## 忘记安装时的提示

地图模组会自己检查：装了 OPanel 但 `opanel/extensions/` 下没有 `caihongcity-map-opanel-*.jar` 时，
启动日志打 WARN，有权限的玩家（权限等级 ≥ 2）进服时收到一次中英双语提示。
缺扩展只影响面板里的查看入口，8888 的线路图与 8899 的工具都照常工作。

## 构建

```bash
./gradlew :caihongcity-map-opanel:build
```

产物：`caihongcity-map-opanel/build/libs/caihongcity-map-opanel-<ver>.jar`
（需要能访问 Maven Central；主模组的构建可以照旧 `--offline`）

## 许可

本子项目因链接 GPL-3.0 的 `opanel-api`，整体以 **GPL-3.0** 发布，全文见 [`LICENSE`](LICENSE)。

这只覆盖本目录产出的扩展 jar，不影响仓库其余部分（MIT，见根目录 `LICENSE`）。