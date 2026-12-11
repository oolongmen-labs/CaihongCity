package com.caihongcity.map;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * OPanel 兼容检查。
 *
 * <p>装了 OPanel 时，线路图工具由兼容扩展 {@code caihongcity-map-opanel} 提供，地图模组自己不再监听端口。
 * 若 {@code opanel/extensions/} 下找不到这个扩展，管理员的工具页会整个消失——所以在控制台和
 * 有权限的玩家进服时明确提示一次，而不是只在启动日志里写一行。</p>
 *
 * <p>每次进服都重新检查：管理员装上扩展后不用重启就能看到提示消失。</p>
 */
public final class OpanelCompat {

    public static final String OPANEL_MOD_ID = "opanel";
    public static final String EXTENSION_JAR_PREFIX = "caihongcity-map-opanel";

    private OpanelCompat() {
    }

    /** 当前是否装了 OPanel。 */
    public static boolean opanelPresent() {
        return FabricLoader.getInstance().isModLoaded(OPANEL_MOD_ID);
    }

    /** OPanel 扩展目录：{@code <游戏目录>/opanel/extensions}。 */
    public static Path extensionsDir() {
        return FabricLoader.getInstance().getGameDir().resolve("opanel").resolve("extensions");
    }

    /** 扩展 jar 是否存在（文件名前缀匹配，兼容带版本号的文件名）。 */
    public static boolean extensionInstalled() {
        final Path dir = extensionsDir();
        if (!Files.isDirectory(dir)) {
            return false;
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.anyMatch(p -> {
                final String name = p.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                return name.startsWith(EXTENSION_JAR_PREFIX) && name.endsWith(".jar");
            });
        } catch (Exception e) {
            return false;
        }
    }

    /** 需要提示：装了 OPanel 但兼容扩展没装。 */
    public static boolean missing() {
        return opanelPresent() && !extensionInstalled();
    }

    /** 进服提示：只发给有权限的玩家（权限等级 ≥ 2），避免打扰普通玩家。 */
    public static void registerJoinNotice() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (!missing() || !handler.player.hasPermissionLevel(2)) {
                return;
            }
            handler.player.sendMessage(Text.literal("[彩虹市] 检测到 OPanel，但没有找到线路图兼容扩展。")
                    .formatted(Formatting.YELLOW), false);
            handler.player.sendMessage(Text.literal("[CaihongCity] OPanel detected, but the tool extension is missing. ")
                    .formatted(Formatting.GRAY)
                    .append(Text.literal("把 caihongcity-map-opanel-*.jar 放进 opanel/extensions/")
                            .formatted(Formatting.AQUA)
                            .styled(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Text.literal("OPanel 只会加载 opanel/extensions/ 下的扩展 jar"))))), false);
        });
    }

    /** 启动时打一段可读的提示；返回是否缺失。 */
    public static boolean logStartupState() {
        if (!opanelPresent()) {
            return false;
        }
        if (extensionInstalled()) {
            CaihongMap.LOGGER.info("检测到 OPanel 与兼容扩展，线路图工具由 OPanel 面板提供（{}）", extensionsDir());
            return false;
        }
        CaihongMap.LOGGER.warn("");
        CaihongMap.LOGGER.warn("================ 彩虹市：缺少 OPanel 兼容扩展 ================");
        CaihongMap.LOGGER.warn("检测到 OPanel，但没有在 {} 下找到 {}-*.jar", extensionsDir(), EXTENSION_JAR_PREFIX);
        CaihongMap.LOGGER.warn("后果：线路图工具的网页入口不会出现在 OPanel 面板里（地图本身正常）。");
        CaihongMap.LOGGER.warn("处理：把 caihongcity-map-opanel 的 jar 放进上面的目录，再重载 OPanel 扩展。");
        CaihongMap.LOGGER.warn("不装 OPanel 时无需这个扩展，地图会自己监听 config.json 里 tool.port。");
        CaihongMap.LOGGER.warn("=============================================================");
        CaihongMap.LOGGER.warn("");
        return true;
    }
}