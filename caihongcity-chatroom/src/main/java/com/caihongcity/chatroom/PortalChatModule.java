package com.caihongcity.chatroom;

import com.caihongcity.chatroom.web.ChatWeb;
import com.caihongcity.chatroom.web.Viewer;
import com.caihongcity.portal.Portal;
import com.caihongcity.portal.account.SessionStore;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 装了门户时：把聊天页挂到门户的 {@code /chat/} 下，身份直接用门户会话。
 *
 * <p>这个类只在门户存在时才会被加载（见 {@link CaihongChatroom}），
 * 所以可以安全地直接引用 {@link Portal}。</p>
 */
final class PortalChatModule {

    static final String PATH = "/chat/";

    private PortalChatModule() {
    }

    static void register(ChatService service, ChatroomConfig config) {
        final ChatWeb web = new ChatWeb("/chat", "portal", service, config, exchange -> {
            final SessionStore.Session session = Portal.session(exchange);
            if (session == null) {
                return new Viewer(null, null, false, Portal.loginUrl(PATH));
            }
            return new Viewer(session.name(), session.uuid(), true, null);
        }, avatars(config),
                // 挂在门户下时直接复用门户那份 custom.css，全站只有一份样式文件
                com.caihongcity.portal.web.HtmlInject.CUSTOM_CSS, null);
        // 聊天室永远允许打开：require_login_to_read=true 时只是把访客改成只读（不发跳转、不拦访问）
        Portal.registerModule("chat", "聊天室", PATH, false,
                (exchange, session) -> web.handle(exchange));
    }

    /**
     * 头像地址模板：跟随服务器的登录方式。正版（microsoft）用原版皮肤站的头像，
     * LittleSkin（yggdrasil_connect 或 api_root 指向 littleskin）用 LittleSkin 的头像接口。
     */
    static String avatars(ChatroomConfig config) {
        if (!config.avatarUrl().isBlank()) {
            return config.avatarUrl();
        }
        String source = config.avatarSource();
        if ("auto".equalsIgnoreCase(source)) {
            final com.caihongcity.portal.PortalConfig portal = com.caihongcity.portal.PortalConfig.get();
            source = switch (portal.provider()) {
                case "microsoft" -> "mojang";
                case "yggdrasil_connect" -> "littleskin";
                case "yggdrasil" -> portal.yggdrasilApiRoot().toLowerCase(java.util.Locale.ROOT)
                        .contains("littleskin") ? "littleskin" : "mojang";
                default -> "off";
            };
        }
        return switch (source.toLowerCase(java.util.Locale.ROOT)) {
            case "mojang" -> "https://mc-heads.net/avatar/{uuid}/64";
            case "littleskin" -> "https://littleskin.cn/avatar/player/{uuid}";
            default -> "";
        };
    }

    static String pageUrl() {
        return com.caihongcity.portal.PortalConfig.get().baseUrl() + "/chat/";
    }

    static String encodedNext() {
        return URLEncoder.encode(PATH, StandardCharsets.UTF_8);
    }
}