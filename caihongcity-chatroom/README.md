# 彩虹市：聊天室（CaihongCity Chatroom）

用浏览器参与服务器聊天：游戏里 `/caihongchat link` 拿 6 位绑定码，网页输入后即可收发消息。
独立子模组，不依赖地图 / 交通 / MTR。设计说明见 [`../docs/CHATROOM_DESIGN.md`](../docs/CHATROOM_DESIGN.md)。

- mod id：`caihongcity_chatroom`
- 网页：`http://<服务器>:8890/`（端口可配）
- 配置：`config/caihongcity-chatroom/config.json`

## 快速开始

1. 把 `caihongcity-chatroom-<ver>.jar` 放进服务端 `mods/`（客户端不用装）。
2. 启动服务器，控制台会打印聊天室地址；浏览器打开。
3. 游戏内输入 `/caihongchat link`，把 6 位码填进网页。
4. 网页发言会以 `[网页] 名字：内容` 的形式作为系统消息广播给游戏内玩家。

## 命令

| 命令 | 权限 | 说明 |
| --- | --- | --- |
| `/caihongchat link` | 玩家 | 生成自己的绑定码（10 分钟、一次性） |
| `/caihongchat link <玩家名>` | OP | 给指定玩家生成（离线按离线 UUID） |
| `/caihongchat status` | OP | 端口/运行状态/在线人数 |
| `/caihongchat stop` | OP | 停止网页服务 |

## 配置要点

`port`（默认 8890）、`bind`、`history_size`（默认 200）、`link_code_minutes`（10）、
`session_days`（7）、`require_online`（默认 false）、`max_length`（256）、`cooldown_ms`（1200）、
`include_system`（默认 false）。

公网部署请放在 Nginx/Caddy 后面加 HTTPS，只反代网页端口；本模组不带 TLS。

## 构建

```bash
cd ~/work/cc
JAVA_HOME=/home/user/jdk17 GRADLE_USER_HOME=/home/user/.gradle \
  ./gradlew --no-daemon --offline --project-cache-dir /tmp/pc6 :caihongcity-chatroom:build
```

产物：`caihongcity-chatroom/build/libs/caihongcity-chatroom-<ver>.jar`（约 37 KB）。
