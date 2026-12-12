package com.caihongcity.assets;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * {@code config/caihongcity-assets/config.json}
 *
 * <p>客户端配置：清单地址、落盘根目录、并发与超时、覆盖前是否备份。首次启动生成，
 * 改完重启客户端生效。任何一项非法只回落默认，不让配置错把客户端拖崩。</p>
 */
public final class AssetsConfig {

    public static final String RELATIVE = "config/caihongcity-assets/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static volatile AssetsConfig instance;

    private final String manifestUrl;
    private final String root;
    private final int timeoutSeconds;
    private final int threads;
    private final boolean backupBeforeOverwrite;
    private final boolean removeUnknown;

    private AssetsConfig(String manifestUrl, String root, int timeoutSeconds, int threads,
                         boolean backupBeforeOverwrite, boolean removeUnknown) {
        this.manifestUrl = manifestUrl;
        this.root = root;
        this.timeoutSeconds = timeoutSeconds;
        this.threads = threads;
        this.backupBeforeOverwrite = backupBeforeOverwrite;
        this.removeUnknown = removeUnknown;
    }

    public static AssetsConfig get() {
        AssetsConfig local = instance;
        if (local == null) {
            local = load();
        }
        return local;
    }

    public static synchronized AssetsConfig load() {
        final Path path = path();
        String manifestUrl = "";
        String root = ".";
        int timeoutSeconds = 20;
        int threads = 3;
        boolean backup = true;
        boolean removeUnknown = false;
        try {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) {
                final JsonObject o = new JsonObject();
                o.addProperty("manifest_url", "https://example.com/caihongcity/assets.json");
                o.addProperty("root", ".");
                o.addProperty("timeout_seconds", timeoutSeconds);
                o.addProperty("threads", threads);
                o.addProperty("backup_before_overwrite", backup);
                o.addProperty("remove_unknown", removeUnknown);
                Files.writeString(path, GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
            } else {
                final JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                manifestUrl = str(o, "manifest_url", manifestUrl);
                root = str(o, "root", root);
                timeoutSeconds = clamp(o, "timeout_seconds", timeoutSeconds, 5, 600);
                threads = clamp(o, "threads", threads, 1, 8);
                backup = bool(o, "backup_before_overwrite", backup);
                removeUnknown = bool(o, "remove_unknown", removeUnknown);
            }
        } catch (Exception e) {
            CaihongAssets.LOGGER.warn("读取 {} 失败，使用默认配置：{}", RELATIVE, e.toString());
        }
        instance = new AssetsConfig(manifestUrl, root, timeoutSeconds, threads, backup, removeUnknown);
        return instance;
    }

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE).toAbsolutePath().normalize();
    }

    /** 文件落盘的根目录；清单里的 {@code path} 相对于它。 */
    public Path rootDir() {
        final Path p = Path.of(root);
        return (p.isAbsolute() ? p : FabricLoader.getInstance().getGameDir().resolve(root)).normalize();
    }

    public String manifestUrl() { return manifestUrl; }
    public int timeoutSeconds() { return timeoutSeconds; }
    public int threads() { return threads; }
    public boolean backupBeforeOverwrite() { return backupBeforeOverwrite; }
    public boolean removeUnknown() { return removeUnknown; }

    private static int clamp(JsonObject o, String key, int def, int min, int max) {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return def;
        }
        try {
            return Math.max(min, Math.min(max, o.get(key).getAsInt()));
        } catch (Exception e) {
            return def;
        }
    }

    private static boolean bool(JsonObject o, String key, boolean def) {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return def;
        }
        try {
            return o.get(key).getAsBoolean();
        } catch (Exception e) {
            return def;
        }
    }

    private static String str(JsonObject o, String key, String def) {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return def;
        }
        try {
            final String v = o.get(key).getAsString().trim();
            return v.isEmpty() ? def : v;
        } catch (Exception e) {
            return def;
        }
    }
}