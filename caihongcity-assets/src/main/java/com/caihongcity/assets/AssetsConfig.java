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
import java.util.Locale;

/**
 * {@code config/caihongcity-assets/config.json}
 *
 * <p>客户端全部可调项都在这儿：清单与公钥、落盘根、目录/后缀白名单、并发与重试、代理、备份与清理、
 * 启动时机、按键、列表显示、界面语言。首次启动生成；配置文件和《模组菜单》/界面设置页都能改，
 * 改完立即保存并生效。任何一项非法只回落默认，不让配置错把客户端拖崩。</p>
 */
public final class AssetsConfig {

    public static final String RELATIVE = "config/caihongcity-assets/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /**
     * 合规范围的默认值：**空列表＝不限制**，即「所有文件种类、所有文件目录」都算合规。
     * 合规与否只影响界面提示与默认勾选，不影响能不能下载——真正的硬边界是
     * 「必须落在当前版本文件夹内」，那条永远成立、不可配置。
     */
    public static final List<String> DEFAULT_ALLOWED = List.of();

    /** 同上：空列表＝所有后缀都合规。 */
    public static final List<String> DEFAULT_EXTENSIONS = List.of();

    /** 启动时机。 */
    public enum Startup {
        /** 只拉清单，什么都不比。 */
        MANIFEST_ONLY,
        /** 拉清单 + 自动比对（只算哈希，不下载）。 */
        CHECK_ONLY,
        /** 什么都不自动做。 */
        MANUAL
    }

    /**
     * 内置示例清单：仓库里的 {@code caihongcity-assets/examples/manifest.json}（直接读 main 分支）。
     *
     * <p>玩家没填 {@code manifest_url} 时就用它——开箱即可看到一份真实可下的示例目录，
     * 想接自己的服务器时把地址填进配置或设置页，这里就完全不再参与。</p>
     */
    public static final String DEFAULT_MANIFEST_URL =
            "https://raw.githubusercontent.com/oolongmen-labs/CaihongCity/main/"
                    + "caihongcity-assets/examples/manifest.json";

    private static volatile AssetsConfig instance;

    /** 玩家显式填的清单地址；空＝用 {@link #DEFAULT_MANIFEST_URL}。 */
    private String manifestUrl = "";
    private String publicKey = "";

    private int timeoutSeconds = 20;
    private int threads = 3;
    private int maxRetries = 3;
    private int retryBackoffMs = 600;
    private String proxyUrl = "";

    private boolean backupBeforeOverwrite = true;
    private int backupKeep = 1;
    private boolean cleanupPart = true;
    private int partKeepDays = 7;

    private List<String> allowedDirs = new ArrayList<>(DEFAULT_ALLOWED);
    private List<String> allowedExtensions = new ArrayList<>(DEFAULT_EXTENSIONS);
    private boolean allowMods = true;

    private Startup startup = Startup.MANIFEST_ONLY;
    private String openKey = "";
    private boolean showSame = false;
    private boolean showSkipped = false;
    private int maxRows = 12;
    private String language = "zh_cn";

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
        final Path path = path();
        try {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) {
                c.save();
            } else {
                final JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                c.manifestUrl = str(o, "manifest_url", c.manifestUrl);
                c.publicKey = str(o, "public_key", c.publicKey);
                c.timeoutSeconds = clamp(o, "timeout_seconds", c.timeoutSeconds, 5, 600);
                c.threads = clamp(o, "threads", c.threads, 1, 8);
                c.maxRetries = clamp(o, "max_retries", c.maxRetries, 1, 10);
                c.retryBackoffMs = clamp(o, "retry_backoff_ms", c.retryBackoffMs, 0, 30000);
                c.proxyUrl = str(o, "proxy_url", c.proxyUrl);
                c.backupBeforeOverwrite = bool(o, "backup_before_overwrite", c.backupBeforeOverwrite);
                c.backupKeep = clamp(o, "backup_keep", c.backupKeep, 0, 10);
                c.cleanupPart = bool(o, "cleanup_part", c.cleanupPart);
                c.partKeepDays = clamp(o, "part_keep_days", c.partKeepDays, 0, 365);
                c.allowedDirs = dirs(o, "allowed_dirs", DEFAULT_ALLOWED);
                c.allowedExtensions = extensions(o);
                c.allowMods = bool(o, "allow_mods", c.allowMods);
                c.startup = startup(o, bool(o, "auto_check_on_start", true));
                c.openKey = str(o, "open_key", c.openKey);
                c.showSame = bool(o, "show_same", c.showSame);
                c.showSkipped = bool(o, "show_skipped", c.showSkipped);
                c.maxRows = clamp(o, "max_rows", c.maxRows, 4, 30);
                c.language = "en_us".equalsIgnoreCase(str(o, "language", c.language)) ? "en_us" : "zh_cn";
            }
        } catch (Exception e) {
            CaihongAssets.LOGGER.warn("读取 {} 失败，使用默认配置：{}", RELATIVE, e.toString());
        }
        instance = c;
        return c;
    }

    /** 存回磁盘，供《模组菜单》/设置页调用。 */
    public synchronized void save() {
        final JsonObject o = new JsonObject();
        o.addProperty("manifest_url", manifestUrl);
        o.addProperty("public_key", publicKey);
        o.addProperty("timeout_seconds", timeoutSeconds);
        o.addProperty("threads", threads);
        o.addProperty("max_retries", maxRetries);
        o.addProperty("retry_backoff_ms", retryBackoffMs);
        o.addProperty("proxy_url", proxyUrl);
        o.addProperty("backup_before_overwrite", backupBeforeOverwrite);
        o.addProperty("backup_keep", backupKeep);
        o.addProperty("cleanup_part", cleanupPart);
        o.addProperty("part_keep_days", partKeepDays);
        o.add("allowed_dirs", array(allowedDirs));
        o.add("allowed_extensions", array(allowedExtensions));
        o.addProperty("allow_mods", allowMods);
        o.addProperty("startup_mode", startup.name().toLowerCase(Locale.ROOT));
        o.addProperty("auto_check_on_start", startup != Startup.MANUAL);
        o.addProperty("open_key", openKey);
        o.addProperty("show_same", showSame);
        o.addProperty("show_skipped", showSkipped);
        o.addProperty("max_rows", maxRows);
        o.addProperty("language", language);
        try {
            Files.createDirectories(path().getParent());
            Files.writeString(path(), GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            CaihongAssets.LOGGER.warn("写入 {} 失败：{}", RELATIVE, e.toString());
        }
    }

    private static JsonArray array(List<String> values) {
        final JsonArray arr = new JsonArray();
        for (String v : values) {
            arr.add(v);
        }
        return arr;
    }

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE).toAbsolutePath().normalize();
    }

    /**
     * 落盘根目录：**永远是当前游戏目录**，版本隔离开启时它本身已经是 {@code versions/<版本>/}。
     *
     * <p>这一条不可配置：写不到版本文件夹外面，任何清单都改不了这个事实。</p>
     */
    public Path rootDir() {
        return FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
    }

    /**
     * 是否合规：只用于提示和默认勾选，不用于拦截下载。
     *
     * <p>{@code allowed_dirs} 为空＝所有目录都合规；{@code allowed_extensions} 为空＝所有后缀都合规；
     * {@code allow_mods=false} 时 {@code mods/} 一律标为不合规。</p>
     */
    public boolean isCompliant(String target) {
        if (!allowMods && target.startsWith("mods/")) {
            return false;
        }
        if (!allowedDirs.isEmpty()) {
            boolean hit = false;
            for (String d : allowedDirs) {
                if (target.startsWith(d)) {
                    hit = true;
                    break;
                }
            }
            if (!hit) {
                return false;
            }
        }
        if (!allowedExtensions.isEmpty()) {
            final String lower = target.toLowerCase(Locale.ROOT);
            boolean hit = false;
            for (String ext : allowedExtensions) {
                if (lower.endsWith(ext)) {
                    hit = true;
                    break;
                }
            }
            return hit;
        }
        return true;
    }

    public String manifestUrl() { return manifestUrl.isBlank() ? DEFAULT_MANIFEST_URL : manifestUrl; }
    /** 玩家实际填进配置的地址（可能为空＝用示例清单）；设置页编辑框用它，避免把默认值写成用户输入。 */
    public String manifestUrlConfigured() { return manifestUrl; }
    /** 当前是否在用内置示例清单。 */
    public boolean usingExampleManifest() { return manifestUrl.isBlank(); }
    public String publicKey() { return publicKey; }
    public int timeoutSeconds() { return timeoutSeconds; }
    public int threads() { return threads; }
    public int maxRetries() { return maxRetries; }
    public int retryBackoffMs() { return retryBackoffMs; }
    public String proxyUrl() { return proxyUrl; }
    public boolean backupBeforeOverwrite() { return backupBeforeOverwrite; }
    public int backupKeep() { return backupKeep; }
    public boolean cleanupPart() { return cleanupPart; }
    public int partKeepDays() { return partKeepDays; }
    public List<String> allowedDirs() { return Collections.unmodifiableList(allowedDirs); }
    public List<String> allowedExtensions() { return Collections.unmodifiableList(allowedExtensions); }
    public boolean allowMods() { return allowMods; }
    public Startup startup() { return startup; }
    public String openKey() { return openKey; }
    public boolean showSame() { return showSame; }
    public boolean showSkipped() { return showSkipped; }
    public int maxRows() { return maxRows; }
    public String language() { return language; }

    public void setManifestUrl(String v) { this.manifestUrl = v == null ? "" : v.trim(); }
    public void setPublicKey(String v) { this.publicKey = v == null ? "" : v.trim(); }
    public void setThreads(int v) { this.threads = Math.max(1, Math.min(8, v)); }
    public void setTimeoutSeconds(int v) { this.timeoutSeconds = Math.max(5, Math.min(600, v)); }
    public void setMaxRetries(int v) { this.maxRetries = Math.max(1, Math.min(10, v)); }
    public void setRetryBackoffMs(int v) { this.retryBackoffMs = Math.max(0, Math.min(30000, v)); }
    public void setProxyUrl(String v) { this.proxyUrl = v == null ? "" : v.trim(); }
    public void setBackupBeforeOverwrite(boolean v) { this.backupBeforeOverwrite = v; }
    public void setBackupKeep(int v) { this.backupKeep = Math.max(0, Math.min(10, v)); }
    public void setCleanupPart(boolean v) { this.cleanupPart = v; }
    public void setPartKeepDays(int v) { this.partKeepDays = Math.max(0, Math.min(365, v)); }
    public void setAllowedDirs(List<String> v) { this.allowedDirs = new ArrayList<>(v); }
    public void setAllowedExtensions(List<String> v) { this.allowedExtensions = new ArrayList<>(v); }
    public void setAllowMods(boolean v) { this.allowMods = v; }
    public void setStartup(Startup v) { this.startup = v; }
    public void setOpenKey(String v) { this.openKey = v == null ? "" : v.trim(); }
    public void setShowSame(boolean v) { this.showSame = v; }
    public void setShowSkipped(boolean v) { this.showSkipped = v; }
    public void setMaxRows(int v) { this.maxRows = Math.max(4, Math.min(30, v)); }
    public void setLanguage(String v) { this.language = "en_us".equalsIgnoreCase(v) ? "en_us" : "zh_cn"; }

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

    private static Startup startup(JsonObject o, boolean legacyAutoCheck) {
        if (o.has("startup_mode") && !o.get("startup_mode").isJsonNull()) {
            try {
                return Startup.valueOf(o.get("startup_mode").getAsString().trim().toUpperCase(Locale.ROOT));
            } catch (Exception ignored) {
                // 落到旧键
            }
        }
        return legacyAutoCheck ? Startup.MANIFEST_ONLY : Startup.MANUAL;
    }

    private static List<String> dirs(JsonObject o, String key, List<String> def) {
        final List<String> out = new ArrayList<>();
        if (o.has(key) && o.getAsJsonArray(key) != null) {
            for (JsonElement el : o.getAsJsonArray(key)) {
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
        return out;
    }

    private static List<String> extensions(JsonObject o) {
        final List<String> out = new ArrayList<>();
        if (o.has("allowed_extensions") && o.get("allowed_extensions").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("allowed_extensions")) {
                String e = el.getAsString().trim().toLowerCase(Locale.ROOT);
                if (e.isEmpty()) {
                    continue;
                }
                out.add(e.startsWith(".") ? e : "." + e);
            }
        }
        return out;
    }
}