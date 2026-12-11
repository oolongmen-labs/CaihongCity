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
        });
        // require_login_to_read=true 时，门户会在打开 /chat/ 前统一跳登录页，登录后自动回到 /chat/
        Portal.registerModule("chat", "聊天室", PATH, config.requireLoginToRead(),
                (exchange, session) -> web.handle(exchange));
    }

    static String pageUrl() {
        return com.caihongcity.portal.PortalConfig.get().baseUrl() + "/chat/";
    }

    static String encodedNext() {
        return URLEncoder.encode(PATH, StandardCharsets.UTF_8);
    }
}