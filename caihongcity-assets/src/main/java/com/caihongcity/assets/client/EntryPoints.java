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
                        .dimensions(6, scaledHeight - 26, 80, 20)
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

    private static int open(Screen parent) {
        final MinecraftClient client = MinecraftClient.getInstance();
        if (CaihongAssets.manifest() == null && CaihongAssets.manifestError() != null) {
            CaihongAssets.LOGGER.info(Lang.t("status.manifestFailed", CaihongAssets.manifestError()));
        }
        client.execute(() -> client.setScreen(new AssetsScreen(parent)));
        return 1;
    }
}