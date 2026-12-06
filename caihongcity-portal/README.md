# 彩虹市：网页门户（caihongcity-portal）

给地图、聊天室这类需要网页的模组提供**同一个端口、同一套登录态、同一套账号**。只支持专用服务端。

- mod id：`caihongcity_portal`
- 默认端口：`8890`
- 配置：`config/caihongcity-portal/config.json`
- 账号：`config/caihongcity-portal/accounts.json`
- 网页登录有效期：默认 30 天，配置 `session_days` 可改；会话在内存，重启需重新登录
- 设计：见 [`../docs/PORTAL_DESIGN.md`](../docs/PORTAL_DESIGN.md)

## 命令

```text
/account create <密码>
/account change <旧密码> <新密码>
```

两条命令都会生成 15 分钟有效的一次性浏览器验证链接；验证通过后操作才生效。
只能由玩家本人在聊天栏输入，控制台、命令方块、`execute as` 一律拒绝。

## 身份验证

当前实现 Yggdrasil（LittleSkin / authlib-injector / 其他兼容登录），配置：

```json
"yggdrasil": {
  "api_root": "https://littleskin.cn/api/yggdrasil",
  "title": "LittleSkin"
}
```

微软登录需要 Azure 应用 client id，接口已留、尚未实现。

## 构建

```bash
./gradlew :caihongcity-portal:build
```
