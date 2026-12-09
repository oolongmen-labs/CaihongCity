package com.caihongcity.chatroom;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * 聊天记录：内存环形缓冲 + 追加写入的 JSONL 文件。
 *
 * <p>只保留最近 {@code capacity} 条（默认 1024），文件里也只有这么多行：追加一条，
 * 超过上限就整体重写一次。消息量不大（几十 KB 一次重写），换来的是「文件里就是最近 1024 条」
 * 这个可以对外承诺的上限。</p>
 *
 * <p>{@code seq} 单调递增，重启后接着文件里的最大值继续，网页端用 {@code since} 增量补拉。</p>
 */
public final class ChatStore {

    /** 一条消息。kind：{@code chat}（游戏内聊天）/ {@code web}（网页发言）。 */
    public record Entry(long seq, long ts, String kind, String name, String uuid, String text) {

        JsonObject toJson() {
            final JsonObject o = new JsonObject();
            o.addProperty("seq", seq);
            o.addProperty("ts", ts);
            o.addProperty("kind", kind);
            o.addProperty("name", name == null ? "" : name);
            o.addProperty("uuid", uuid == null ? "" : uuid);
            o.addProperty("text", text);
            return o;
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

    private synchronized void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                final Entry entry = parse(line);
                if (entry == null) {
                    continue;
                }
                items.addLast(entry);
                seq = Math.max(seq, entry.seq());
                while (items.size() > capacity) {
                    items.removeFirst();
                }
                linesOnDisk++;
            }
        } catch (IOException e) {
            CaihongChatroom.LOGGER.warn("读取聊天记录 {} 失败：{}", file, e.toString());
            return;
        }
        if (linesOnDisk > capacity) {
            rewrite();
        }
    }

    private static Entry parse(String line) {
        try {
            final JsonObject o = JsonParser.parseString(line).getAsJsonObject();
            return new Entry(
                    o.get("seq").getAsLong(),
                    o.has("ts") ? o.get("ts").getAsLong() : System.currentTimeMillis(),
                    o.has("kind") ? o.get("kind").getAsString() : "chat",
                    o.has("name") ? o.get("name").getAsString() : "",
                    o.has("uuid") ? o.get("uuid").getAsString() : "",
                    o.has("text") ? o.get("text").getAsString() : "");
        } catch (Exception e) {
            return null;
        }
    }

    public synchronized Entry add(String kind, String name, String uuid, String text) {
        final Entry entry = new Entry(++seq, System.currentTimeMillis(), kind, name, uuid, text);
        items.addLast(entry);
        while (items.size() > capacity) {
            items.removeFirst();
        }
        append(entry);
        return entry;
    }

    private void append(Entry entry) {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.writeString(file, GSON.toJson(entry.toJson()) + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            linesOnDisk++;
            if (linesOnDisk > capacity) {
                rewrite();
            }
        } catch (IOException e) {
            CaihongChatroom.LOGGER.warn("写入聊天记录失败：{}", e.toString());
        }
    }

    /** 用内存里的可见窗口整体重写文件。 */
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
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            linesOnDisk = items.size();
        } catch (IOException e) {
            CaihongChatroom.LOGGER.warn("整理聊天记录失败：{}", e.toString());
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

    public synchronized long latestSeq() {
        return seq;
    }

    public int capacity() {
        return capacity;
    }
}