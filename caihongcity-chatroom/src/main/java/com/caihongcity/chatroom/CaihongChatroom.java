package com.caihongcity.chatroom;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 彩虹市：聊天室 —— 网页参与服务器聊天。
 *
 * <p>独立子模组：不依赖地图 / 交通 / MTR。生命周期跟随服务器：
 * {@code SERVER_STARTED} 开网页端口，{@code SERVER_STOPPING} 关。</p>
 */
public final class CaihongChatroom implements ModInitializer {

    public static final String MOD_ID = "caihongcity_chatroom";
    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongChatroom");

    @Override
    public void onInitialize() {
        final ChatroomConfig config = ChatroomConfig.get();
        final ChatLog log = new ChatLog(config.historySize());
        final LinkCodes codes = new LinkCodes(config.linkCodeMinutes());
        final Sessions sessions = new Sessions(config.sessionDays());
        final ChatBridge bridge = new ChatBridge(log, config);
        final ChatWebServer web = new ChatWebServer(config, log, bridge, sessions, codes);

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) ->
                ChatCommand.register(dispatcher, config, codes, web));

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            bridge.attach(server);
            web.start();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            web.stop();
            bridge.detach();
        });

        LOGGER.info("彩虹市：聊天室已加载，配置 {}，网页端口 {}（服务器启动后监听）", ChatroomConfig.path(), config.port());
    }
}
