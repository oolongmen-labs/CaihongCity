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

    @Override
    public void onInitializeClient() {
        AssetsConfig config = AssetsConfig.load();
        LOGGER.info("彩虹市：资源助手已加载，配置 {}，清单 {}", AssetsConfig.RELATIVE,
                config.manifestUrl().isBlank() ? "未配置" : config.manifestUrl());

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                KEY_OPEN, InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, KEY_CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                client.setScreen(new AssetsScreen());
            }
        });

        // 启动即拉清单：只拿索引，不动任何资源文件
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            if (AssetsConfig.get().autoCheckOnStart()) {
                refreshManifestAsync(false);
            }
        });

        if (config.manifestUrl().isBlank()) {
            LOGGER.warn("manifest_url 为空：资源助手不会下载任何东西，先在 {} 里填清单地址", AssetsConfig.RELATIVE);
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
        });
    }

    public static Manifest manifest() {
        return manifest;
    }

    public static String manifestError() {
        return manifestError;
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