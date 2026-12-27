package com.caihongcity.portal.chat;

import com.caihongcity.portal.Portal;
import com.caihongcity.portal.PortalConfig;
import com.caihongcity.portal.account.SessionStore;
import com.caihongcity.portal.chat.web.ChatWeb;
import com.caihongcity.portal.chat.web.Viewer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

/**
 * 聊天室的后端：只出数据（{@code /chat/api/*}），页面在网页端仓库里。
 *
 * <ul>
 *   <li>游戏里玩家说的话进网页并落盘，控制台照常显示（不拦截原版聊天）；</li>
 *   <li>网页里说的话落盘，并逐个 {@code sendMessage} 给当时在线的玩家——<b>不进服务器控制台</b>；</li>
 *   <li>最近 {@code history_size}（默认 1000，可配）条存在 {@code config/caihongcity-chatroom/history.jsonl}，
 *       超出按容量裁剪，网页端本地缓存不受影响。</li>
 * </ul>
 *
 * <p>接口挂在网页接口的 {@code /chat/api/} 下，与门户共用同一个端口（默认 8890）与同一份会话 Cookie。
 * 独立端口那套已经删除：配置文件里残留的 {@code standalone_port} / {@code standalone_bind}
 * 以及昵称登录相关键会在启动时被清掉。</p>
 */
public final class ChatroomModule {

    /** 页面挂载点：门户基地址 + 这一段。 */
    public static final String PATH = "/chat/";

    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongChatroom");

    private static ChatroomConfig config;
    private static ChatService service;

    private ChatroomModule() {
    }

    /** 由 {@link com.caihongcity.portal.CaihongPortal} 在门户初始化时调用；重复调用无副作用。 */
    public static void init() {
        if (service != null) {
            return;
        }
        final int keys = L10n.registerIntoServerLang();
        if (keys > 0) {
            LOGGER.info("聊天室已接入 ServerLang：{} 条文案", keys);
        }
        config = ChatroomConfig.get();
        // 标签底色的缓存：重启后不用重新拉一遍头像
        TagColors.load(ChatroomConfig.dir().resolve("tag-colors.json"));
        service = new ChatService(new ChatStore(ChatroomConfig.dir().resolve("history.jsonl"), config.historySize()));

        registerWeb();
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> ChatCommand.register(dispatcher));

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            service.attach(server);
            LOGGER.info("聊天接口就绪：记录上限 {} 条，聊天页 {}", config.historySize(), pageUrl());
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> service.detach());

        LOGGER.info("聊天接口已挂载 /chat/api/*，配置 {}（页面由网页端托管）", ChatroomConfig.RELATIVE);
    }

    /** 把 {@code /chat/} 注册成门户的一个子页面，身份直接用门户会话。 */
    private static void registerWeb() {
        final ChatWeb web = new ChatWeb("/chat", service, exchange -> {
            final SessionStore.Session session = Portal.session(exchange);
            if (session == null) {
                return new Viewer(null, null, false, Portal.loginUrl(PATH));
            }
            return new Viewer(session.name(), session.uuid(), true, null);
        }, avatars(config));
        // 聊天室永远允许打开：游客能不能发言由 allow_guest_send 决定，页面本身不拦访问
        Portal.registerModule("chat", "聊天室", PATH, false, (exchange, session) -> web.handle(exchange));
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
            final PortalConfig portal = PortalConfig.get();
            source = switch (portal.provider()) {
                case "microsoft" -> "mojang";
                case "yggdrasil_connect" -> "littleskin";
                case "yggdrasil" -> portal.yggdrasilApiRoot().toLowerCase(Locale.ROOT)
                        .contains("littleskin") ? "littleskin" : "mojang";
                default -> "off";
            };
        }
        return switch (source.toLowerCase(Locale.ROOT)) {
            case "mojang" -> "https://mc-heads.net/avatar/{uuid}/64";
            case "littleskin" -> "https://littleskin.cn/avatar/player/{uuid}";
            default -> "";
        };
    }

    public static ChatroomConfig config() {
        return config;
    }

    /** 聊天服务（命令层撤回等管理动作要用）。 */
    public static ChatService service() {
        return service;
    }

    /** 网页地址：门户基地址 + {@code /chat/}。 */
    public static String pageUrl() {
        try {
            return PortalConfig.get().baseUrl() + PATH;
        } catch (Throwable ignored) {
            return PATH;
        }
    }
}
