# 第三方代码来源与许可

本子项目（`caihongcity_projector`，显示名「彩虹市：投影仪」）是对以下开源项目的改版（fork）：

- **SlideShow** — 原作者 TeaConMC（BloCamLimb、3TUSK、ustc-zzzz 等）
  https://github.com/teaconmc/SlideShow
- **Slideshow(Fabric)** — jonafanho、zbx1425、AIDA64S 的 Fabric 移植与增强维护
  https://github.com/jonafanho/Slideshow
  https://github.com/AIDA64S/Slideshow（1.20.1 分支，即本项目的直接上游）

许可证：**BSD 3-Clause**，全文见同目录 `LICENSE`。
按 BSD-3 要求，保留原始版权声明、许可条款与「不得以作者名义背书」条款；
`LICENSE` 中的版权方仍为 TeaConMC members and contributors，本项目不主张对上游代码的著作权。

## 本项目的独立改动

- 模组 id / 包名 / 资源命名空间迁移为 `caihongcity_projector` / `com.caihongcity.projector`；
- 新增合成配方与方块掉落表（上游两个版本都没有）；
- 新增 `pack:命名空间:路径` 图片位置协议，支持直接读取资源包内图片（含服务器资源包）；
- 新增服务端落盘校验（协议白名单 + 编辑距离限制）；
- 安装 `steelcloud-survival` 时按需挂载铝合金投影仪配方（内置数据包方式）。

## 未使用但参考过的项目

**SlideShowPlus**（Modrinth `slideshowplus`）仅作功能行为参考，**未复制其任何代码**。
原因见交付说明：该项目仓库不可访问，且 jar 内 `neoforge.mods.toml` 声明
`license="LGPL-3.0-only"`，与其在 Modrinth / CurseForge 页面声明的 BSD-3-Clause 相互矛盾，
无法据以确认授权条件。

## 内置的第三方库

- Apache HttpClient Cache 4.5.14（Apache-2.0），经 shadow 重定位后打包
- webp-imageio 0.1.6（Apache-2.0），用于 WebP 图片解码
