package com.caihongcity.chatroom;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 彩虹市：聊天室 —— 网页侧参与服务器聊天（只读游戏、发言不回流）。
 *
 * <ul>
 *   <li>游戏里玩家说的话会进网页并落盘；</li>
 *   <li>网页里说的话只在网页里，不广播进游戏、不写服务端日志；</li>
 *   <li>最近 {@code history_size}（默认 1024）条存在 {@code config/caihongcity-chatroom/history.jsonl}。</li>
 * </ul>
 *
 * <p>装了门户时挂在门户 {@code /chat/}（复用门户账号，可选前置）；没装门户时自己监听
 * {@code standalone_port}，用昵称登录。</p>
 */
public final class CaihongChatroom implements ModInitializer {

    public static final String MOD_ID = "caihongcity_chatroom";
    public static final String PORTAL_MOD_ID = "caihongcity_portal";
    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongChatroom");

    private static ChatroomConfig config;
    private static ChatService service;
    private static StandaloneServer standalone;
    private static boolean portalMode;

    @Override
    public void onInitialize() {
        L10n.registerIntoServerLang();
        config = ChatroomConfig.get();
        final ChatStore store = new ChatStore(ChatroomConfig.dir().resolve("history.jsonl"), config.historySize());
        service = new ChatService(store, config);

        portalMode = FabricLoader.getInstance().isModLoaded(PORTAL_MOD_ID);
        if (portalMode) {
            try {
                PortalChatModule.register(service, config);
            } catch (Throwable t) {
                LOGGER.warn("接入门户失败，退化为独立模式：{}", t.toString());
                portalMode = false;
            }
        }
        if (!portalMode) {
            standalone = new StandaloneServer();
        }

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> ChatCommand.register(dispatcher));

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            service.attach(server);
            if (standalone != null) {
                standalone.start(service, config);
            }
            LOGGER.info("彩虹市：聊天室就绪（{}），记录上限 {} 条，网页 {}", portalMode ? "门户模式" : "独立模式",
                    config.historySize(), pageUrl());
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (standalone != null) {
                standalone.stop();
            }
            service.detach();
        });

        LOGGER.info("彩虹市：聊天室已加载，配置 {}，{}", ChatroomConfig.RELATIVE, portalMode ? "跟随门户网页" : "网页端口 " + config.port());
    }

    public static ChatroomConfig config() {
        return config;
    }

    public static boolean portalMode() {
        return portalMode;
    }

    /** 网页地址：门户模式拼接门户基地址，独立模式用本机端口。 */
    public static String pageUrl() {
        if (portalMode) {
            try {
                return PortalChatModule.pageUrl();
            } catch (Throwable ignored) {
                return "/chat/";
            }
        }
        return standalone == null ? "" : StandaloneServer.pageUrl(config.port());
    }
}