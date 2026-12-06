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
import java.util.Objects;

/**
 * 绑定操作的时间线：撤回 / 重做（语义与主流编辑器一致，最多保留 {@link #CAPACITY} 步）。
 *
 * <p>目录 {@code map/.bindings-history/}：</p>
 * <ul>
 *   <li>{@code 000001.json … 0000NN.json} —— 第 N 次操作<b>执行前</b>的完整 {@code bindings.json}；</li>
 *   <li>{@code current.json} —— 时间线末端（最新一步之后）的状态；</li>
 *   <li>{@code index.json} —— {@code {cursor}}，光标＝当前已经生效的操作条数。</li>
 * </ul>
 *
 * <p>光标为 {@code c} 时，当前状态＝「执行完前 c 步」的结果：{@code c == N} 用 {@code current.json}，
 * 否则用第 {@code c+1} 条记录的改前内容。撤回只是把光标往回挪（不删记录），重做再挪回来；
 * <b>只有在撤回状态下执行新操作</b>时，才丢弃光标之后的记录（redo 分支）。</p>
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

    private Path indexFile() {
        return dir().resolve("index.json");
    }

    private Path currentFile() {
        return dir().resolve("current.json");
    }

    private Path file(long seq) {
        return dir().resolve(String.format("%06d.json", seq));
    }

    // ---------------------------------------------------------------- 写

    /** 在改动生效<b>之前</b>调用：把当前内容记成「第 N 步的改前状态」，光标前进一步。 */
    public synchronized void push(String action, String detail) {
        sync();
        final long cursor = cursor();
        long max = maxSeq();
        if (max == 0) {
            writeEntry(1, action, detail, currentBytes());
            writeCursor(1);
        } else {
            if (cursor < max) {
                dropAfter(cursor); // 撤回状态下的新操作：这一刻才丢弃重做分支
                max = cursor;
            }
            final long seq = max + 1;
            writeEntry(seq, action, detail, currentBytes());
            writeCursor(seq);
        }
        prune();
    }

    /**
     * 把时间线末端对齐到当前文件：只有光标在末端时才有意义（撤回态下文件是历史状态，不能覆盖 tip）。
     * 任何写操作/读取历史前调用一次，保证 {@code current.json} 永远等于「最新一步之后」的内容。
     */
    private void sync() {
        final long max = maxSeq();
        if (max == 0 || cursor() != max) {
            return;
        }
        final String now = currentBytes();
        final String saved = Io.exists(currentFile()) ? Io.read(currentFile()) : null;
        if (!Objects.equals(now, saved)) {
            Io.write(currentFile(), now == null ? "" : now);
        }
    }

    // ---------------------------------------------------------------- 读

    /** 时间线：按操作先后排列（旧→新），{@code applied} 表示该步当前是否生效。 */
    public synchronized Map<String, Object> list() {
        sync();
        final long cursor = cursor();
        final long max = maxSeq();
        final List<Map<String, Object>> items = new ArrayList<>();
        for (Path path : files()) {
            try {
                final Map<String, Object> record = Json.parseObject(Io.read(path));
                final Map<String, Object> item = new LinkedHashMap<>();
                final long seq = (long) Json.number(record, "seq", 0);
                item.put("seq", seq);
                item.put("at", Json.string(record, "at", ""));
                item.put("action", Json.string(record, "action", ""));
                item.put("detail", Json.string(record, "detail", ""));
                item.put("applied", seq <= cursor);
                item.put("current", seq == cursor);
                items.add(item);
            } catch (RuntimeException ignored) {
                // 坏记录跳过
            }
        }
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("capacity", CAPACITY);
        root.put("cursor", cursor);
        root.put("maxSeq", max);
        root.put("canUndo", cursor > 0);
        root.put("canRedo", cursor < max);
        root.put("items", items);
        return root;
    }

    /** 撤回一步：光标后退，恢复到「执行完前 cursor-1 步」的状态。 */
    public synchronized Map<String, Object> undo() {
        sync();
        final long cursor = cursor();
        if (cursor <= 0) {
            return fail("已经在最早的状态，没有可撤回的操作");
        }
        final long target = cursor - 1;
        final Map<String, Object> entry = readEntry(target + 1); // 第 target+1 步的改前状态
        applyState(stateAt(target));
        writeCursor(target);
        revision.bump();
        return ok(target, str(entry, "action"), str(entry, "detail"), "已撤回");
    }

    /** 重做一步：光标前进，恢复到「执行完前 cursor+1 步」的状态。 */
    public synchronized Map<String, Object> redo() {
        sync();
        final long cursor = cursor();
        final long max = maxSeq();
        if (cursor >= max) {
            return fail("已经是最新状态，没有可重做的操作");
        }
        final long target = cursor + 1;
        final Map<String, Object> entry = readEntry(target);
        applyState(stateAt(target));
        writeCursor(target);
        revision.bump();
        return ok(target, str(entry, "action"), str(entry, "detail"), "已重做");
    }

    /** 跳到某个时间点：{@code seq} 为 0 表示最初状态，为 {@code maxSeq} 表示最新状态。 */
    public synchronized Map<String, Object> jump(long seq) {
        sync();
        final long from = cursor();
        final long max = maxSeq();
        if (seq < 0 || seq > max) {
            return fail("时间点超出范围：" + seq);
        }
        applyState(stateAt(seq));
        writeCursor(seq);
        revision.bump();
        final Map<String, Object> root = ok(seq, "", "", seq < from ? "已回退" : "已前进");
        root.put("jumped", true);
        return root;
    }

    private String stateAt(long k) {
        if (k >= maxSeq()) {
            return currentState();
        }
        return str(readEntry(k + 1), "before");
    }

    // ---------------------------------------------------------------- 内部

    private Map<String, Object> ok(long cursor, String action, String detail, String note) {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("ok", true);
        root.put("cursor", cursor);
        root.put("maxSeq", maxSeq());
        root.put("canUndo", cursor > 0);
        root.put("canRedo", cursor < maxSeq());
        root.put("action", action == null ? "" : action);
        root.put("detail", detail == null ? "" : detail);
        root.put("note", note);
        return root;
    }

    private Map<String, Object> fail(String message) {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("ok", false);
        root.put("error", message);
        return root;
    }

    private String currentBytes() {
        final Path bindings = paths.bindingsFile();
        return Io.exists(bindings) ? Io.read(bindings) : null;
    }

    private String currentState() {
        return Io.exists(currentFile()) ? Io.read(currentFile()) : "";
    }

    private void applyState(String content) {
        final Path bindings = paths.bindingsFile();
        if (content == null || content.isEmpty()) {
            try {
                Files.deleteIfExists(bindings);
            } catch (IOException e) {
                throw new IllegalStateException("删除 bindings.json 失败：" + e.getMessage(), e);
            }
            return;
        }
        Io.write(bindings, content);
    }

    private void writeEntry(long seq, String action, String detail, String before) {
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("seq", seq);
        record.put("at", Io.now());
        record.put("action", action == null ? "" : action);
        record.put("detail", detail == null ? "" : detail);
        record.put("before", before);
        try {
            Files.createDirectories(dir());
            Io.write(file(seq), Json.write(record));
        } catch (IOException e) {
            throw new IllegalStateException("写绑定历史失败：" + e.getMessage(), e);
        }
    }

    private Map<String, Object> readEntry(long seq) {
        final Path path = file(seq);
        if (!Io.exists(path)) {
            return Map.of();
        }
        return Json.parseObject(Io.read(path));
    }

    private static String str(Map<String, Object> map, String key) {
        final Object value = map.get(key);
        return value instanceof String text ? text : null;
    }

    private long cursor() {
        if (!Io.exists(indexFile())) {
            return maxSeq();
        }
        try {
            final Map<String, Object> root = Json.parseObject(Io.read(indexFile()));
            return Math.max(0, (long) Json.number(root, "cursor", maxSeq()));
        } catch (RuntimeException e) {
            return maxSeq();
        }
    }

    private void writeCursor(long cursor) {
        try {
            Files.createDirectories(dir());
            Io.write(indexFile(), Json.write(Map.of("cursor", cursor)));
        } catch (IOException e) {
            throw new IllegalStateException("写绑定历史索引失败：" + e.getMessage(), e);
        }
    }

    /** 丢弃光标之后的记录（redo 分支）与旧的末端状态。 */
    private void dropAfter(long cursor) {
        for (Path path : files()) {
            if (seqOf(path) > cursor) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 删不掉就留着，撤回/重做仍按光标走
                }
            }
        }
        try {
            Files.deleteIfExists(currentFile());
        } catch (IOException ignored) {
            // 同上
        }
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
        final List<Path> kept = files();
        if (!kept.isEmpty() && cursor() < seqOf(kept.get(0))) {
            writeCursor(seqOf(kept.get(0)));
        }
    }

    private long maxSeq() {
        final List<Path> all = files();
        return all.isEmpty() ? 0 : seqOf(all.get(all.size() - 1));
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
            stream.filter(p -> {
                final String name = p.getFileName().toString();
                return name.endsWith(".json") && !name.equals("index.json") && !name.equals("current.json");
            }).forEach(result::add);
        } catch (IOException e) {
            return result;
        }
        result.sort(Comparator.comparingLong(BindHistory::seqOf));
        return result;
    }
}
