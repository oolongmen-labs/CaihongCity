# 彩虹市：聊天室 · 设计说明

> 目标：让玩家**用浏览器**参与服务器聊天——看得到游戏里在聊什么，也能从网页发言，
> 游戏内玩家能看到这条发言并知道它来自网页。
>
> 独立子模组 `caihongcity-chatroom`，不依赖地图 / 交通 / MTR，也不改 MTR 的任何页面。

---

## 1. 边界

**做**：游戏聊天 → 网页、网页 → 游戏广播、网页消息历史（最近 N 条）、一次性绑定码登录、在线人数。

**暂不做**（列进分期，不偷偷半实现）：私聊 `/msg`、网页图片/表情、@提醒、消息持久化到磁盘、
管理员封禁界面、多频道、语音。

**明确不做**：不伪造玩家身份、不绕过 Minecraft 的聊天举报/签名体系、不接管游戏内聊天 UI。

---

## 2. 架构

```
                    ┌──────────────── 游戏进程 ────────────────┐
 玩家聊天 ──────────▶ ServerMessageEvents.CHAT_MESSAGE           │
                    │        │                                  │
                    │        ▼                                  │
                    │    ChatLog（内存环形 200 条，seq 递增）──────┼──▶ SSE / 轮询
                    │        ▲                                  │
                    │        │ add("web", …)                    │
 网页 POST /api/send ─┼─▶ ChatBridge ──▶ PlayerManager.broadcast  │
                    │        （[网页] 名字：内容，系统消息）        │
                    │                                           │
                    │  ChatWebServer（JDK HttpServer，端口 8890）│
                    └───────────────────────────────────────────┘
```

- 单进程内存态：消息、绑定码、会话都不落盘；服务器重启后从空开始（网页会自己重新拉全量）。
- 网页服务与游戏主线程解耦：HTTP 线程只读写线程安全的缓冲，发消息回到服务器线程执行广播。

## 3. 认证：一次性绑定码

1. 玩家在游戏里执行 `/caihongchat link`（控制台可 `/caihongchat link <玩家名>`，需 OP）。
2. 服务端生成 6 位码（去掉 `0/O/1/I` 等易混字符），默认 **10 分钟**有效、**用一次即废**，只存内存。
3. 网页 `POST /api/link {code}` 换取会话 token；响应写 `Set-Cookie: cc_chat=…; HttpOnly; SameSite=Strict; Max-Age=7d`。
4. 之后 `POST /api/send` 凭 cookie 识别玩家；`POST /api/logout` 立即吊销。

为什么不用 OPanel 登录：OPanel 是管理员面板，玩家没有账号；绑定码能让“网页上的这个人”和“游戏里的这个角色”建立一次性、可审计的对应关系，不需要密码。

## 4. 消息模型

```json
{ "seq": 12, "ts": 1796537177342, "kind": "chat|web|system",
  "name": "Dev", "uuid": "5084e6f3-…", "text": "内容" }
```

- `seq`：进程内单调递增，用作增量游标；重启归零，服务端检测到 `since > latest` 会自动当 0 处理。
- `kind=chat`：游戏内玩家聊天，来自 `CHAT_MESSAGE`；若 `getContent()` 带了 `<名字>` 前缀会剥掉。
- `kind=web`：网页发送；同时写入历史并广播到游戏。
- `kind=system`：默认**不采集**（`include_system=false`），避免进服/死亡刷屏；开了以后也只收非 overlay 消息，
  且自己广播的那条会被抑制，不会重复。

## 5. 网页 ↔ 服务端接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/` | 单页聊天室（内联 CSS/JS，无外部依赖） |
| GET | `/api/state` | `{ok, online, latest, maxLength, requireOnline, me?}` |
| GET | `/api/messages?since=N` | 增量历史 `{ok, latest, items[]}` |
| GET | `/api/stream?since=N` | SSE：先补历史，之后每条 `data: {…}`，15 秒心跳 `: ping` |
| POST | `/api/link` | `{code}` → 设置会话 cookie |
| POST | `/api/logout` | 吊销当前会话 |
| POST | `/api/send` | `{text}` → 广播并写入历史；401 未登录 / 429 限速 / 409 不在线 |

前端优先 SSE，`EventSource` 失败时自动退回 3 秒轮询；两者都带 `since`，断线不丢消息。

## 6. 安全与边界

- **不冒充玩家签名聊天**：1.20.1 的聊天消息带签名链，服务端无法替客户端伪造一条能通过验签的聊天。
  网页消息以系统消息广播：`[网页] 名字：内容`（灰色），来源明确，不触发“不安全聊天”。
- **XSS**：服务端只下发 JSON，页面统一 `textContent`；不拼 HTML、不做富文本。
- **CSRF**：cookie `SameSite=Strict`；所有写操作只收 `POST` + JSON。
- **滥用**：消息长度上限（默认 256）、每会话 1.2 秒冷却；绑定码一次性且短时有效。
- **暴露面**：默认监听 `0.0.0.0:8890`，没有 TLS。公网部署请放在 Nginx/Caddy 反代后面加 HTTPS，
  并只代理 `/`，不要把 8890 直接暴露成裸 HTTP。
- **权限**：网页只能以“已绑定角色”的身份发言，不能读管理员命令输出，也不能执行命令。

## 7. 配置

`config/caihongcity-chatroom/config.json`（首启生成，改完重启）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `port` | 8890 | 网页端口 |
| `bind` | `0.0.0.0` | 监听地址，反代同机可改 `127.0.0.1` |
| `history_size` | 200 | 内存保留条数（20–2000） |
| `link_code_minutes` | 10 | 绑定码有效期 |
| `session_days` | 7 | 网页会话有效期 |
| `require_online` | false | true 时只有角色在线才能从网页发言 |
| `max_length` | 256 | 单条上限 |
| `cooldown_ms` | 1200 | 同一会话发送间隔 |
| `include_system` | false | 是否把进服/死亡等系统消息也推到网页 |

## 8. 命令

| 命令 | 权限 | 说明 |
| --- | --- | --- |
| `/caihongchat link` | 所有玩家 | 给自己生成绑定码 |
| `/caihongchat link <玩家名>` | OP | 给指定玩家（含离线，按离线 UUID）生成 |
| `/caihongchat status` | OP | 端口、运行状态、配置路径、在线人数 |
| `/caihongchat stop` | OP | 停掉网页服务（游戏不受影响） |

## 9. 分期

- **M1（本轮，已完成）**：骨架 + 绑定码 + 收发 + SSE + 限速 + 单页 UI + 设计文档。
- **M2**：体验——已读位置、@提醒、消息分组、图片/表情（需上传与审核）、夜间/移动端细化。
- **M3**：运维——会话与消息落盘、封禁/禁言、审计日志、反代示例（Caddy/Nginx）、Prometheus 指标。
- **M4**：与交通联动——车站/线路上下文、到站播报进聊天室、网页侧“我在哪条线”。

## 10. 验证方式（服务端等效）

```bash
# 1) 页面与状态
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8890/
curl -s http://127.0.0.1:8890/api/state

# 2) 控制台发绑定码（也可以游戏内 /caihongchat link）
printf 'caihongchat link Dev\n' > /tmp/mcin
# 从 logs/latest.log 取“聊天室绑定码：XXXXXX”

# 3) 登录 → 发送 → 读历史（cookie 必须带）
curl -s -c cj.txt -H 'Content-Type: application/json' -d '{"code":"XXXXXX"}' http://127.0.0.1:8890/api/link
curl -s -b cj.txt -H 'Content-Type: application/json' -d '{"text":"hello"}' http://127.0.0.1:8890/api/send
curl -s -b cj.txt 'http://127.0.0.1:8890/api/messages?since=0'

# 4) SSE（另开一个终端发消息，应实时出现）
curl -sN --max-time 5 'http://127.0.0.1:8890/api/stream?since=0'
```

## 11. 已知限制

- 消息只在内存，重启即清空；要留档等 M3。
- 离线玩家能否发言由 `require_online` 决定；发言广播出去时若角色不在线，游戏内只看到文字、无法点开资料。
- 系统消息采集默认关闭，开启后会包含进服/退出/死亡等，需自行接受噪音。
- 没有 TLS 与限流以外的防刷；公网务必反代 + 访问控制。
