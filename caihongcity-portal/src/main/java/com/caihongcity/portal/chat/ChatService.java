package com.caihongcity.portal.chat;

import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 聊天服务：游戏聊天 → 记录；网页发言 → 记录。
 *
 * <p><b>单向</b>：游戏里说的话会进网页；网页说的话只在网页里，不广播到游戏，
 * 也不写服务端日志——避免控制台被网页消息刷屏。想对游戏内说话请回游戏里说。</p>
 *
 * <p>只镜像玩家聊天（{@code CHAT_MESSAGE}），不镜像进服/退服/死亡这类系统消息。</p>
 */
public final class ChatService {

    /** 同一作者重复内容抑制窗口：双击、断线重试都落在这段时间里。 */
    private static final long DEDUPE_MS = 3_000L;

    /** 上一次发送的正文，用于重复抑制。 */
    private record LastSent(String text, long at) {
    }

    private final ChatStore store;
    private final ChatroomConfig config;
    private final List<Consumer<ChatStore.Entry>> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Long> lastSend = new ConcurrentHashMap<>();
    private final Map<String, LastSent> lastText = new ConcurrentHashMap<>();
    private volatile MinecraftServer server;

    public ChatService(ChatStore store, ChatroomConfig config) {
        this.store = store;
        this.config = config;
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) ->
                onGameChat(sender, message.getContent().getString()));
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

    public java.util.List<ChatStore.Entry> since(long since) {
        return store.since(since);
    }

    public long latestSeq() {
        return store.latestSeq();
    }

    public void addListener(Consumer<ChatStore.Entry> listener) {
        listeners.add(listener);
    }

    public void removeListener(Consumer<ChatStore.Entry> listener) {
        listeners.remove(listener);
    }

    private void onGameChat(ServerPlayerEntity sender, String raw) {
        final String name = sender.getGameProfile().getName();
        String text = clean(raw);
        // 1.20.1 的聊天内容有时带 "<名字> " 前缀，去掉避免网页里出现两次
        final String prefix = "<" + name + "> ";
        if (text.startsWith(prefix)) {
            text = text.substring(prefix.length()).trim();
        } else {
            final String bare = "<" + name + ">";
            if (text.startsWith(bare)) {
                text = text.substring(bare.length()).trim();
            }
        }
        if (text.isEmpty()) {
            return;
        }
        publish(store.add("chat", name, sender.getUuidAsString(), truncate(text)));
    }

    /**
     * 网页发言：只落库 + 推给网页，不进游戏。
     *
     * <p>借鉴主流聊天的三件套，避免重复和误触：</p>
     * <ul>
     *   <li><b>限流</b>：同一 {@code key} 在 {@code cooldown_ms} 内只收一条；</li>
     *   <li><b>重复抑制</b>：同一作者 3 秒内发完全相同的内容视为重发（双击 / 断线重试），直接拒绝；</li>
     *   <li><b>引用</b>：{@code replyTo} 指向的消息必须存在且未撤回，否则降级成普通消息。</li>
     * </ul>
     *
     * @param key     限流键（账号 UUID / 昵称 / 访客 IP），同一账号 {@code cooldown_ms} 内只收一条
     * @param replyTo 引用的 {@code seq}，{@code 0} 表示不引用
     * @throws IllegalStateException 触发限流、重复或内容为空
     */
    public ChatStore.Entry sendFromWeb(String key, String name, UUID uuid, String raw, long replyTo) {
        final String text = truncate(clean(raw));
        if (text.isEmpty()) {
            throw new IllegalStateException("内容为空");
        }
        final long now = System.currentTimeMillis();
        // 先看重复再看限流：窗口（3s）比冷却（默认 1s）长，反过来的话同内容重发只会被当成「太快」，
        // 前端拿不到真正的原因（双击、断线重试都会落在这里）。
        final LastSent prev = lastText.get(key);
        if (prev != null && prev.text().equals(text) && now - prev.at() < DEDUPE_MS) {
            throw new IllegalStateException("刚刚已经发过同样的内容");
        }
        final Long last = lastSend.get(key);
        if (last != null && now - last < config.cooldownMs()) {
            throw new IllegalStateException("发得太快了，稍等一下");
        }
        final long target = resolveReply(replyTo);
        lastSend.put(key, now);
        lastText.put(key, new LastSent(text, now));
        return publish(store.add("web", name, uuid == null ? "" : uuid.toString(), text, target));
    }

    public ChatStore.Entry sendFromWeb(String key, String name, UUID uuid, String raw) {
        return sendFromWeb(key, name, uuid, raw, 0L);
    }

    /** 引用目标必须存在且未撤回；不合法的引用静默降级为普通消息。 */
    private long resolveReply(long replyTo) {
        if (replyTo <= 0) {
            return 0L;
        }
        final ChatStore.Entry target = store.find(replyTo);
        return target == null || target.deleted() ? 0L : replyTo;
    }

    /**
     * 撤回一条消息（软删除）：正文清空、保留序号与作者，网页收到一次「已撤回」更新。
     *
     * <p>只在内存与聊天记录文件里生效，不打印消息正文，也不写服务端日志。</p>
     *
     * @return 撤回后的条目；不存在或已撤回返回 {@code null}
     */
    public ChatStore.Entry retract(long seq) {
        final ChatStore.Entry entry = store.tombstone(seq);
        if (entry != null) {
            publish(entry);
        }
        return entry;
    }

    private ChatStore.Entry publish(ChatStore.Entry entry) {
        for (Consumer<ChatStore.Entry> listener : listeners) {
            try {
                listener.accept(entry);
            } catch (Exception ignored) {
                // 单个订阅者出错不影响其它人
            }
        }
        return entry;
    }

    private String truncate(String text) {
        return text.length() > config.maxLength() ? text.substring(0, config.maxLength()) : text;
    }

    /** 去掉控制字符与 § 颜色符，并压掉换行，避免把网页当终端注入。 */
    public static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        final StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            final char c = raw.charAt(i);
            if (c == '§' || c < 0x20 || c == 0x7f) {
                if (c == '\n' || c == '\r') {
                    sb.append(' ');
                }
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }
}