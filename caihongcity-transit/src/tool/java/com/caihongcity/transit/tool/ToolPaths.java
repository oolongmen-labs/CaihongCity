package com.caihongcity.transit.tool;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** 工具用到的全部路径，统一从游戏目录推导。 */
public final class ToolPaths {

    public static final String CONFIG_DIR = "config/caihongcity-transit";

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
        return new ToolPaths(Paths.get(raw).toAbsolutePath().normalize());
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

    public Path toolsDir() {
        return configDir().resolve("tools");
    }

    /** 建好所有目录（幂等）。 */
    public void ensureDirectories() {
        for (Path dir : new Path[]{configDir(), mapDir(), assetsDir(), themeDir(), rmpDir(), stylesDir(), glyphsDir(), toolsDir()}) {
            try {
                Files.createDirectories(dir);
            } catch (Exception e) {
                throw new IllegalStateException("无法创建目录：" + dir + "（" + e.getMessage() + "）", e);
            }
        }
    }
}
