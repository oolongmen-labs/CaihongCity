package com.caihongcity.transit.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 把 jar 里打包的独立工具释放到 {@code config/caihongcity-transit/tools/}。
 *
 * <p>工具本身是一个可以直接 {@code java -jar} 的程序（不依赖 Minecraft），
 * 但它同时也编译进了模组，服务器控制台的 {@code /caihongtransit} 调的是同一份代码。
 * 释放出来的 jar 给「离线准备 / 别的机器上用」。</p>
 */
public final class ToolBundle {

    public static final String RESOURCE_DIR = "/caihongcity_transit/tools";
    /** 固定名，不带版本号，避免升级后堆积多个 jar。 */
    public static final String TOOL_JAR = "caihongcity-transit-tool.jar";
    private static final String[] FILES = {TOOL_JAR, "caihong-transit.sh", "caihong-transit.bat"};

    private static final Logger LOGGER = LoggerFactory.getLogger("CaihongTransit");

    private ToolBundle() {
    }

    public static Path directory() {
        return ThemeFiles.directory().getParent().resolve("tools").toAbsolutePath().normalize();
    }

    public static Path toolJar() {
        return directory().resolve(TOOL_JAR);
    }

    /**
     * 释放缺失或大小不一致的文件（大小一致也覆盖，因为构建产物可能同名不同内容 —— 只在版本变化时写一次）。
     *
     * @return 本次写出/更新的文件
     */
    public static List<Path> ensureExtracted() {
        final List<Path> written = new ArrayList<>();
        try {
            final Path dir = directory();
            Files.createDirectories(dir);
            for (String name : FILES) {
                try (InputStream in = ToolBundle.class.getResourceAsStream(RESOURCE_DIR + "/" + name)) {
                    if (in == null) {
                        LOGGER.warn("jar 内缺少工具资源 {}（构建时 toolJar 可能没跑）", name);
                        continue;
                    }
                    final byte[] bytes = in.readAllBytes();
                    final Path target = dir.resolve(name);
                    if (Files.isRegularFile(target) && Files.size(target) == bytes.length) {
                        continue;
                    }
                    Files.write(target, bytes);
                    written.add(target);
                }
            }
            makeExecutable(dir.resolve("caihong-transit.sh"));
        } catch (Exception e) {
            LOGGER.error("释放工具到 {} 失败", directory(), e);
        }
        return written;
    }

    private static void makeExecutable(Path path) {
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            final Set<PosixFilePermission> permissions = EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
                    PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE);
            Files.setPosixFilePermissions(path, permissions);
        } catch (Exception ignored) {
            // Windows 上没有 POSIX 权限，忽略
        }
    }

}
