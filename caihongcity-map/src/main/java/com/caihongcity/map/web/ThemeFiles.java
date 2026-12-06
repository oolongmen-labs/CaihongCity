package com.caihongcity.map.web;

import com.caihongcity.map.config.MapConfig;
import com.caihongcity.map.tool.ToolPaths;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 主题目录：{@code <游戏目录>/config/caihongcity-map/map/}
 *
 * <p>所有对外暴露的文件都必须落在该目录内，读取前做规范化 + 真实路径校验，
 * 防止 {@code ..} 与符号链接逃逸。</p>
 */
public final class ThemeFiles {

    public static final String RELATIVE_DIR = "config/caihongcity-map/map";
    private static final String BUNDLED_DIR = "/caihongcity_map/examples";
    private static final Logger LOGGER = LoggerFactory.getLogger("CaihongMap");
    private static final long MAX_BYTES = 8L * 1024 * 1024;
    private static final String COPY_NOTICE = """
            > 本文件由模组从 jar 复制而来，源文件在仓库 `caihongcity-map/CUSTOMIZE.md`。
            > 这里的相对链接可能失效；要改说明请改仓库里的那份。

            """;

    private static volatile byte[] bundledPageCache;

    private ThemeFiles() {
    }

    public static Path directory() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE_DIR).toAbsolutePath().normalize();
    }

    /**
     * 首次启动时建目录，并按配置放一份说明书 + 内置页面源文件（不覆盖任何已有文件）。
     *
     * @return 本次新建的文件列表，供控制台打印
     */
    public static java.util.List<Path> ensureDirectory() {
        final java.util.List<Path> created = new java.util.ArrayList<>();
        if (ToolPaths.migrateLegacy(FabricLoader.getInstance().getGameDir())) {
            LOGGER.info("已把旧配置目录 config/caihongcity-transit 迁移到 config/caihongcity-map");
        }
        try {
            final Path dir = directory();
            Files.createDirectories(dir.resolve("assets"));
            Files.createDirectories(dir.resolve("examples"));
            Files.createDirectories(dir.resolve("rmp"));
            if (!MapConfig.get().generateFiles()) {
                LOGGER.info("配置项 generate_files = false，跳过指引与内置页面源文件的生成");
                return created;
            }
            copyIfAbsent(dir.resolve("README.md"), "README.md", created, null);
            copyIfAbsent(dir.resolve("CUSTOMIZE.md"), "CUSTOMIZE.md", created, COPY_NOTICE);
            copyIfAbsent(dir.resolve("examples").resolve("index.html"), "index.html", created, null);
            // 优先级 / 版式参数：用户可改，删掉则页面用内置默认
            copyIfAbsent(dir.resolve("priority.json"), "priority.json", created, null);
            // 标准线路图渲染器：放在 map/rmp/ 下，用户改这一份就会覆盖内置实现。
            // 未改动过 → 随模组升级（旧版备份）；改动过 → 保留用户版本并提示。
            syncManaged(dir.resolve("rmp").resolve("render.js"), "rmp/render.js", created);
        } catch (Exception e) {
            LOGGER.error("创建线路图主题目录失败", e);
        }
        return created;
    }

    private static void copyIfAbsent(Path target, String bundledName, java.util.List<Path> created, String prefix) throws IOException {
        if (Files.exists(target)) {
            return;
        }
        Files.createDirectories(target.getParent());
        try (InputStream in = bundled(bundledName)) {
            if (in == null) {
                LOGGER.warn("jar 内缺少内置资源 {}，跳过生成 {}", bundledName, target);
                return;
            }
            final byte[] body = in.readAllBytes();
            if (prefix == null) {
                Files.write(target, body);
            } else {
                Files.writeString(target, prefix + new String(body, StandardCharsets.UTF_8), StandardCharsets.UTF_8);
            }
        }
        created.add(target);
    }

    /** 受模组托管、但允许用户替换的文件：哈希一致才认为是「原样」，否则保留用户版本。 */
    private static void syncManaged(Path target, String bundledName, java.util.List<Path> created) throws IOException {
        byte[] body;
        try (InputStream in = bundled(bundledName)) {
            if (in == null) {
                LOGGER.warn("jar 内缺少内置资源 {}，跳过同步 {}", bundledName, target);
                return;
            }
            body = in.readAllBytes();
        }
        final String bundledHash = sha256(body);
        final Path marker = target.resolveSibling(target.getFileName() + ".sha256");
        if (!Files.exists(target)) {
            Files.createDirectories(target.getParent());
            Files.write(target, body);
            Files.writeString(marker, bundledHash, StandardCharsets.UTF_8);
            created.add(target);
            return;
        }
        final String current = sha256(Files.readAllBytes(target));
        final String released = Files.exists(marker) ? Files.readString(marker, StandardCharsets.UTF_8).trim() : "";
        if (current.equals(bundledHash)) {
            Files.writeString(marker, bundledHash, StandardCharsets.UTF_8);
            return;
        }
        if (!released.isEmpty() && released.equals(current)) {
            final String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            final Path backup = target.resolveSibling(target.getFileName() + ".bak." + stamp);
            Files.move(target, backup, StandardCopyOption.REPLACE_EXISTING);
            Files.write(target, body);
            Files.writeString(marker, bundledHash, StandardCharsets.UTF_8);
            LOGGER.info("已更新内置 render.js（旧版备份为 {}）", backup.getFileName());
            return;
        }
        LOGGER.warn("map/rmp/render.js 被自定义过，保留你的版本；模组内置的新画法/图例支持可能缺失。"
                + "想用新版：删除该文件后重启（会重新释放并备份）。");
    }

    private static String sha256(byte[] bytes) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            final StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean exists(String relative) {
        try {
            return Files.isRegularFile(resolve(relative));
        } catch (Exception e) {
            return false;
        }
    }

    private static Path resolveOrNull(String relative) throws IOException {
        final Path base = directory();
        if (!Files.isDirectory(base)) {
            return null;
        }
        return resolve(relative);
    }

    /**
     * 读取主题目录内的文件；不存在、越界、过大都返回 {@code null}（调用方回 404）。
     */
    public static byte[] read(String relative) {
        try {
            final Path target = resolveOrNull(relative);
            if (target == null) {
                return null;
            }
            if (Files.size(target) > MAX_BYTES) {
                LOGGER.warn("主题文件过大，已拒绝：{}", relative);
                return null;
            }
            return Files.readAllBytes(target);
        } catch (SecurityException e) {
            LOGGER.warn("拒绝越界的主题文件请求：{}", relative);
            return null;
        } catch (Exception e) {
            LOGGER.warn("读取主题文件失败：{}", relative, e);
            return null;
        }
    }

    private static Path resolve(String relative) throws IOException {
        final Path base = directory().toRealPath();
        final Path target = base.resolve(relative).normalize();
        if (!target.startsWith(base)) {
            throw new SecurityException("path escapes theme directory: " + relative);
        }
        if (!Files.isRegularFile(target)) {
            return null;
        }
        final Path real = target.toRealPath();
        if (!real.startsWith(base)) {
            throw new SecurityException("symlink escapes theme directory: " + relative);
        }
        return real;
    }

    public static String contentType(String name) {
        final String lower = name.toLowerCase();
        if (lower.endsWith(".html")) return "text/html; charset=utf-8";
        if (lower.endsWith(".css")) return "text/css; charset=utf-8";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript; charset=utf-8";
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ttf")) return "font/ttf";
        return "application/octet-stream";
    }

    /** jar 内的资源流（默认页面 / 说明书）。 */
    public static InputStream bundled(String name) {
        return ThemeFiles.class.getResourceAsStream(BUNDLED_DIR + "/" + name);
    }

    /** 内置页面字节，缓存一份；缺失返回 {@code null}。 */
    public static byte[] bundledPage() {
        byte[] cache = bundledPageCache;
        if (cache != null) {
            return cache;
        }
        try (InputStream in = bundled("index.html")) {
            if (in == null) {
                return null;
            }
            cache = in.readAllBytes();
            bundledPageCache = cache;
            return cache;
        } catch (Exception e) {
            LOGGER.warn("读取内置线路图页面失败", e);
            return null;
        }
    }
}
