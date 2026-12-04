package com.caihongcity.transit.tool;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 文件读写、备份、路径解析。所有写操作都先落临时文件再原子替换，并且先备份旧文件。 */
public final class Io {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private Io() {
    }

    public static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("读取失败：" + path, e);
        }
    }

    public static boolean exists(Path path) {
        return path != null && Files.isRegularFile(path);
    }

    public static long size(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return -1L;
        }
    }

    /** 写到 {@code path.tmp} 再原子替换，避免写一半被打断留下坏文件。 */
    public static void write(Path path, String content) {
        try {
            Files.createDirectories(path.getParent());
            final Path temp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("写入失败：" + path, e);
        }
    }

    /** 备份成 {@code <名字>.bak.<UTC 时间戳>}；文件不存在时返回 {@code null}。 */
    public static Path backup(Path path) {
        if (!exists(path)) {
            return null;
        }
        Path target = path.resolveSibling(path.getFileName() + ".bak." + STAMP.format(Instant.now()));
        int suffix = 1;
        while (exists(target)) {
            target = path.resolveSibling(path.getFileName() + ".bak." + STAMP.format(Instant.now()) + "-" + suffix++);
        }
        try {
            Files.copy(path, target, StandardCopyOption.COPY_ATTRIBUTES);
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException("备份失败：" + path, e);
        }
    }

    public static String now() {
        return DateTimeFormatter.ISO_INSTANT.format(Instant.now());
    }

    public static String humanSize(long bytes) {
        if (bytes < 0) {
            return "?";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    public static List<Path> listFiles(Path dir, String suffix) {
        final List<Path> out = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir)) {
            return out;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix))
                    .sorted()
                    .forEach(out::add);
        } catch (IOException e) {
            throw new UncheckedIOException("列目录失败：" + dir, e);
        }
        return out;
    }

    public static PrintStream utf8(OutputStream out) {
        return new PrintStream(out, true, StandardCharsets.UTF_8);
    }
}
