package com.caihongcity.assets.client;

import com.caihongcity.assets.CaihongAssets;
import com.caihongcity.assets.Lang;
import com.caihongcity.assets.ui.AssetsScreen;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * 三个入口：标题屏幕按钮、物品栏界面按钮、客户端命令 {@code /caihong assets}。
 *
 * <p>按钮用 {@code fabric-screen-api-v1} 的 AFTER_INIT 挂，不写 Mixin——原版界面每次 init
 * 都会重建按钮，所以不会有重复或错位。</p>
 */
public final class EntryPoints {

    private EntryPoints() {
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof TitleScreen || screen instanceof InventoryScreen) {
                Screens.getButtons(screen).add(ButtonWidget.builder(
                                Text.literal(Lang.t("btn.titleEntry")),
                                b -> client.setScreen(new AssetsScreen(screen)))
                        .dimensions(6, entryY(scaledHeight), 80, 20)
                        .build());
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) ->
                dispatcher.register(ClientCommandManager.literal("caihong")
                        .then(ClientCommandManager.literal("assets")
                                .executes(ctx -> open(null))
                                .then(ClientCommandManager.literal("sync")
                                        .executes(ctx -> {
                                            final int opened = open(null);
                                            startSyncNextTick();
                                            return opened;
                                        })))));
    }

    private static void startSyncNextTick() {
        MinecraftClient.getInstance().execute(() -> CaihongAssets.requestAutoSync());
    }

    /**
     * 入口按钮的纵向位置。
     *
     * <p>原版标题屏会在左下角 {@code height - 10} 那行画客户端版本号，物品栏界面同一位置是空的。
     * 按钮高 20，放在 {@code height - 46} 时底边落在 {@code height - 26}，与那行文字留出 16 px，
     * 既压不住版本号，也不会被它盖掉。</p>
     */
    private static int entryY(int scaledHeight) {
        return scaledHeight - 46;
    }

    private static int open(Screen parent) {
        final MinecraftClient client = MinecraftClient.getInstance();
        if (CaihongAssets.manifest() == null && CaihongAssets.manifestError() != null) {
            CaihongAssets.LOGGER.info(Lang.t("status.manifestFailed", CaihongAssets.manifestError()));
        }
        client.execute(() -> client.setScreen(new AssetsScreen(parent)));
        return 1;
    }
}