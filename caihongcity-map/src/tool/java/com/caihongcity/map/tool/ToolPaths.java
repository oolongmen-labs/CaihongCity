package com.caihongcity.map.tool;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/** 工具用到的全部路径，统一从游戏目录推导。 */
public final class ToolPaths {

    public static final String CONFIG_DIR = "config/caihongcity-map";

    /** 旧「彩虹市：交通」时期的配置目录；首启时整体迁到 {@link #CONFIG_DIR}。 */
    public static final String LEGACY_CONFIG_DIR = "config/caihongcity-transit";

    private final Path gameDir;

    private ToolPaths(Path gameDir) {
        this.gameDir = gameDir;
    }

    /**
     * @param explicitGameDir {@code --game-dir}，为空时依次看环境变量 {@code CAIHONG_GAME_DIR}、当前目录
     */
    public static ToolPaths resolve(String explicitGameDir) {
        String raw = explicitGameDir;
        if (raw == null || raw.isBlank()) {
            raw = System.getenv("CAIHONG_GAME_DIR");
        }
        if (raw == null || raw.isBlank()) {
            raw = ".";
        }
        final ToolPaths paths = new ToolPaths(Paths.get(raw).toAbsolutePath().normalize());
        migrateLegacy(paths.gameDir);
        return paths;
    }

    /**
     * 把旧配置目录迁到新名字，只在「新目录不存在、旧目录里确实有 map/」时动手。
     *
     * <p>带 {@code map/} 才认，是为了避免把以后「彩虹市：交通」自己建的
     * {@code config/caihongcity-transit} 误当成旧地图配置搬走。先尝试原子重命名，
     * 跨盘等情况退化为递归复制（旧目录保留不删，宁可多占一份也不丢绑定）。</p>
     *
     * @return 是否发生了迁移（重命名或复制）
     */
    public static boolean migrateLegacy(Path gameDir) {
        final Path legacy = gameDir.resolve(LEGACY_CONFIG_DIR);
        final Path target = gameDir.resolve(CONFIG_DIR);
        if (Files.exists(target) || !Files.isDirectory(legacy.resolve("map"))) {
            return false;
        }
        try {
            Files.createDirectories(target.getParent());
            Files.move(legacy, target, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (Exception moveFailed) {
            try {
                copyTree(legacy, target);
                return true;
            } catch (Exception copyFailed) {
                return false;
            }
        }
    }

    private static void copyTree(Path from, Path to) throws java.io.IOException {
        try (Stream<Path> walk = Files.walk(from)) {
            for (Path src : (Iterable<Path>) walk::iterator) {
                final Path dst = to.resolve(from.relativize(src).toString());
                if (Files.isDirectory(src)) {
                    Files.createDirectories(dst);
                } else {
                    Files.createDirectories(dst.getParent());
                    Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
    }

    public Path gameDir() {
        return gameDir;
    }

    public Path configDir() {
        return gameDir.resolve(CONFIG_DIR);
    }

    public Path configFile() {
        return configDir().resolve("config.json");
    }

    public Path mapDir() {
        return configDir().resolve("map");
    }

    public Path pageFile() {
        return mapDir().resolve("index.html");
    }

    public Path assetsDir() {
        return mapDir().resolve("assets");
    }

    public Path themeDir() {
        return mapDir().resolve("theme");
    }

    public Path rmpDir() {
        return mapDir().resolve("rmp");
    }

    public Path networkFile() {
        return rmpDir().resolve("network.json");
    }

    public Path networkIndex() {
        return rmpDir().resolve("index.json");
    }

    public Path legendFile() {
        return rmpDir().resolve("legend.json");
    }

    public Path bindingsFile() {
        return rmpDir().resolve("bindings.json");
    }

    public Path stylesDir() {
        return rmpDir().resolve("styles");
    }

    public Path stylesIndex() {
        return stylesDir().resolve("index.json");
    }

    public Path glyphsDir() {
        return stylesDir().resolve("glyphs");
    }

    /** 建好所有目录（幂等）。 */
    public void ensureDirectories() {
        for (Path dir : new Path[]{configDir(), mapDir(), assetsDir(), themeDir(), rmpDir(), stylesDir(), glyphsDir()}) {
            try {
                Files.createDirectories(dir);
            } catch (Exception e) {
                throw new IllegalStateException("无法创建目录：" + dir + "（" + e.getMessage() + "）", e);
            }
        }
    }
}
