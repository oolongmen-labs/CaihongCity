package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.Json;
import com.caihongcity.transit.tool.ToolPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 绑定操作的撤回栈：每次写盘前把 {@code bindings.json} 的原文存一份，最多保留 32 条。
 *
 * <p>目录 {@code map/.bindings-history/}，文件名是递增序号。撤回某一条 = 把它记录的「改前内容」
 * 写回，并丢弃它之后的记录（不支持重做）。</p>
 */
public final class BindHistory {

    public static final int CAPACITY = 32;

    private final ToolPaths paths;
    private final Revision revision;

    public BindHistory(ToolPaths paths, Revision revision) {
        this.paths = paths;
        this.revision = revision;
    }

    private Path dir() {
        return paths.mapDir().resolve(".bindings-history");
    }

    private Path file(long seq) {
        return dir().resolve(String.format("%06d.json", seq));
    }

    /** 在改动生效<b>之前</b>调用：把当前内容存一份。返回本条记录的序号。 */
    public synchronized long push(String action, String detail) {
        final Path bindings = paths.bindingsFile();
        final String before = Io.exists(bindings) ? Io.read(bindings) : null;
        final long seq = nextSeq();
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("seq", seq);
        record.put("at", Io.now());
        record.put("action", action);
        record.put("detail", detail == null ? "" : detail);
        record.put("before", before);
        try {
            Files.createDirectories(dir());
            Io.write(file(seq), Json.write(record));
        } catch (IOException e) {
            throw new IllegalStateException("写绑定历史失败：" + e.getMessage(), e);
        }
        prune();
        return seq;
    }

    /** 最近的在最前，最多 {@link #CAPACITY} 条；不含快照正文。 */
    public synchronized List<Map<String, Object>> list() {
        final List<Map<String, Object>> result = new ArrayList<>();
        for (Path path : files()) {
            try {
                final Map<String, Object> record = Json.parseObject(Io.read(path));
                final Map<String, Object> item = new LinkedHashMap<>();
                item.put("seq", (long) Json.number(record, "seq", 0));
                item.put("at", Json.string(record, "at", ""));
                item.put("action", Json.string(record, "action", ""));
                item.put("detail", Json.string(record, "detail", ""));
                result.add(item);
            } catch (RuntimeException ignored) {
                // 坏记录跳过
            }
        }
        result.sort(Comparator.comparingLong((Map<String, Object> m) -> (long) m.get("seq")).reversed());
        return result;
    }

    /** 撤回指定记录：恢复到它改动之前的状态，并丢弃它和它之后的记录。 */
    public synchronized Map<String, Object> undo(long seq) {
        final Path path = file(seq);
        if (!Io.exists(path)) {
            return Map.of("ok", false, "error", "没有这条记录：" + seq);
        }
        final Map<String, Object> record = Json.parseObject(Io.read(path));
        final String before = record.get("before") instanceof String text ? text : null;
        final Path bindings = paths.bindingsFile();
        if (before == null) {
            try {
                Files.deleteIfExists(bindings);
            } catch (IOException e) {
                throw new IllegalStateException("删除 bindings.json 失败：" + e.getMessage(), e);
            }
        } else {
            Io.write(bindings, before);
        }
        for (Path item : files()) {
            if (seqOf(item) >= seq) {
                try {
                    Files.deleteIfExists(item);
                } catch (IOException ignored) {
                    // 删不掉就留着，下次撤回还能用
                }
            }
        }
        revision.bump();
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("ok", true);
        root.put("seq", seq);
        root.put("action", Json.string(record, "action", ""));
        root.put("restoredFrom", before == null ? "（无绑定文件）" : "bindings.json");
        return root;
    }

    private void prune() {
        final List<Path> all = files();
        if (all.size() <= CAPACITY) {
            return;
        }
        for (Path path : all.subList(0, all.size() - CAPACITY)) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // 忽略
            }
        }
    }

    private long nextSeq() {
        long max = 0;
        for (Path path : files()) {
            max = Math.max(max, seqOf(path));
        }
        return max + 1;
    }

    private static long seqOf(Path path) {
        final String name = path.getFileName().toString();
        final int dot = name.lastIndexOf('.');
        try {
            return Long.parseLong(dot < 0 ? name : name.substring(0, dot));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private List<Path> files() {
        final List<Path> result = new ArrayList<>();
        if (!Files.isDirectory(dir())) {
            return result;
        }
        try (var stream = Files.list(dir())) {
            stream.filter(p -> p.getFileName().toString().endsWith(".json")).forEach(result::add);
        } catch (IOException e) {
            return result;
        }
        result.sort(Comparator.comparingLong(BindHistory::seqOf));
        return result;
    }
}
