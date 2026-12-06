package com.caihongcity.chatroom;

import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.UUID;

/**
 * 游戏聊天 ⇄ 网页的桥。
 *
 * <p>读：订阅 Fabric 的 {@code CHAT_MESSAGE}（玩家聊天）与可选的 {@code GAME_MESSAGE}（进出服、死亡等）。
 * 写：以系统消息广播「[网页] 名字：内容」。</p>
 *
 * <p><b>为什么不用玩家身份发送：</b>1.20.1 的聊天带签名链，服务端无法替玩家伪造一条
 * 客户端会验签通过的聊天消息；强行冒充会触发「不安全聊天」提示。 所以 用系统消息，
 * 颜色与来源都明确标成网页，不误导。</p>
 */
public final class ChatBridge {

    private final ChatLog log;
    private final ChatroomConfig config;
    private volatile MinecraftServer server;
    /** 自己广播时置位，避免 GAME_MESSAGE 把同一条再记一遍。 */
    private volatile boolean broadcasting;

    public ChatBridge(ChatLog log, ChatroomConfig config) {
        this.log = log;
        this.config = config;
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> onChat(message.getContent().getString(), sender));
        if (config.includeSystem()) {
            ServerMessageEvents.GAME_MESSAGE.register((mcServer, message, overlay) -> {
                if (!overlay && !broadcasting) {
                    log.add("system", "", "", clean(message.getString()));
                }
            });
        }
    }

    public void attach(MinecraftServer server) {
        this.server = server;
    }

    public void detach() {
        this.server = null;
    }

    public int onlineCount() {
        final MinecraftServer mc = server;
        return mc == null ? 0 : mc.getPlayerManager().getPlayerList().size();
    }

    private void onChat(String raw, ServerPlayerEntity sender) {
        final String name = sender.getGameProfile().getName();
        String text = clean(raw);
        // 某些情况下 getContent() 会带上 "<名字> " 前缀，去掉避免网页里出现两次
        final String prefix = "<" + name + ">";
        if (text.startsWith(prefix)) {
            text = text.substring(prefix.length()).trim();
        }
        log.add("chat", name, sender.getUuidAsString(), text);
    }

    /**
     * 网页发一条消息。
     *
     * @return 写入历史的消息；服务器还没起来时抛 {@link IllegalStateException}
     */
    public ChatLog.Entry sendFromWeb(UUID uuid, String name, String text) {
        final MinecraftServer mc = server;
        if (mc == null) {
            throw new IllegalStateException("服务器尚未就绪");
        }
        if (config.requireOnline() && mc.getPlayerManager().getPlayer(uuid) == null) {
            throw new IllegalStateException("玩家不在线，按配置不能从网页发言");
        }
        final String clean = clean(text);
        try {
            broadcasting = true;
            mc.getPlayerManager().broadcast(
                    Text.literal("[网页] " + name + "：").formatted(Formatting.GRAY)
                            .append(Text.literal(clean).formatted(Formatting.WHITE)),
                    false);
        } finally {
            broadcasting = false;
        }
        return log.add("web", name, uuid.toString(), clean);
    }

    /** 去掉控制字符与 § 颜色符，避免把网页当终端注入。 */
    static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        final StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            final char c = raw.charAt(i);
            if (c == '§' || c < 0x20 || c == 0x7f) {
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }
}
