package com.caihongcity.assets;

import com.caihongcity.assets.manifest.Manifest;
import com.caihongcity.assets.manifest.ManifestClient;
import com.caihongcity.assets.ui.AssetsScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 彩虹市：资源助手（仅客户端）。
 *
 * <p>启动时后台拉一次远端清单（可在配置里关掉），玩家在界面里按按钮才开始真正下载：
 * 先把清单和本地文件逐个比对（SHA-1），只下载「缺失」和「内容不同」的，
 * 相同的文件一个字节都不动。默认不删本地多出来的文件。</p>
 *
 * <p>入口：按键打开（默认未绑定，在「控制 → 按键绑定」里自选）后点「同步资源」；
 * 也可以直接看 {@link AssetsScreen}。</p>
 */
public final class CaihongAssets implements ClientModInitializer {

    public static final String MOD_ID = "caihongcity_assets";
    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongAssets");
    public static final String VERSION = FabricLoader.getInstance()
            .getModContainer(MOD_ID)
            .map(c -> c.getMetadata().getVersion().getFriendlyString())
            .orElse("dev");

    private static final String KEY_CATEGORY = "key.caihongcity_assets.category";
    private static final String KEY_OPEN = "key.caihongcity_assets.open";

    private static volatile Manifest manifest;
    private static volatile String manifestError;
    private static volatile long manifestFetchedAt;
    private static KeyBinding openKey;
    private static volatile com.caihongcity.assets.sync.SyncPlan lastPlan;
    private static volatile boolean autoSyncRequested;

    @Override
    public void onInitializeClient() {
        AssetsConfig config = AssetsConfig.load();
        LOGGER.info("彩虹市：资源助手已加载，配置 {}，清单 {}（{}）", AssetsConfig.RELATIVE,
                config.manifestUrl(), config.usingExampleManifest() ? "内置示例" : "配置指定");

        com.caihongcity.assets.client.EntryPoints.register();

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                KEY_OPEN, InputUtil.Type.KEYSYM, keyCodeOf(config.openKey()), KEY_CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                client.setScreen(new AssetsScreen());
            }
        });

        // 启动动作按配置：只拉清单 / 拉清单并自动比对（不下载）/ 什么都不做
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            final AssetsConfig cfg = AssetsConfig.get();
            if (cfg.startup() == AssetsConfig.Startup.MANUAL) {
                return;
            }
            if (cfg.cleanupPart()) {
                cleanupStaleParts(cfg);
            }
            refreshManifestAsync(false);
        });

        if (config.usingExampleManifest()) {
            LOGGER.info("manifest_url 为空：本次使用内置示例清单 {}（可在设置页改成自己的链接）",
                    AssetsConfig.DEFAULT_MANIFEST_URL);
        }
    }

    /**
     * 把配置里的按键名解析成 GLFW 键码：{@code K}、{@code F7}、{@code right_shift}、{@code escape} 都行，
     * 空或认不出来的返回 {@code GLFW_KEY_UNKNOWN}（＝未绑定，玩家可在原版按键绑定里自选）。
     */
    public static int keyCodeOf(String name) {
        if (name == null || name.isBlank()) {
            return GLFW.GLFW_KEY_UNKNOWN;
        }
        String n = name.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
        if (n.startsWith("key.keyboard.")) {
            n = n.substring("key.keyboard.".length());
        }
        try {
            final InputUtil.Key key = InputUtil.fromTranslationKey("key.keyboard." + n);
            return key.getCode();
        } catch (Exception e) {
            LOGGER.warn("按键名无法识别：{}（改为未绑定）", name);
            return GLFW.GLFW_KEY_UNKNOWN;
        }
    }

    /** 启动时清掉过期残留的 {@code .part}（默认保留 7 天，0 天＝全部清掉）。 */
    private static void cleanupStaleParts(AssetsConfig config) {
        final Path root = config.rootDir();
        final long cutoff = System.currentTimeMillis() - (long) config.partKeepDays() * 24L * 3600L * 1000L;
        final int[] removed = {0};
        try (var walk = Files.walk(root, 6)) {
            walk.filter(Files::isRegularFile)
                    .filter(f -> f.getFileName().toString().endsWith(".part"))
                    .forEach(f -> {
                        try {
                            if (Files.getLastModifiedTime(f).toMillis() < cutoff) {
                                Files.deleteIfExists(f);
                                removed[0]++;
                            }
                        } catch (Exception ignored) {
                            // 单个文件失败不影响启动
                        }
                    });
        } catch (Exception e) {
            LOGGER.debug("清理残留 .part 时出错：{}", e.toString());
        }
        if (removed[0] > 0) {
            LOGGER.info("已清理 {} 个过期 .part", removed[0]);
        }
    }

    /** 后台重拉清单；{@code verbose} 为真时把结果打到日志。 */
    public static void refreshManifestAsync(boolean verbose) {
        manifestError = null;
        ManifestClient.fetchAsync(AssetsConfig.get()).whenComplete((m, err) -> {
            if (err != null) {
                manifestError = rootMessage(err);
                if (verbose) {
                    LOGGER.warn("拉取清单失败：{}", manifestError);
                }
                return;
            }
            manifest = m;
            manifestFetchedAt = System.currentTimeMillis();
            LOGGER.info("资源清单已就绪：版本 {}，{} 个文件", m.version(), m.files().size());
            if (AssetsConfig.get().startup() == AssetsConfig.Startup.CHECK_ONLY) {
                // 只比对不下载：算一遍哈希，把结果留给界面直接看
                new Thread(() -> {
                    final com.caihongcity.assets.sync.SyncPlan plan =
                            com.caihongcity.assets.sync.SyncPlan.build(m, AssetsConfig.get());
                    lastPlan = plan;
                    LOGGER.info("启动比对完成：共 {} 个，已一致 {} 个，待下载 {} 个",
                            plan.total(), plan.sameCount(), plan.pending().size());
                }, "caihong-assets-startup-check").start();
            }
        });
    }

    public static Manifest manifest() {
        return manifest;
    }

    public static String manifestError() {
        return manifestError;
    }

    /** 命令 {@code /caihong assets sync} 用：打开界面后自动开始下载默认勾选项。 */
    public static void requestAutoSync() {
        autoSyncRequested = true;
    }

    /** 界面初始化时取一次，取完即清。 */
    public static boolean consumeAutoSync() {
        final boolean v = autoSyncRequested;
        autoSyncRequested = false;
        return v;
    }

    public static com.caihongcity.assets.sync.SyncPlan lastPlan() {
        return lastPlan;
    }

    public static void setLastPlan(com.caihongcity.assets.sync.SyncPlan plan) {
        lastPlan = plan;
    }

    public static long manifestFetchedAt() {
        return manifestFetchedAt;
    }

    public static AssetsConfig config() {
        return AssetsConfig.get();
    }

    /** 打开资源助手界面（主线程调用）。 */
    public static void openScreen() {
        MinecraftClient.getInstance().setScreen(new AssetsScreen());
    }

    private static String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null) {
            cur = cur.getCause();
        }
        return cur.getMessage() == null ? cur.getClass().getSimpleName() : cur.getMessage();
    }
}