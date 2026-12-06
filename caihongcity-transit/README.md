# 彩虹市：交通（CaihongCity Transit）

独立子模组，只管交通玩法。线路图渲染、RMP 导入、两图车站绑定属于隔壁的
[`caihongcity-map`](../caihongcity-map/)，两者**互不依赖**，装哪个用哪个。

- mod id：`caihongcity_transit`
- 配置目录：`config/caihongcity-transit/`
- 当前状态：骨架（入口 + 日志），玩法按玩家操作链路逐条实现

## 构建

```bash
cd ~/work/cc
JAVA_HOME=/home/user/jdk17 GRADLE_USER_HOME=/home/user/.gradle \
  ./gradlew --no-daemon --offline --project-cache-dir /tmp/pc3 :caihongcity-transit:build
```

产物：`caihongcity-transit/build/libs/caihongcity-transit-<ver>.jar`
