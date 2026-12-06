package com.caihongcity.map.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.caihongcity.map.tool.ToolPaths;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * {@code config/caihongcity-map/config.json}
 *
 * <p>只在启动时读一次；改了要重启服务器。解析失败或取值非法时一律回落到默认值，
 * 不让一个坏配置把网页打死。</p>
 */
public final class MapConfig {

    /** 首页在“没有自定义 index.html”时用哪一份文档。 */
    public enum DefaultPage {
        /** 彩虹市交通内置页面（默认）。 */
        BUILTIN,
        /** MTR 原版页面，并按需注入 theme.css / theme.js。 */
        OFFICIAL
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("CaihongMap");
    private static final String RELATIVE = "config/caihongcity-map/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static final int DEFAULT_TOOL_PORT = 8899;
    public static final Set<String> FALLBACKS = Set.of("generic-dot", "generic-capsule", "generic-ring");

    private static volatile MapConfig instance;

    private final DefaultPage defaultPage;
    private final boolean generateFiles;
    private final boolean printStartupInfo;
    private final int toolPort;
    private final boolean toolAllowLan;
    private final String rmpDefaultStyle;
    private final String rmpDefaultFallback;
    private final boolean rmpSilentDowngrade;

    private MapConfig(DefaultPage defaultPage, boolean generateFiles, boolean printStartupInfo,
                          int toolPort, boolean toolAllowLan, String rmpDefaultStyle,
                          String rmpDefaultFallback, boolean rmpSilentDowngrade) {
        this.defaultPage = defaultPage;
        this.generateFiles = generateFiles;
        this.printStartupInfo = printStartupInfo;
        this.toolPort = toolPort;
        this.toolAllowLan = toolAllowLan;
        this.rmpDefaultStyle = rmpDefaultStyle;
        this.rmpDefaultFallback = rmpDefaultFallback;
        this.rmpSilentDowngrade = rmpSilentDowngrade;
    }

    private static MapConfig defaults() {
        return new MapConfig(DefaultPage.BUILTIN, true, true,
                DEFAULT_TOOL_PORT, false, "auto", "generic-capsule", true);
    }

    public static MapConfig get() {
        final MapConfig current = instance;
        return current != null ? current : load();
    }

    public static synchronized MapConfig load() {
        final Path path = path();
        final MapConfig fallback = defaults();
        try {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) {
                Files.writeString(path, defaultJson(), StandardCharsets.UTF_8);
                LOGGER.info("已生成配置文件：{}", path);
                instance = fallback;
                return fallback;
            }
            final JsonObject json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            migrate(path, json);
            final DefaultPage page = parsePage(json);
            final boolean generate = getBoolean(json, "generate_files", true);
            final boolean print = getBoolean(json, "print_startup_info", true);

            final JsonObject tool = getObject(json, "tool");
            final int port = getInt(tool, "port", DEFAULT_TOOL_PORT, 1024, 65535);
            final boolean lan = getBoolean(tool, "allow_lan", false);

            final JsonObject rmp = getObject(json, "rmp");
            final String style = getString(rmp, "default_style", "auto");
            String fallbackStyle = getString(rmp, "default_fallback", "generic-capsule");
            if (!FALLBACKS.contains(fallbackStyle)) {
                LOGGER.warn("rmp.default_fallback 取值非法：{}（只接受 {}），已按 generic-capsule 处理",
                        fallbackStyle, FALLBACKS);
                fallbackStyle = "generic-capsule";
            }
            final boolean silent = getBoolean(rmp, "silent_downgrade", true);

            instance = new MapConfig(page, generate, print, port, lan, style, fallbackStyle, silent);
            return instance;
        } catch (Exception e) {
            LOGGER.warn("读取配置失败，使用默认值（内置页面）：{}", path, e);
            instance = fallback;
            return fallback;
        }
    }

    /**
     * 老版本配置文件没有 {@code tool} / {@code rmp} 段落：把新增项补进去并写回，
     * 让服主能在文件里直接看到可用开关，而不是去猜。
     */
    private static void migrate(Path path, JsonObject json) {
        boolean changed = false;
        if (!json.has("tool") || !json.get("tool").isJsonObject()) {
            json.add("tool", defaultToolSection());
            changed = true;
        }
        if (!json.has("rmp") || !json.get("rmp").isJsonObject()) {
            json.add("rmp", defaultRmpSection());
            changed = true;
        }
        if (!changed) {
            return;
        }
        try {
            Files.writeString(path, GSON.toJson(json) + System.lineSeparator(), StandardCharsets.UTF_8);
            LOGGER.info("配置文件已补齐新增项（tool / rmp）：{}", path);
        } catch (Exception e) {
            LOGGER.warn("补齐配置新增项失败（不影响运行，用默认值）：{}", path, e);
        }
    }

    public static Path path() {
        final Path gameDir = FabricLoader.getInstance().getGameDir();
        // 旧版 config/caihongcity-transit → config/caihongcity-map（只在首次、旧目录含 map/ 时）
        ToolPaths.migrateLegacy(gameDir);
        return gameDir.resolve(RELATIVE).toAbsolutePath().normalize();
    }

    private static DefaultPage parsePage(JsonObject json) {
        if (!json.has("default_page")) {
            return DefaultPage.BUILTIN;
        }
        final String raw = json.get("default_page").getAsString();
        if ("builtin".equalsIgnoreCase(raw)) {
            return DefaultPage.BUILTIN;
        }
        if ("official".equalsIgnoreCase(raw)) {
            return DefaultPage.OFFICIAL;
        }
        LOGGER.warn("default_page 取值非法：{}（只接受 builtin / official），已按 builtin 处理", raw);
        return DefaultPage.BUILTIN;
    }

    private static JsonObject getObject(JsonObject json, String key) {
        try {
            return json.has(key) && json.get(key).isJsonObject() ? json.getAsJsonObject(key) : new JsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static boolean getBoolean(JsonObject json, String key, boolean defaultValue) {
        try {
            return json.has(key) ? json.get(key).getAsBoolean() : defaultValue;
        } catch (Exception e) {
            LOGGER.warn("配置项 {} 不是布尔值，已按 {} 处理", key, defaultValue);
            return defaultValue;
        }
    }

    private static int getInt(JsonObject json, String key, int defaultValue, int min, int max) {
        try {
            if (!json.has(key)) {
                return defaultValue;
            }
            final int value = json.get(key).getAsInt();
            if (value < min || value > max) {
                LOGGER.warn("配置项 {} = {} 超出范围 {}-{}，已按 {} 处理", key, value, min, max, defaultValue);
                return defaultValue;
            }
            return value;
        } catch (Exception e) {
            LOGGER.warn("配置项 {} 不是整数，已按 {} 处理", key, defaultValue);
            return defaultValue;
        }
    }

    private static String getString(JsonObject json, String key, String defaultValue) {
        try {
            return json.has(key) ? json.get(key).getAsString() : defaultValue;
        } catch (Exception e) {
            LOGGER.warn("配置项 {} 不是字符串，已按 {} 处理", key, defaultValue);
            return defaultValue;
        }
    }

    private static JsonObject defaultToolSection() {
        final JsonObject tool = new JsonObject();
        tool.addProperty("_readme", "工具工作台：只监听本机，一次性 token 打印在控制台。allow_lan 为 true 时才绑 0.0.0.0。");
        tool.addProperty("port", DEFAULT_TOOL_PORT);
        tool.addProperty("allow_lan", false);
        return tool;
    }

    private static JsonObject defaultRmpSection() {
        final JsonObject rmp = new JsonObject();
        rmp.addProperty("_readme", "default_style: auto = 按 RMP 里的样式 id 原样渲染；也可写 shanghai / beijing / guangzhou / hongkong / chongqing / jr / shenzhen。default_fallback 只能取 generic-dot / generic-capsule / generic-ring。");
        rmp.addProperty("default_style", "auto");
        rmp.addProperty("default_fallback", "generic-capsule");
        rmp.addProperty("silent_downgrade", true);
        return rmp;
    }

    private static String defaultJson() {
        final JsonObject json = new JsonObject();
        json.addProperty("_readme", "default_page: builtin = 使用彩虹市交通内置页面（默认）；official = 使用 MTR 原版页面并注入 theme.css / theme.js。改完需重启服务器。");
        json.addProperty("default_page", "builtin");
        json.addProperty("generate_files", true);
        json.addProperty("print_startup_info", true);

        json.add("tool", defaultToolSection());
        json.add("rmp", defaultRmpSection());

        return GSON.toJson(json) + System.lineSeparator();
    }

    public DefaultPage defaultPage() {
        return defaultPage;
    }

    public boolean generateFiles() {
        return generateFiles;
    }

    public boolean printStartupInfo() {
        return printStartupInfo;
    }

    public int toolPort() {
        return toolPort;
    }

    public boolean toolAllowLan() {
        return toolAllowLan;
    }

    public String rmpDefaultStyle() {
        return rmpDefaultStyle;
    }

    public String rmpDefaultFallback() {
        return rmpDefaultFallback;
    }

    public boolean rmpSilentDowngrade() {
        return rmpSilentDowngrade;
    }
}
