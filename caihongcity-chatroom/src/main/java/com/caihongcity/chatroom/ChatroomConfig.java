package com.caihongcity.chatroom;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * {@code config/caihongcity-chatroom/config.json}
 *
 * <p>启动时读一次，改完重启。取值非法一律回落默认，配置错不让服务器起不来。</p>
 */
public final class ChatroomConfig {

    public static final String RELATIVE = "config/caihongcity-chatroom/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static volatile ChatroomConfig instance;

    private final int port;
    private final String bind;
    private final int historySize;
    private final int linkCodeMinutes;
    private final int sessionDays;
    private final boolean requireOnline;
    private final int maxLength;
    private final int cooldownMs;
    private final boolean includeSystem;

    private ChatroomConfig(int port, String bind, int historySize, int linkCodeMinutes, int sessionDays,
                           boolean requireOnline, int maxLength, int cooldownMs, boolean includeSystem) {
        this.port = port;
        this.bind = bind;
        this.historySize = historySize;
        this.linkCodeMinutes = linkCodeMinutes;
        this.sessionDays = sessionDays;
        this.requireOnline = requireOnline;
        this.maxLength = maxLength;
        this.cooldownMs = cooldownMs;
        this.includeSystem = includeSystem;
    }

    public static ChatroomConfig get() {
        ChatroomConfig local = instance;
        if (local == null) {
            local = load();
        }
        return local;
    }

    public static synchronized ChatroomConfig load() {
        final Path path = path();
        int port = 8890;
        String bind = "0.0.0.0";
        int history = 200;
        int codeMinutes = 10;
        int days = 7;
        boolean requireOnline = false;
        int maxLength = 256;
        int cooldown = 1200;
        boolean includeSystem = false;

        try {
            if (!Files.isRegularFile(path)) {
                Files.createDirectories(path.getParent());
                final JsonObject def = new JsonObject();
                def.addProperty("port", port);
                def.addProperty("bind", bind);
                def.addProperty("history_size", history);
                def.addProperty("link_code_minutes", codeMinutes);
                def.addProperty("session_days", days);
                def.addProperty("require_online", requireOnline);
                def.addProperty("max_length", maxLength);
                def.addProperty("cooldown_ms", cooldown);
                def.addProperty("include_system", includeSystem);
                Files.writeString(path, GSON.toJson(def) + System.lineSeparator(), StandardCharsets.UTF_8);
            } else {
                final JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                port = clamp(o, "port", port, 1, 65535);
                if (o.has("bind")) {
                    final String b = o.get("bind").getAsString().trim();
                    if (!b.isEmpty()) {
                        bind = b;
                    }
                }
                history = clamp(o, "history_size", history, 20, 2000);
                codeMinutes = clamp(o, "link_code_minutes", codeMinutes, 1, 120);
                days = clamp(o, "session_days", days, 1, 365);
                requireOnline = bool(o, "require_online", requireOnline);
                maxLength = clamp(o, "max_length", maxLength, 16, 1000);
                cooldown = clamp(o, "cooldown_ms", cooldown, 0, 60000);
                includeSystem = bool(o, "include_system", includeSystem);
            }
        } catch (Exception e) {
            CaihongChatroom.LOGGER.warn("读取配置失败，使用默认值：{}", e.toString());
        }
        instance = new ChatroomConfig(port, bind, history, codeMinutes, days, requireOnline, maxLength, cooldown, includeSystem);
        return instance;
    }

    private static int clamp(JsonObject o, String key, int def, int min, int max) {
        if (!o.has(key)) {
            return def;
        }
        try {
            return Math.max(min, Math.min(max, o.get(key).getAsInt()));
        } catch (Exception e) {
            return def;
        }
    }

    private static boolean bool(JsonObject o, String key, boolean def) {
        if (!o.has(key)) {
            return def;
        }
        try {
            return o.get(key).getAsBoolean();
        } catch (Exception e) {
            return def;
        }
    }

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE).toAbsolutePath().normalize();
    }

    public int port() { return port; }
    public String bind() { return bind; }
    public int historySize() { return historySize; }
    public int linkCodeMinutes() { return linkCodeMinutes; }
    public int sessionDays() { return sessionDays; }
    public boolean requireOnline() { return requireOnline; }
    public int maxLength() { return maxLength; }
    public int cooldownMs() { return cooldownMs; }
    public boolean includeSystem() { return includeSystem; }
}
