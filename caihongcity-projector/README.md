# 彩虹市：投影仪（caihongcity_projector）

把图片投到世界里的投影仪方块。对 **SlideShow / Slideshow(Fabric)** 的改版，面向彩虹市整合包
（Fabric 1.20.1）。

- 上游：`teaconmc/SlideShow` → `jonafanho/Slideshow` → `AIDA64S/Slideshow`（1.20.1 分支）
- 许可：BSD-3-Clause，见 `LICENSE`；改动清单与第三方库见 `NOTICE.md`

## 用法

**合成**（原版材料）

```
铁锭 玻璃 铁锭
玻璃 红石 玻璃
铁锭 铁锭 铁锭
```

装了 **钢云纪元：生存**（`steelcloud-survival`）时，额外解锁一条同类配方：

```
铝锭 玻璃 铝锭
玻璃 红石 玻璃
铝锭 铝锭 铝锭
```

`steelcloud:aluminum_alloy_ingot` 合成的投影仪与铁版**功能完全一致**，只是外观/成本不同。
这条配方不是常驻 JSON，而是检测到钢云生存时才挂载的内置数据包
（`resourcepacks/aluminum_compat/`），没装钢云时连解析都不会发生。

**图片位置**：右键投影仪打开 GUI，在「图片链接」里填两种写法之一。

| 写法 | 例子 | 说明 |
| --- | --- | --- |
| 在线图片 | `https://example.com/slide.png` | PNG/JPG/GIF/WebP，动图可播放 |
| 资源包图片 | `pack:caihongcity_projector:textures/slides/welcome.png` | 从已加载的资源包读，不走网络 |

`pack:` 的路径就是资源包内的真实路径（`assets/<命名空间>/textures/...`），因此：

- 整合包/服务器资源包里的图，玩家进服就能看，不需要外网；
- 服务器资源包（server-resource-pack）同样生效，因为它在客户端就是一份资源包；
- 玩家没装对应资源包时显示「加载失败」图标，不会崩；
- 服务端只存这个字符串，客户端各自解析，存档跨端通用。

## 与上游的差异

- 模组 id / 包名 / 资源命名空间迁移为 `caihongcity_projector` / `com.caihongcity.projector`，
  避免与上游 `slide_show` 撞车；
- **新增合成配方与方块掉落表**（上游两个版本都没有，拆了会永远消失）；
- **新增 `pack:` 资源包图片来源**；
- **新增服务端校验**：只接受 `http/https` 或合法 `pack:`，且写入者须在方块 32 格内
  （上游对任意坐标、任意内容都不校验）；
- 钢云纪元的铝合金兼容配方。

## 构建

```bash
./gradlew :caihongcity-projector:build
```

产物：`caihongcity-projector/build/libs/caihongcity-projector-<version>.jar`

> 本子项目使用 Mojang 官方映射（上游源码即官方映射），与同仓库 `caihongcity-currency` 的 yarn
> 映射互不影响；httpclient 相关包经 shadow 重定位，避免与其它模组内置版本冲突。
