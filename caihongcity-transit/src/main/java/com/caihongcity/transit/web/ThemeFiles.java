package com.caihongcity.transit.web;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 主题目录：{@code <游戏目录>/config/caihongcity-transit/map/}
 *
 * <p>所有对外暴露的文件都必须落在该目录内，读取前做规范化 + 真实路径校验，
 * 防止 {@code ..} 与符号链接逃逸。</p>
 */
public final class ThemeFiles {

    public static final String RELATIVE_DIR = "config/caihongcity-transit/map";
    private static final Logger LOGGER = LoggerFactory.getLogger("CaihongTransit");
    private static final long MAX_BYTES = 8L * 1024 * 1024;

    private ThemeFiles() {
    }

    public static Path directory() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE_DIR).toAbsolutePath().normalize();
    }

    /** 首次启动时建目录，并在空目录里放一份说明书（不覆盖任何已有文件）。 */
    public static void ensureDirectory() {
        try {
            final Path dir = directory();
            Files.createDirectories(dir.resolve("assets"));
            final Path readme = dir.resolve("README.md");
            if (Files.notExists(readme)) {
                Files.writeString(readme, README, StandardCharsets.UTF_8);
            }
            // 示例页面放在 examples/ 下，不会自动接管首页；想用就复制到上一级并改名为 index.html
            final Path example = dir.resolve("examples").resolve("index.html");
            if (Files.notExists(example)) {
                Files.createDirectories(example.getParent());
                try (InputStream in = bundledExample()) {
                    if (in != null) {
                        Files.write(example, in.readAllBytes());
                    }
                }
            }
            LOGGER.info("线路图主题目录：{}", dir);
        } catch (Exception e) {
            LOGGER.error("创建线路图主题目录失败", e);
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

    /** 打包在 jar 内的默认示例页面（主题目录为空时首次复制出去）。 */
    public static InputStream bundledExample() {
        return ThemeFiles.class.getResourceAsStream("/caihongcity_transit/examples/index.html");
    }

    private static final String README = """
            # 彩虹市：交通 · 线路图主题

            MTR 的线路图网页（默认 http://localhost:8888/）会读取这个目录。

            ## 两种用法

            1. **只换皮**：放 `theme.css`（可再放 `theme.js`），会自动追加到官方页面末尾。
               注意官方地图是 WebGL 画布，CSS 改不到线路本身，能改的是面板、字体、背景、图例。
            2. **整页替换**：放 `index.html`，首页直接换成你的页面。数据仍可调用同源的
               `/mtr/api/map/stations-and-routes`、`/departures`、`/arrivals`、`/directions`、`/clients`。

            ## 目录

            ```
            config/caihongcity-transit/map/
            ├── index.html      # 可选，整页接管
            ├── theme.css       # 可选，注入到官方页面
            ├── theme.js        # 可选，注入到官方页面（defer）
            └── assets/         # 任意静态资源，通过 /caihong/assets/<文件名> 访问
            ```

            ## 限制

            - 只读，只允许放到本目录内（`..` 和符号链接会被拒）；
            - 单文件上限 8 MB；
            - 只支持静态文件，不执行任何服务端脚本；
            - 端口 8888 默认对所有网卡开放，公网服务器请务必在防火墙里限制来源。
            """;
}
