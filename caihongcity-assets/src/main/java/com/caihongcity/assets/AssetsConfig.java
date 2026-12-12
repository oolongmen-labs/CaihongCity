package com.caihongcity.assets;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * {@code config/caihongcity-assets/config.json}
 *
 * <p>客户端配置：清单地址、落盘根目录、允许写入的目录白名单、并发与超时、覆盖前是否备份。
 * 首次启动生成；装《模组菜单》时可以在游戏里改，改完立即保存并生效。任何一项非法只回落默认，
 * 不让配置错把客户端拖崩。</p>
 */
public final class AssetsConfig {

    public static final String RELATIVE = "config/caihongcity-assets/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** 默认白名单：只准往这些目录写。{@code mods/} 允许（清单不自动下载，且要重启才生效），但只认 jar。 */
    public static final List<String> DEFAULT_ALLOWED = List.of(
            "resourcepacks/", "shaderpacks/", "config/", "defaultconfigs/", "mods/");

    private static volatile AssetsConfig instance;

    private String manifestUrl;
    private String publicKey;
    private String root;
    private int timeoutSeconds;
    private int threads;
    private boolean backupBeforeOverwrite;
    private boolean removeUnknown;
    private boolean autoCheckOnStart;
    private List<String> allowedDirs;

    private AssetsConfig() {
    }

    public static AssetsConfig get() {
        AssetsConfig local = instance;
        if (local == null) {
            local = load();
        }
        return local;
    }

    public static synchronized AssetsConfig load() {
        final AssetsConfig c = new AssetsConfig();
        c.manifestUrl = "";
        c.publicKey = "";
        c.root = ".";
        c.timeoutSeconds = 20;
        c.threads = 3;
        c.backupBeforeOverwrite = true;
        c.removeUnknown = false;
        c.autoCheckOnStart = true;
        c.allowedDirs = new ArrayList<>(DEFAULT_ALLOWED);
        final Path path = path();
        try {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) {
                c.applyDefaultsToUrl();
                c.save();
            } else {
                final JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                c.manifestUrl = str(o, "manifest_url", c.manifestUrl);
                c.publicKey = str(o, "public_key", c.publicKey);
                c.root = str(o, "root", c.root);
                c.timeoutSeconds = clamp(o, "timeout_seconds", c.timeoutSeconds, 5, 600);
                c.threads = clamp(o, "threads", c.threads, 1, 8);
                c.backupBeforeOverwrite = bool(o, "backup_before_overwrite", c.backupBeforeOverwrite);
                c.removeUnknown = bool(o, "remove_unknown", c.removeUnknown);
                c.autoCheckOnStart = bool(o, "auto_check_on_start", c.autoCheckOnStart);
                c.allowedDirs = dirs(o);
            }
        } catch (Exception e) {
            CaihongAssets.LOGGER.warn("读取 {} 失败，使用默认配置：{}", RELATIVE, e.toString());
        }
        instance = c;
        return c;
    }

    private void applyDefaultsToUrl() {
        manifestUrl = "";
    }

    /** 存回磁盘，供《模组菜单》配置页调用。 */
    public synchronized void save() {
        final JsonObject o = new JsonObject();
        o.addProperty("manifest_url", manifestUrl);
        o.addProperty("public_key", publicKey);
        o.addProperty("root", root);
        o.addProperty("timeout_seconds", timeoutSeconds);
        o.addProperty("threads", threads);
        o.addProperty("backup_before_overwrite", backupBeforeOverwrite);
        o.addProperty("remove_unknown", removeUnknown);
        o.addProperty("auto_check_on_start", autoCheckOnStart);
        final JsonArray arr = new JsonArray();
        for (String d : allowedDirs) {
            arr.add(d);
        }
        o.add("allowed_dirs", arr);
        try {
            Files.createDirectories(path().getParent());
            Files.writeString(path(), GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            CaihongAssets.LOGGER.warn("写入 {} 失败：{}", RELATIVE, e.toString());
        }
    }

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE).toAbsolutePath().normalize();
    }

    /**
     * 落盘根目录：默认就是「当前游戏目录」，版本隔离开启时它本身已经是 {@code versions/<版本>/}，
     * 所以清单里的 {@code path} 直接相对它就行。
     */
    public Path rootDir() {
        final Path p = Path.of(root);
        return (p.isAbsolute() ? p : FabricLoader.getInstance().getGameDir().resolve(root)).normalize();
    }

    /** 目标路径是否落在白名单目录内。 */
    public boolean isAllowedTarget(String target) {
        for (String d : allowedDirs) {
            if (target.startsWith(d)) {
                return true;
            }
        }
        return false;
    }

    public String manifestUrl() { return manifestUrl; }
    public String rootRaw() { return root; }
    /** 清单签名公钥（X.509 base64）；留空表示不验签。 */
    public String publicKey() { return publicKey; }
    public int timeoutSeconds() { return timeoutSeconds; }
    public int threads() { return threads; }
    public boolean backupBeforeOverwrite() { return backupBeforeOverwrite; }
    public boolean removeUnknown() { return removeUnknown; }
    public boolean autoCheckOnStart() { return autoCheckOnStart; }
    public List<String> allowedDirs() { return Collections.unmodifiableList(allowedDirs); }

    public void setManifestUrl(String v) { this.manifestUrl = v == null ? "" : v.trim(); }
    public void setPublicKey(String v) { this.publicKey = v == null ? "" : v.trim(); }
    public void setRoot(String v) { this.root = v == null || v.isBlank() ? "." : v.trim(); }
    public void setThreads(int v) { this.threads = Math.max(1, Math.min(8, v)); }
    public void setTimeoutSeconds(int v) { this.timeoutSeconds = Math.max(5, Math.min(600, v)); }
    public void setBackupBeforeOverwrite(boolean v) { this.backupBeforeOverwrite = v; }
    public void setAutoCheckOnStart(boolean v) { this.autoCheckOnStart = v; }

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

    private static List<String> dirs(JsonObject o) {
        final List<String> out = new ArrayList<>();
        if (o.has("allowed_dirs") && o.get("allowed_dirs").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("allowed_dirs")) {
                String d = el.getAsString().replace('\\', '/').trim();
                while (d.startsWith("./")) {
                    d = d.substring(2);
                }
                while (d.startsWith("/")) {
                    d = d.substring(1);
                }
                if (!d.isEmpty() && !d.contains("..")) {
                    out.add(d.endsWith("/") ? d : d + "/");
                }
            }
        }
        return out.isEmpty() ? new ArrayList<>(DEFAULT_ALLOWED) : out;
    }
}