package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.ToolPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 网页端可写的文件白名单与读写。
 *
 * <p>只允许改「自定义线路图」真正会读的那几个文件；写入前备份、写入时原子替换，
 * 防止把服务器首页写坏之后无法回退。</p>
 */
public final class PageStore {

    /** 逻辑名 → 相对 map/ 的路径。逻辑名用查询参数传，避免路径里带 "/" 造成路由歧义。 */
    public static final List<String> ALLOWED = List.of(
            "index.html", "theme.css", "theme.js", "rmp/render.js", "priority.json");

    private static final Set<String> ALLOWED_SET = Set.copyOf(ALLOWED);
    private static final long MAX_BYTES = 2L * 1024L * 1024L;

    private final ToolPaths paths;
    private final Revision revision;

    public PageStore(ToolPaths paths, Revision revision) {
        this.paths = paths;
        this.revision = revision;
    }

    public static boolean isAllowed(String name) {
        return name != null && ALLOWED_SET.contains(name);
    }

    /** 供前端展示的文件状态；用 Map 而不是 record —— 自带的 Json 不认 record。 */
    public List<java.util.Map<String, Object>> list() {
        final List<java.util.Map<String, Object>> result = new ArrayList<>();
        for (String name : ALLOWED) {
            final Path file = resolve(name);
            final java.util.Map<String, Object> item = new java.util.LinkedHashMap<>();
            item.put("name", name);
            item.put("label", describe(name));
            item.put("present", Io.exists(file));
            item.put("size", Io.exists(file) ? Io.size(file) : 0L);
            item.put("updatedAt", mtime(file));
            result.add(item);
        }
        return result;
    }

    public String read(String name) {
        requireAllowed(name);
        final Path file = resolve(name);
        return Io.exists(file) ? Io.read(file) : null;
    }

    /** 写一个白名单文件；返回备份路径（没有旧文件时为 null）。 */
    public Path write(String name, byte[] content) {
        requireAllowed(name);
        if (content.length > MAX_BYTES) {
            throw new IllegalArgumentException("文件超过 2 MB 上限");
        }
        for (byte b : content) {
            if (b == 0) {
                throw new IllegalArgumentException("不是文本文件（含 NUL 字节）");
            }
        }
        paths.ensureDirectories();
        final Path target = resolve(name);
        try {
            Files.createDirectories(target.getParent());
        } catch (IOException e) {
            throw new IllegalStateException("无法创建目录：" + target.getParent());
        }
        final Path backup = Io.backup(target);
        Io.write(target, new String(content, StandardCharsets.UTF_8));
        revision.bump();
        return backup;
    }

    /** 回滚到最近一次备份；没有备份时抛 {@link IllegalStateException}。 */
    public Path restore(String name) {
        requireAllowed(name);
        final Path target = resolve(name);
        final Path newest = newestBackup(target);
        if (newest == null) {
            throw new IllegalStateException("没有可用的备份");
        }
        try {
            Io.backup(target);
            Files.copy(newest, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("恢复失败：" + e.getMessage());
        }
        revision.bump();
        return newest;
    }

    private Path newestBackup(Path target) {
        final Path dir = target.getParent();
        final String prefix = target.getFileName().toString() + ".bak.";
        if (dir == null || !Files.isDirectory(dir)) {
            return null;
        }
        try (Stream<Path> stream = Files.list(dir)) {
            return stream
                    .filter(path -> path.getFileName().toString().startsWith(prefix))
                    .max(Comparator.comparing(path -> path.getFileName().toString()))
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private Path resolve(String name) {
        final Path base = paths.mapDir().toAbsolutePath().normalize();
        final Path target = base.resolve(name).normalize();
        if (!target.startsWith(base)) {
            throw new IllegalArgumentException("非法路径");
        }
        return target;
    }

    private static void requireAllowed(String name) {
        if (!isAllowed(name)) {
            throw new IllegalArgumentException("不支持的文件：" + name);
        }
    }

    private static String mtime(Path file) {
        if (!Io.exists(file)) {
            return "";
        }
        try {
            return Instant.ofEpochMilli(Files.getLastModifiedTime(file).toMillis()).toString();
        } catch (IOException e) {
            return "";
        }
    }

    public static String describe(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "index.html" -> "整页替换";
            case "theme.css" -> "外观令牌";
            case "theme.js" -> "运行时脚本";
            case "rmp/render.js" -> "标准线路图渲染器";
            case "priority.json" -> "车站优先级";
            default -> name;
        };
    }
}
