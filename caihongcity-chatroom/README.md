# 彩虹市：聊天室（`caihongcity-chatroom`）

网页侧聊天频道。**单向**：游戏里玩家说的话会同步到网页；网页里说的话只在网页里。

- mod id：`caihongcity_chatroom`
- 环境：服务端（`environment: "*"`，客户端不做事）
- 前置：`fabric-api`；**网页门户 `caihongcity-portal` 为可选前置**

## 它做什么

| 方向 | 行为 |
| --- | --- |
| 游戏 → 网页 | 玩家聊天（含命令外的普通发言）实时推给网页，并存进记录文件 |
| 网页 → 游戏 | **不回传**。网页发言不广播到游戏，也不写服务端日志，避免控制台被刷屏 |
| 网页 → 网页 | 网页之间实时同步（SSE），刷新后从记录文件补历史 |
| 记录 | 只保留最近 1024 条，存在 `config/caihongcity-chatroom/history.jsonl` |

只镜像玩家聊天，**不镜像**进服/退服/死亡这类系统消息。

想对游戏里说话，请回游戏里说——网页是旁听席，不是麦克风。

## 两种运行模式

| 门户 | 网页地址 | 身份 | 发言 |
| --- | --- | --- | --- |
| 装了 | `http://<服务器>:8890/chat/` | 复用门户账号（Yggdrasil / Microsoft） | 登录后发言；`require_login_to_read=false` 时访客可发「访客」 |
| 没装 | `http://<服务器>:8891/` | 网页里填昵称，只防重名，不做身份校验 | 填了昵称即可 |

两种模式都**允许匿名访问**：不登录也能看历史与实时消息；能不能发言由 `require_login_to_read` 决定
（默认 `true`：访客只读；改成 `false`：访客以「访客」身份发言）。

## 游戏内命令

```
/caihong chat url      # 显示聊天网页地址（/chc chat url 同效）
```

## 配置

`config/caihongcity-chatroom/config.json`，首次启动自动生成；改完重启生效。

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `history_size` | `1024` | 保留条数，范围 16–8192；文件里也只有这么多行 |
| `max_length` | `256` | 单条消息最大字符数，超出截断 |
| `cooldown_ms` | `1000` | 同一账号两次发言的最小间隔 |
| `standalone_port` | `8891` | 没装门户时的监听端口 |
| `standalone_bind` | `0.0.0.0` | 独立模式监听地址，只给本机用可改 `127.0.0.1` |
| `nickname_session_days` | `30` | 独立模式昵称登录的有效天数 |
| `nickname_max_length` | `16` | 独立模式昵称长度上限 |
| `stream_ping_seconds` | `15` | SSE 空闲心跳间隔，防代理掐断长连接 |
| `stream_queue_size` | `128` | 每条 SSE 连接的待发队列长度，溢出丢弃最新 |
| `sse_retry_ms` | `3000` | 浏览器断线后的重连间隔 |
| `require_login_to_read` | `true` | 是否强制登录才能发言。开启时页面**照样能打开**（不跳转、不拦截），访客只读；关闭时访客可以以「访客」身份发言 |
| `avatar_source` | `auto` | 头像来源：`auto` / `mojang` / `littleskin` / `off`。`auto` 跟随门户的登录方式：`microsoft` 用原版皮肤站（mc-heads），`yggdrasil_connect` 或 `api_root` 指向 LittleSkin 时用 LittleSkin 头像 |
| `avatar_url` | 空 | 自定义头像地址模板，用 `{uuid}` 占位（如 `https://example.com/skin/{uuid}.png`）；非空时优先于 `avatar_source` |

老版本升级时，配置里缺的新键会自动补写进文件，不用手动加。

### 身份、头像与「访客」

- 已登录（门户账号或独立模式昵称）：消息显示**玩家名称 + 头像**，头像按服务器登录方式取（正版走 mc-heads，LittleSkin 走 `littleskin.cn/avatar/player/<uuid>`）。
- 未登录且允许不登录访问（`require_login_to_read=false`）：可以发言，名字固定显示「访客」，**没有头像**（显示名字首字的灰色方块）。游戏内玩家的消息同样按 UUID 显示头像。
- `require_login_to_read=true`：页面仍然打开、聊天记录仍可看，但访客**只读**；发送接口返回 403「当前为只读模式，登录后才能发言」，输入框禁用。
- 头像获取失败（离线 UUID、皮肤站没有该角色）时自动退回名字首字方块，不会出现破图。

## 记录文件

`config/caihongcity-chatroom/history.jsonl`，一行一条：

```json
{"seq":1,"ts":1796831037975,"kind":"chat","name":"Steve","uuid":"…","text":"你好"}
```

- `kind`：`chat`（游戏内聊天）/ `web`（网页发言）
- `seq` 全局递增，重启接着文件里的最大值继续，网页用 `since` 增量补拉
- 追加到超过 `history_size` 时整体重写，文件里始终只有最近 N 条
- 删掉文件等于清空历史，下次启动从 `seq = 1` 重新开始

## 自定义样式

聊天室的样式文件是**本模块自己的**，不和门户共用：

```text
config/caihongcity-chatroom/custom.css
```

- 独立模式：路由 `/custom.css`；装了门户（挂在 `/chat/`）：路由 `/chat/custom.css`。**两种模式读的都是这一个文件。**
- 首次请求时自动写出一份带注释的模板，之后每次请求重读，改完刷新即生效。
- 页面 `<body>` 带 `cc-page cc-page-chat` 标识；门户自己的页面改 `config/caihongcity-portal/pages/custom.css`，两边互不影响。
- 聊天页可调的变量：`--bg`、`--panel`、`--panel-2`、`--line`、`--text`、`--muted`、`--accent`、`--accent-2`、`--radius`、`--board-bg`、`--av-bg`、`--composer-bg`、`--input-bg`、`--input-text`、`--glow`（左上角光晕，调浅色主题要一起改）。

## 网页接口

挂在 `<基路径>` 下（门户模式基路径 `/chat`，独立模式为空）：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/` | 聊天页 |
| GET | `/api/state` | 登录状态、在线人数、上限、最新 `seq` |
| GET | `/api/messages?since=` | 增量拉历史 |
| GET | `/api/stream?since=` | SSE 实时推送 |
| POST | `/api/send` | `{"text":"…"}`，需登录；校验 Origin |
| POST | `/api/nick` | 仅独立模式：`{"name":"…"}` 设置昵称 |
| POST | `/api/logout` | 独立模式清昵称；门户模式用门户的 `/api/logout` |

## 控制台汉化（ServerLang）

命令回执改成「key + 中文兜底」：装了 ServerLang 时注册 `en_us` / `zh_cn` 语言表，控制台跟着
`/serverlang set` 的语言输出；没装就和以前一样显示中文。日志行不参与（ServerLang 只处理命令输出链）。
ServerLang 0.2 换了包名（`com.lamian.serverlang.api`，旧版仍是 `io.github.railwayloverlm.*`），本模组的 `L10n` 同时认两个包名，并优先用 `registerAll` 一次注册整张表；服务端装新版 ServerLang 时还要一起装 Architectury API 9.2.14。细节见 [`docs/SERVERLANG_COMPAT.md`](../docs/SERVERLANG_COMPAT.md) 第 7 节。
新增文案的步骤见 [`docs/SERVERLANG_COMPAT.md`](../docs/SERVERLANG_COMPAT.md) 第 4 节。

## 排错

- **网页 404**：确认门户已启动，且 `/api/state` 的 `modules` 里有 `chat`
- **能看不能发**：门户模式需要先登录门户；独立模式需要先填昵称
- **网页里看不到游戏聊天**：确认 `history.jsonl` 有新行；聊天只在玩家正常发言时触发，控制台 `say` 不算
- **想清空**：停服后删除 `history.jsonl`
## 变更记录

- 2026-12-12：新增**头像**与**访客发言**：已登录用户消息带名称与头像（头像随登录方式自动选 mc-heads / LittleSkin，可用 `avatar_source`、`avatar_url` 覆盖）；`require_login_to_read=false` 时未登录可发言，显示为「访客」且无头像；该键改为「只读开关」——开启时页面照常打开、仅禁止访客发言，不再跳登录页。
- 2026-12-12：`require_login_to_read` 默认值改为 `true`（新生成的配置文件即要求登录才能看聊天）；老配置里已显式写成 `false` 的保持原样，需要时手动改。
- 2026-12-12：网页端消息流沿用 SSE（`stream_ping_seconds` / `sse_retry_ms` 可调），未改协议。
- 2026-12-11：用户可见数值全部进配置（`standalone_bind`、`nickname_max_length`、`stream_ping_seconds`、`stream_queue_size`、`sse_retry_ms`、`require_login_to_read`）。

- 2026-12-13：支持**自定义样式**：门户模式复用门户的 `/custom.css`，独立模式提供 `/custom.css`（读 `config/caihongcity-chatroom/custom.css`，首访生成模板、每次重读）；`<body>` 加 `cc-page cc-page-chat` 标识；页面配色补齐 `--board-bg`、`--av-bg`、`--composer-bg`、`--input-bg`、`--input-text` 变量。

- 2026-12-13：样式文件改为**本模块独占** `config/caihongcity-chatroom/custom.css`（门户模式 `/chat/custom.css`、独立模式 `/custom.css`），不再复用门户的 `custom.css`；左上角光晕改为 `--glow` 变量，输入区补 `--composer-bg`、`--input-bg`、`--input-text`。
