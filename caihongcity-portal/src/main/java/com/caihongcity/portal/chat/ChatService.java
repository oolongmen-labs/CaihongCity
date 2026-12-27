package com.caihongcity.portal.chat;

import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 聊天服务：两个方向都通，但**都不进服务器控制台**。
 *
 * <ul>
 *   <li><b>游戏 → 网页</b>：玩家聊天（{@code CHAT_MESSAGE}）落库并推给网页订阅者；游戏内的显示不受影响
 *       （本来就在控制台与游戏里照常出现，这里只额外记一份）。</li>
 *   <li><b>网页 → 游戏</b>：网页发言落库后，逐条私发（{@code ServerPlayerEntity#sendMessage}）给**当时在线**的
 *       每一名玩家，所以只在在线玩家的客户端聊天框里出现，**不经过 {@code broadcast}，控制台一行都不写**。
 *       离线玩家看不到这段时间的消息——游戏内本来就只能看见自己在线的消息。</li>
 * </ul>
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
    private final List<Consumer<ChatStore.Entry>> listeners = new CopyOnWriteArrayList<>();
    /** 在线名单（玩家 UUID），网页用它把标签在「在线 / 离线」之间翻面。 */
    private final List<Consumer<List<String>>> presenceListeners = new CopyOnWriteArrayList<>();
    private volatile List<String> onlineUuids = List.of();
    private Thread ticker;
    private final Map<String, Long> lastSend = new ConcurrentHashMap<>();
    private final Map<String, LastSent> lastText = new ConcurrentHashMap<>();
    private volatile MinecraftServer server;

    public ChatService(ChatStore store) {
        this.store = store;
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) ->
                onGameChat(sender, message.getContent().getString()));
    }

    public void attach(MinecraftServer server) {
        this.server = server;
        this.onlineUuids = computeOnline();
        startTicker();
    }

    public void detach() {
        this.server = null;
        if (!onlineUuids.isEmpty()) {
            onlineUuids = List.of();
        }
    }

    /** 当前在线玩家的 UUID（排序后，便于比较变化）。 */
    public List<String> onlineUuids() {
        final MinecraftServer mc = server;
        if (mc == null) {
            return List.of();
        }
        final List<String> now = computeOnline();
        onlineUuids = now;
        return now;
    }

    private List<String> computeOnline() {
        final MinecraftServer mc = server;
        if (mc == null) {
            return List.of();
        }
        final List<String> list = new ArrayList<>();
        for (ServerPlayerEntity p : mc.getPlayerManager().getPlayerList()) {
            list.add(p.getUuidAsString());
        }
        Collections.sort(list);
        return List.copyOf(list);
    }

    /**
     * 每 2 秒比一次在线名单，变了就通知订阅者（SSE 里推一条 {@code presence}）。
     *
     * <p>不挂玩家上下线事件：成分不同（假玩家、断线重连）时事件会漏，轮询一次列表最省心，
     * 一个 sv 也就几十个人。</p>
     */
    private synchronized void startTicker() {
        if (ticker != null) {
            return;
        }
        ticker = new Thread(() -> {
            while (server != null) {
                try {
                    Thread.sleep(2_000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                final List<String> now = computeOnline();
                if (!now.equals(onlineUuids)) {
                    onlineUuids = now;
                    for (Consumer<List<String>> l : presenceListeners) {
                        try {
                            l.accept(now);
                        } catch (Exception ignored) {
                            // 单个订阅者出错不影响别人
                        }
                    }
                }
            }
        }, "CaihongChatroom-Presence");
        ticker.setDaemon(true);
        ticker.start();
    }

    public void addPresenceListener(Consumer<List<String>> listener) {
        presenceListeners.add(listener);
    }

    public void removePresenceListener(Consumer<List<String>> listener) {
        presenceListeners.remove(listener);
    }

    public int onlineCount() {
        final MinecraftServer mc = server;
        return mc == null ? 0 : mc.getPlayerManager().getPlayerList().size();
    }

    public java.util.List<ChatStore.Entry> since(long since) {
        return store.since(since);
    }

    public java.util.List<ChatStore.Entry> before(long before, int limit) {
        return store.before(before, limit);
    }

    public boolean hasEarlier(long seq) {
        return store.hasEarlier(seq);
    }

    public int capacity() {
        return store.capacity();
    }

    public int stored() {
        return store.size();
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
        return sendFromWeb(key, name, uuid, raw, replyTo, "");
    }

    /**
     * @param tagColor 游客的标签底色（服务端按 IP 算好写进记录）；登录用户留空，由头像平均值决定
     */
    public ChatStore.Entry sendFromWeb(String key, String name, UUID uuid, String raw, long replyTo,
                                      String tagColor) {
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
        if (last != null && now - last < ChatroomConfig.get().cooldownMs()) {
            throw new IllegalStateException("发得太快了，稍等一下");
        }
        final long target = resolveReply(replyTo);
        lastSend.put(key, now);
        lastText.put(key, new LastSent(text, now));
        final ChatStore.Entry entry = publish(store.add("web", name,
                uuid == null ? "" : uuid.toString(), text, target, tagColor));
        mirrorToGame(entry);
        return entry;
    }

    /**
     * 网页发言 → 当时在线的每一名玩家（逐个 {@code sendMessage}）。
     *
     * <p>刻意不用 {@code server.getPlayerManager().broadcast(...)}：那个会同时写进服务器控制台，
     * 网页闲聊在日志里刷屏没有意义。这里只写客户端聊天框，控制台一行不留。</p>
     */
    private void mirrorToGame(ChatStore.Entry entry) {
        final MinecraftServer mc = server;
        if (mc == null || entry.deleted()) {
            return;
        }
        final MutableText line = Text.literal("[网页] ").formatted(Formatting.DARK_GRAY)
                .append(Text.literal("<" + entry.name() + "> ").formatted(Formatting.GRAY))
                .append(Text.literal(entry.text()).formatted(Formatting.WHITE));
        for (ServerPlayerEntity player : mc.getPlayerManager().getPlayerList()) {
            try {
                player.sendMessage(line, false);
            } catch (Exception ignored) {
                // 单个玩家掉线/阻塞不影响其它人
            }
        }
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
        final int max = ChatroomConfig.get().maxLength();
        return text.length() > max ? text.substring(0, max) : text;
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