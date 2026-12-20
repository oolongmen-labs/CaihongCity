# 资源助手 · 示例清单

这个目录就是**示例的“文件目录”**：一份可以直接被资源助手读取的清单（`manifest.json`）。

- **默认生效**：`config/caihongcity-assets/config.json` 里的 `manifest_url` **留空**时，资源助手就下载本目录的
  `manifest.json`（地址 `https://raw.githubusercontent.com/oolongmen-labs/CaihongCity/main/caihongcity-assets/examples/manifest.json`）。
  也就是说首次进游戏不用填任何链接，界面上就能看到一份真实的示例条目并直接下载。
- **想换掉**：在设置页（或配置文件）填自己的清单地址，示例就完全不再参与；把地址清空又回到示例。

## 本示例包含什么

一条真实可下的资源包，用来验证「拉清单 → 比对哈希 → 下载 → 落到 `resourcepacks/` → 可选重启」整条链路：

| 字段 | 值 |
| --- | --- |
| 来源 | Modrinth · [Stay True Amendments](https://modrinth.com/resourcepack/stay-true-amendments) `1.20.1-v3` |
| 落盘位置 | `resourcepacks/Stay_True_Amendment3.zip` |
| 大小 | 41730 字节 |
| SHA-1 | `09e821cb3ef09e9f8bfca65b382ed95db19de23f` |
| 适用版本 | 1.20.1（`mc` 字段，不匹配的客户端直接跳过） |

## 清单格式（最小可用）

```json
{
  "version": "2026-12-20.example",
  "files": [
    {
      "path": "resourcepacks/",
      "name": "SomePack.zip",
      "url": "https://example.com/SomePack.zip",
      "sha1": "40 位十六进制，小写",
      "size": 12345,
      "mc": ["1.20.1"]
    }
  ]
}
```

- `path`：相对当前游戏目录（版本隔离时就是 `versions/<版本>/`），**不能**越过它；以 `/` 结尾表示“目录”，配合 `name` 落盘。
- `name`：可选。给了就替换最后一段文件名，CDN 用哈希名、本地用可读名也就对得上了。
- `url`：可选。绝对地址，或相对顶层 `base_url`；省略时按 `path` 拼。
- `sha1`：**必填**，缺了整个条目被拒绝——没有哈希就没法比对。
- `size`：可选，给了就多校验一次长度。
- `mc`：可选，本条适用的游戏版本；不匹配则客户端跳过（不报错）。

完整字段说明与签名（`.sig`）机制见 [`../README.md`](../README.md) 与 [`../../docs/ASSETS_HELPER_DESIGN.md`](../../docs/ASSETS_HELPER_DESIGN.md)。

> 示例里的 `url` 指向 Modrinth CDN，是第三方资源；它只用于演示清单格式与下载链路，不属于本模组分发的内容。
