package com.caihongcity.chatroom;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 内存环形消息缓冲：只保留最近 {@code capacity} 条，进程内有效。
 *
 * <p>序号单调递增且跨重启保留不了——重启后从 1 开始，网页端靠 {@code since} 增量补拉，
 * 发现 {@code seq} 回退会自行清空重来。</p>
 */
public final class ChatLog {

    /** 一条消息。kind：chat（游戏内聊天）/ web（网页发送）/ system（系统消息）。 */
    public record Entry(long seq, long ts, String kind, String name, String uuid, String text) {
    }

    private final int capacity;
    private final ArrayDeque<Entry> items = new ArrayDeque<>();
    private long seq;
    private volatile Consumer<Entry> listener;

    public ChatLog(int capacity) {
        this.capacity = capacity;
    }

    public void onAppend(Consumer<Entry> listener) {
        this.listener = listener;
    }

    public synchronized Entry add(String kind, String name, String uuid, String text) {
        final Entry entry = new Entry(++seq, System.currentTimeMillis(), kind, name, uuid, text);
        items.addLast(entry);
        while (items.size() > capacity) {
            items.removeFirst();
        }
        final Consumer<Entry> sink = listener;
        if (sink != null) {
            sink.accept(entry);
        }
        return entry;
    }

    /** {@code since} 之后的消息；传入 0 表示要全部可见历史。 */
    public synchronized List<Entry> since(long since) {
        final List<Entry> out = new ArrayList<>();
        for (Entry e : items) {
            if (e.seq() > since) {
                out.add(e);
            }
        }
        return out;
    }

    public synchronized long latestSeq() {
        return seq;
    }
}
