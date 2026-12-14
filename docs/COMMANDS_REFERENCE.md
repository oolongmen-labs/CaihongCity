# 命令总表（已实现的全部命令）

> 这份文件只写**代码里真的注册了**的命令，一条不多一条不少。
> 命名规范、参数类型、为什么这么起名在 [`COMMANDS.md`](COMMANDS.md)；那边还列了尚未实现的命令规划。

## 一、总表

| 命令 | 端 | 权限 | 一句话作用 |
| --- | --- | --- | --- |
| `/account create <密码>` | 服务端（玩家在游戏内输入） | 任何玩家 | 申请网页账号，给出一次性验证链接 |
| `/account change <旧密码> <新密码>` | 服务端（玩家在游戏内输入） | 任何玩家 | 改网页密码，改完旧会话全部失效 |
| `/caihong chat url`、`/chc chat url` | 服务端 | 0 | 显示本服聊天室网页地址 |
| `/caihongmap <子命令>` | 服务端 | 2（OP） | 地图/线路图工具：自检、导入、图例、起工作台 |
| `/caihongtransit <子命令>` | 服务端 | 2（OP） | 同上，`/caihongmap` 的旧名别名 |
| `/caihong assets` | **客户端** | 无（不经过服务端） | 打开「下载文件」界面 |
| `/caihong assets sync` | **客户端** | 无 | 打开界面并立即开始下载已勾选项 |

两点容易搞错：

- `/caihong` 这个根命令**在两个地方各自注册**：服务端注册了 `chat` 分支（聊天室模组），客户端注册了 `assets` 分支（资源助手）。所以没装聊天室时 `/caihong chat url` 会报未知命令，没装资源助手时 `/caihong assets` 同理。
- `/caihongmap` 与 `/caihongtransit` 是同一棵树注册两次，参数完全一样；`/caihong transit ...` 这种写法**不存在**（`COMMANDS.md` 里那条是规划，不是现状）。

---

## 二、门户：`/account`

```
/account create <密码>
/account change <旧密码> <新密码>
```

| 项目 | 说明 |
| --- | --- |
| 谁能用 | 任何玩家，但**必须本人在游戏内聊天栏直接输入** |
| 被拒绝的情况 | 控制台、命令方块、`execute as` 包一层、通过 function 调用——全部拒绝并提示原因 |
| 密码规则 | 长度在配置的 `min_password_length`（默认 **8**）到 64 之间；不能与角色名相同（不区分大小写） |
| 执行后发生什么 | 生成一次性验证链接（`pending_minutes`，默认 **15** 分钟有效）发到聊天栏，点开在浏览器完成 LittleSkin / Microsoft 验证；**验证通过前账号不生效** |
| 同一时间 | 每个玩家只能有一个待验证请求，重复申请会被拒 |
| `change` 的额外效果 | 成功后该账号的**所有**网页会话（Cookie）立即失效，需要重新登录 |
| 不可用时 | 集成服务器（非专用服）、未配置验证方式（`yggdrasil.api_root` 或 Microsoft）会直接报错说明原因 |
| 输出语言 | 跟着 ServerLang 走：没装 ServerLang 时中文，装了按 `/serverlang set` 选的语言；玩家侧按中文兜底显示 |

示例：

```
> /account create hunter2
[创建网页账号] 请在 10 分钟内打开下面的链接，用 LittleSkin 验证身份：
http://<你的门户地址>/verify?token=…
验证通过后，创建网页账号才会生效；链接一次性、过期作废。
```

对应网页：`/login`（登录）、`/lobby`（大厅，登录后回跳）。需要登录的模块会在未登录时把访客 302 到
`/login?next=<原地址>`（由模块自行调用 `Portal.ensureLogin`，门户不默认拦截），登录后自动回到原页面。

---

## 三、聊天室：`/caihong chat url`

```
/caihong chat url
/chc chat url
```

| 项目 | 说明 |
| --- | --- |
| 作用 | 把聊天室网页地址发到聊天栏（可点击） |
| 地址来源 | 装了门户 → `<门户地址>/chat/`；没装门户 → 自己监听的 `standalone_port`（默认 8891） |
| 权限 | 0，谁都能用（玩家、控制台、命令方块都行） |
| 副作用 | 无，只读不写 |

---

## 四、地图 / 线路图：`/caihongmap`（别名 `/caihongtransit`）

```
/caihongmap                       等价于 /caihongmap help
/caihongmap help                  打印完整用法
/caihongmap doctor                自检：配置、页面、线路图数据、样式、绑定、端口
/caihongmap tool                  起「绑定工作台」网页（0.0.0.0:8899，仅白名单 IP 可访问）
/caihongmap tool allow            把执行者当前 IP 加入白名单，有效期 7 天（仅玩家可执行）
/caihongmap tool whitelist        列出仍在有效期内的白名单条目
/caihongmap stop                  停掉正在运行的工作台
/caihongmap import-page <html 路径> [--force]
                                  安装自定义线路图首页，覆盖前自动备份
/caihongmap import-rmp <json 路径> [--id 名字] [--force]
                                  把 RMP 存档导入成 map/rmp/network.json
/caihongmap legend                等价于 legend list
/caihongmap legend <子参数…>      legend list | add <id…> | remove <id…> | clear
/caihongmap legend rect <x1> <y1> <x2> <y2>
                                  按矩形框选（RMP 画布坐标）批量标为图例元素
```

| 项目 | 说明 |
| --- | --- |
| 权限 | 2（OP）。普通玩家看不到这条命令 |
| 写盘 | `import-*`、`legend`、`bind` 都会改 `config/caihongcity-map/`；网页侧永远只读 |
| `tool` 的访问控制 | 固定绑 `0.0.0.0`，端口读 `config/caihongcity-map/config.json` 的 `tool.port`（默认 8899）。本机（回环地址）始终放行；其他 IP 必须由玩家执行 `tool allow` 授权，7 天后失效。没有登录、没有密钥 |
| `tool allow` 的粒度 | 取执行者**当前连接的 IP**。控制台执行会被拒绝——控制台没有连接地址，且服务器本机本来就走回环放行 |
| `tool` 的参数 | 控制台的 `/caihongmap tool` 只接受 `allow` / `whitelist` 两个子命令，`--port` / `--allow-lan` 已废弃（端口固定读配置文件，监听地址固定 0.0.0.0） |
| 控制台行为 | 工具的每行输出会进服务端日志（前缀 `[caihongtransit]`）；玩家执行时额外回显到聊天栏 |
| 退出码 | 子命令成功返回 1，失败返回 0 并附原因；失败时日志里有完整堆栈 |

**只在独立命令行工具里有的子命令**（服务器控制台没有注册，别在游戏里试）：

```
bind list | set <rmpKey> <mtrId> [名字] | unset <rmpKey|mtrId> | dedupe [--dry]
bind routes
bind route <RMP交路> <RMP起点|-> <RMP终点|-> <MTR交路> <MTR起点|-> <MTR终点|-> [--dry]
bind history
bind undo [时间点]
bind redo
version
```

独立工具用法：`java -cp <jar> com.caihongcity.map.tool.ToolCli <子命令>`（或打包后的
`caihong-transit` 脚本），详见 `caihongcity-map/README.md`。绑定工作台的网页操作与其等效命令的对应关系见
[`STATUS.md`](STATUS.md) 第 3 条与 `caihongcity-map/CUSTOMIZE.md`。

---

## 五、资源助手：`/caihong assets`（客户端命令）

```
/caihong assets           打开「彩虹市 · 下载文件」界面
/caihong assets sync      打开界面并立即开始下载（只下已勾选的）
```

| 项目 | 说明 |
| --- | --- |
| 端 | **纯客户端**。服务端不认识这条命令，也不需要 OP 权限 |
| 前提 | 客户端装了 `caihongcity-assets`，且配置里填了 `manifest_url` |
| 作用 | 打开勾选式下载列表（默认勾选「合规 + 本地不存在」的文件）；`sync` 额外触发一次下载 |
| 副作用 | 只往**当前版本文件夹**写文件，越界条目整份拒绝；写 `mods/` 后需重启游戏才加载 |
| 与按钮等价 | 标题屏幕左下角「资源助手」、物品栏界面左下角同名按钮，效果和 `/caihong assets` 完全相同 |

完整用例与判据见 [`ASSETS_HELPER_TESTING.md`](ASSETS_HELPER_TESTING.md)。

---

## 六、不归本仓库管的命令

| 命令 | 归属 | 说明 |
| --- | --- | --- |
| `/mtr ...` | MTR 模组 | 我们不改上游命令，地图自己的东西一律走 `/caihongmap` |
| `/serverlang ...` | ServerLang 模组 | `status` / `list` / `set` / `reload` / `missing`，权限 2；我们的文案注册到它那里，见 [`SERVERLANG_COMPAT.md`](SERVERLANG_COMPAT.md) |
| `/opanel ...` | OPanel 模组 | 面板相关，我们只提供扩展页面 |

---

## 七、规划中、**尚未实现**的命令

`COMMANDS.md` 里写了设计，但代码里还没有注册。现在输入会得到「未知的命令参数」或「未知命令」（测试服实测 `/caihong transit`、`/caihong currency balance` 均如此）：

```
/caihong currency balance|give|take|grant
/caihong projector set|get|clear|list
/caihong transit ...
/caihong debug packet|dump
```

实现时按 `COMMANDS.md` 的命名与权限约定落地，落地后请把这里对应行移到「总表」。目前货币与投影仪只有物品/方块本身，没有命令。