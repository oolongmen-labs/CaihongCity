package com.caihongcity.transit.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * {@code config/caihongcity-transit/config.json}
 *
 * <p>只在启动时读一次；改了要重启服务器。解析失败或取值非法时一律回落到默认值，
 * 不让一个坏配置把网页打死。</p>
 */
public final class TransitConfig {

    /** 首页在“没有自定义 index.html”时用哪一份文档。 */
    public enum DefaultPage {
        /** 彩虹市交通内置页面（默认）。 */
        BUILTIN,
        /** MTR 原版页面，并按需注入 theme.css / theme.js。 */
        OFFICIAL
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("CaihongTransit");
    private static final String RELATIVE = "config/caihongcity-transit/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static volatile TransitConfig instance;

    private final DefaultPage defaultPage;
    private final boolean generateFiles;
    private final boolean printStartupInfo;

    private TransitConfig(DefaultPage defaultPage, boolean generateFiles, boolean printStartupInfo) {
        this.defaultPage = defaultPage;
        this.generateFiles = generateFiles;
        this.printStartupInfo = printStartupInfo;
    }

    public static TransitConfig get() {
        final TransitConfig current = instance;
        return current != null ? current : load();
    }

    public static synchronized TransitConfig load() {
        final Path path = path();
        final TransitConfig fallback = new TransitConfig(DefaultPage.BUILTIN, true, true);
        try {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) {
                Files.writeString(path, defaultJson(), StandardCharsets.UTF_8);
                LOGGER.info("已生成配置文件：{}", path);
                instance = fallback;
                return fallback;
            }
            final JsonObject json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            final DefaultPage page = parsePage(json);
            final boolean generate = getBoolean(json, "generate_files", true);
            final boolean print = getBoolean(json, "print_startup_info", true);
            instance = new TransitConfig(page, generate, print);
            return instance;
        } catch (Exception e) {
            LOGGER.warn("读取配置失败，使用默认值（内置页面）：{}", path, e);
            instance = fallback;
            return fallback;
        }
    }

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE).toAbsolutePath().normalize();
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

    private static boolean getBoolean(JsonObject json, String key, boolean defaultValue) {
        try {
            return json.has(key) ? json.get(key).getAsBoolean() : defaultValue;
        } catch (Exception e) {
            LOGGER.warn("配置项 {} 不是布尔值，已按 {} 处理", key, defaultValue);
            return defaultValue;
        }
    }

    private static String defaultJson() {
        final JsonObject json = new JsonObject();
        json.addProperty("_readme", "default_page: builtin = 使用彩虹市交通内置页面（默认）；official = 使用 MTR 原版页面并注入 theme.css / theme.js。改完需重启服务器。");
        json.addProperty("default_page", "builtin");
        json.addProperty("generate_files", true);
        json.addProperty("print_startup_info", true);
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
}
