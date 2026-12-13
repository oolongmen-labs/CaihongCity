package com.caihongcity.chatroom;

import com.caihongcity.chatroom.web.ChatWeb;
import com.caihongcity.chatroom.web.Viewer;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 没装门户时：自己在 {@code standalone_port} 上起一个聊天页。
 *
 * <p>身份不能借门户账号，退化成网页里填昵称（只防重名和限流，不做身份校验）。</p>
 */
final class StandaloneServer {

    private HttpServer server;
    private ExecutorService executor;

    static String pageUrl(int port) {
        return "http://localhost:" + port + "/";
    }

    /** 独立模式没有门户信息，auto 视为不显示头像；服主可用 avatar_url 或显式 source 指定。 */
    private static String avatars(ChatroomConfig config) {
        if (!config.avatarUrl().isBlank()) {
            return config.avatarUrl();
        }
        return switch (config.avatarSource().toLowerCase(java.util.Locale.ROOT)) {
            case "mojang" -> "https://mc-heads.net/avatar/{uuid}/64";
            case "littleskin" -> "https://littleskin.cn/avatar/player/{uuid}";
            default -> "";
        };
    }

    /** 独立模式的样式文件位置：{@code config/caihongcity-chatroom/custom.css}。 */
    private static java.nio.file.Path standaloneCss() {
        final java.nio.file.Path cfg = net.fabricmc.loader.api.FabricLoader.getInstance()
                .getConfigDir().resolve("caihongcity-chatroom");
        return cfg.resolve("custom.css");
    }

    synchronized void start(ChatService service, ChatroomConfig config) {
        if (server != null) {
            return;
        }
        final ChatWeb[] webRef = new ChatWeb[1];
        webRef[0] = new ChatWeb("", "standalone", service, config, exchange -> {
            final String name = webRef[0].nickname(exchange);
            return name == null ? Viewer.ANONYMOUS : new Viewer(name, null, true, null);
        }, avatars(config), "/custom.css", standaloneCss());
        try {
            executor = Executors.newCachedThreadPool(r -> {
                final Thread t = new Thread(r, "CaihongChatroom-Web");
                t.setDaemon(true);
                return t;
            });
            server = HttpServer.create(new InetSocketAddress(config.bind(), config.port()), 0);
            server.setExecutor(executor);
            server.createContext("/", exchange -> webRef[0].handle(exchange));
            server.start();
            CaihongChatroom.LOGGER.info("聊天室（独立模式）已监听 {}：{}", config.port(), pageUrl(config.port()));
        } catch (Exception e) {
            CaihongChatroom.LOGGER.warn("聊天室网页启动失败（端口 {}）：{}", config.port(), e.toString());
            stop();
        }
    }

    synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }
}