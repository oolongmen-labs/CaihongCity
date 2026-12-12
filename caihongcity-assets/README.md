# 彩虹市：资源助手（`caihongcity-assets`）

**只装客户端**的小工具：启动时读一份远端「资源清单」，玩家在界面里按一下按钮，就把缺失或已变更的资源文件补齐（资源包、配置、贴图等）。

- 只做「按清单补齐」，不做全量镜像；**哈希一致的文件一个字节都不动**
- 默认**不删**本地多出来的文件（`remove_unknown` 预留，默认关）
- 下载先写 `.part`，校验长度与 SHA-1 通过才替换；覆盖前按配置留 `.bak`
- 安装：放进 `mods/`（客户端），服务端不需要、也不应该装

## 配置

`config/caihongcity-assets/config.json`，首启自动生成：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `manifest_url` | 示例地址 | 清单 JSON 的 URL；为空时什么都不下载 |
| `root` | `.` | 落盘根目录，清单里的 `path` 相对它；相对路径按游戏目录解析 |
| `timeout_seconds` | `20` | 连接/读取超时 |
| `threads` | `3` | 并发下载数，1–8 |
| `backup_before_overwrite` | `true` | 覆盖已有文件前写 `<文件名>.bak` |
| `remove_unknown` | `false` | 预留给「删除清单外文件」，当前实现不启用 |

## 清单格式

```json
{
  "version": "2026-12-12",
  "files": [
    {"path": "resourcepacks/caihong.zip", "sha1": "3f2a…", "size": 1234567},
    {"path": "config/caihongcity-portal/proxy.json", "sha1": "9b1c…",
     "url": "https://cdn.example.com/override/proxy.json"}
  ]
}
```

- `path` 相对 `root`，只接受相对路径，`..` 直接拒绝
- `sha1` 必填（40 位十六进制）；缺了整份清单报错——没有哈希就没法做增量
- `size` 可选，给了就校验长度
- `url` 可选，省略时按「清单地址所在目录 + path」拼

## 使用

1. 填好 `config/caihongcity-assets/config.json` 的 `manifest_url`，重启客户端
2. 「控制 → 按键绑定」里给「打开资源助手」设一个键（默认未绑定），按下打开界面
3. 界面里看每个文件的状态（缺失 / 不同 / 一致），点「同步资源」开始下载
4. 下载完成后状态自动重算，显示「已一致」

## 边界

- 只处理 `root` 目录内的文件；清单里出现越界路径直接报错，不落盘
- 不做签名校验：清单和文件都靠 HTTPS 保证传输完整，**内容可信度取决于托管方**
- 不改 `options.txt`：资源包下载到 `resourcepacks/` 后仍需在游戏里手动启用（是否自动启用待定，见设计文档）
- 不续传：失败项整条重下

## 构建

```bash
./gradlew :caihongcity-assets:build
```