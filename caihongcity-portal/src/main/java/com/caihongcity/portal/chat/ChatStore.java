package com.caihongcity.portal.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * 聊天记录：内存环形缓冲 + **只追加**的 JSONL 文件。
 *
 * <p>借鉴主流聊天服务的存储形态（Discord/Slack 式的「事件日志 + 定期压缩」）：</p>
 * <ul>
 *   <li>每条消息只追加一行，不重写整个文件；</li>
 *   <li>撤回等改动也追加一行事件（{@code {"op":"delete","seq":N}}），加载时回放；</li>
 *   <li>文件行数超过 {@code capacity + slack} 时才整体压缩一次，把内存里的可见窗口写回去，
 *       事件行随之消失。这样稳态下绝大多数写入都是 O(1) 追加。</li>
 * </ul>
 *
 * <p>内存里只保留最近 {@code capacity} 条（默认 1024）；{@code seq} 单调递增，重启后接着文件里的
 * 最大值继续，网页端用 {@code since} 增量补拉。</p>
 */
public final class ChatStore {

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * 一条消息。
     *
     * @param seq     单调递增的序号，网页增量补拉的游标
     * @param id      短标识（8 位十六进制），给前端做节点索引与引用；旧数据回放时按 {@code s<seq>} 补齐
     * @param kind    {@code chat}（游戏内聊天）/ {@code web}（网页发言）
     * @param replyTo 引用的 {@code seq}，{@code 0} 表示不是引用
     * @param deleted  已撤回：{@code text} 已被清空，前端显示「该消息已被撤回」
     * @param tagColor 网页标签底色的线索：游客写死发消息时的 IP 颜色，玩家留空（读的时候按头像平均值算）
     */
    public record Entry(long seq, String id, long ts, String kind, String name, String uuid,
                        String text, long replyTo, boolean deleted, String tagColor) {

        JsonObject toJson() {
            final JsonObject o = new JsonObject();
            o.addProperty("seq", seq);
            o.addProperty("id", id);
            o.addProperty("ts", ts);
            o.addProperty("kind", kind);
            o.addProperty("name", name == null ? "" : name);
            o.addProperty("uuid", uuid == null ? "" : uuid);
            o.addProperty("text", text == null ? "" : text);
            if (replyTo > 0) {
                o.addProperty("reply_to", replyTo);
            }
            if (deleted) {
                o.addProperty("deleted", true);
            }
            if (tagColor != null && !tagColor.isBlank()) {
                o.addProperty("tag_color", tagColor);
            }
            return o;
        }

        /** 撤回后的形态：正文清空，其余保留（序号、作者、时间仍可用于审计）。 */
        Entry tombstone() {
            return new Entry(seq, id, ts, kind, name, uuid, "", replyTo, true, tagColor);
        }
    }

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private final Path file;
    private final int capacity;
    private final ArrayDeque<Entry> items = new ArrayDeque<>();
    private long seq;
    private int linesOnDisk;

    public ChatStore(Path file, int capacity) {
        this.file = file;
        this.capacity = Math.max(1, capacity);
        load();
    }

    /** 压缩阈值：超过容量再多留一点余量，避免稳态下每来一条就重写一次文件。 */
    private int compactAt() {
        return capacity + Math.max(64, capacity / 8);
    }

    private synchronized void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                linesOnDisk++;
                final JsonObject o = parseObject(line);
                if (o == null) {
                    continue;
                }
                if (o.has("op") && "delete".equals(o.get("op").getAsString())) {
                    applyTombstone(o.has("seq") ? o.get("seq").getAsLong() : 0L);
                    continue;
                }
                final Entry entry = entryOf(o);
                if (entry == null) {
                    continue;
                }
                items.addLast(entry);
                seq = Math.max(seq, entry.seq());
                while (items.size() > capacity) {
                    items.removeFirst();
                }
            }
        } catch (IOException e) {
            ChatroomModule.LOGGER.warn("读取聊天记录 {} 失败：{}", file, e.toString());
            return;
        }
        if (linesOnDisk > compactAt()) {
            rewrite();
        }
    }

    private static JsonObject parseObject(String line) {
        try {
            return JsonParser.parseString(line).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static Entry entryOf(JsonObject o) {
        try {
            final long seq = o.get("seq").getAsLong();
            final String id = o.has("id") && !o.get("id").isJsonNull() && !o.get("id").getAsString().isBlank()
                    ? o.get("id").getAsString() : "s" + seq;
            return new Entry(
                    seq,
                    id,
                    o.has("ts") ? o.get("ts").getAsLong() : System.currentTimeMillis(),
                    o.has("kind") ? o.get("kind").getAsString() : "chat",
                    o.has("name") ? o.get("name").getAsString() : "",
                    o.has("uuid") ? o.get("uuid").getAsString() : "",
                    o.has("text") ? o.get("text").getAsString() : "",
                    o.has("reply_to") ? o.get("reply_to").getAsLong() : 0L,
                    o.has("deleted") && o.get("deleted").getAsBoolean(),
                    o.has("tag_color") && !o.get("tag_color").isJsonNull() ? o.get("tag_color").getAsString() : "");
        } catch (Exception e) {
            return null;
        }
    }

    /** 内存里把某条换成撤回形态（不落盘）。 */
    private void applyTombstone(long seq) {
        if (seq <= 0) {
            return;
        }
        final List<Entry> rebuilt = new ArrayList<>(items.size());
        for (Entry e : items) {
            rebuilt.add(e.seq() == seq && !e.deleted() ? e.tombstone() : e);
        }
        items.clear();
        items.addAll(rebuilt);
    }

    public synchronized Entry add(String kind, String name, String uuid, String text) {
        return add(kind, name, uuid, text, 0L, "");
    }

    public synchronized Entry add(String kind, String name, String uuid, String text, long replyTo) {
        return add(kind, name, uuid, text, replyTo, "");
    }

    /**
     * @param tagColor 游客发言时按 IP 算出的标签底色（{@code RRGGBB}）；玩家聊天留空
     */
    public synchronized Entry add(String kind, String name, String uuid, String text, long replyTo,
                                  String tagColor) {
        final long next = ++seq;
        final Entry entry = new Entry(next, newId(), System.currentTimeMillis(), kind,
                name == null ? "" : name, uuid == null ? "" : uuid,
                text == null ? "" : text, Math.max(0L, replyTo), false,
                tagColor == null ? "" : tagColor);
        items.addLast(entry);
        while (items.size() > capacity) {
            items.removeFirst();
        }
        append(entry.toJson());
        return entry;
    }

    private static String newId() {
        return String.format("%08x", RANDOM.nextInt());
    }

    /**
     * 撤回一条：内存改成撤回形态并追加一条事件行。
     *
     * @return 撤回后的条目；找不到或已撤回返回 {@code null}
     */
    public synchronized Entry tombstone(long target) {
        Entry hit = null;
        for (Entry e : items) {
            if (e.seq() == target) {
                hit = e;
                break;
            }
        }
        if (hit == null || hit.deleted()) {
            return null;
        }
        applyTombstone(target);
        final JsonObject op = new JsonObject();
        op.addProperty("op", "delete");
        op.addProperty("seq", target);
        append(op);
        Entry out = null;
        for (Entry e : items) {
            if (e.seq() == target) {
                out = e;
                break;
            }
        }
        return out;
    }

    /** 按 {@code seq} 取一条（含已撤回的）。 */
    public synchronized Entry find(long target) {
        for (Entry e : items) {
            if (e.seq() == target) {
                return e;
            }
        }
        return null;
    }

    private void append(JsonObject json) {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.writeString(file, GSON.toJson(json) + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            linesOnDisk++;
            if (linesOnDisk > compactAt()) {
                rewrite();
            }
        } catch (IOException e) {
            ChatroomModule.LOGGER.warn("写入聊天记录失败：{}", e.toString());
        }
    }

    /** 用内存里的可见窗口整体重写文件（同时清掉已消化的事件行）。 */
    private void rewrite() {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            final StringBuilder sb = new StringBuilder();
            for (Entry e : items) {
                sb.append(GSON.toJson(e.toJson())).append(System.lineSeparator());
            }
            final Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            linesOnDisk = items.size();
        } catch (IOException e) {
            ChatroomModule.LOGGER.warn("整理聊天记录失败：{}", e.toString());
        }
    }

    /** {@code since} 之后的消息，按时间升序；{@code since = 0} 表示要全部可见历史。 */
    public synchronized List<Entry> since(long since) {
        final List<Entry> out = new ArrayList<>();
        for (Entry e : items) {
            if (e.seq() > since) {
                out.add(e);
            }
        }
        return out;
    }

    /**
     * 取 {@code before} 之前的最近 {@code limit} 条，按 {@code seq} 升序（网页上滑加载更早的消息）。
     *
     * @param before 取 {@code seq < before}；{@code <= 0} 表示「从最新的往回收」
     * @param limit  最多几条（服务端会夹到 1–200）
     */
    public synchronized List<Entry> before(long before, int limit) {
        final int want = Math.max(1, Math.min(200, limit));
        final List<Entry> window = new ArrayList<>(Math.min(items.size(), want));
        for (java.util.Iterator<Entry> it = items.descendingIterator(); it.hasNext(); ) {
            final Entry e = it.next();
            if (before > 0 && e.seq() >= before) {
                continue;
            }
            window.add(e);
            if (window.size() >= want) {
                break;
            }
        }
        java.util.Collections.reverse(window);
        return window;
    }

    /** {@code seq} 之前是否还有更早的消息（网页判断「还能不能继续上滑」）。 */
    public synchronized boolean hasEarlier(long seq) {
        return !items.isEmpty() && items.peekFirst().seq() < seq;
    }

    public synchronized int size() {
        return items.size();
    }

    public synchronized long latestSeq() {
        return seq;
    }

    public int capacity() {
        return capacity;
    }
}
