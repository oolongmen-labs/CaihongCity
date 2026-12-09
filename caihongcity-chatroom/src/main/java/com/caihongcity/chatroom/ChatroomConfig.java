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
 * <p>启动时读一次（{@code /caihong chat reload} 可重读），非法值回落默认，配置错不让服务器起不来。</p>
 */
public final class ChatroomConfig {

    public static final String RELATIVE = "config/caihongcity-chatroom/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static volatile ChatroomConfig instance;

    private final int historySize;
    private final int maxLength;
    private final int cooldownMs;
    private final int port;
    private final int nicknameSessionDays;

    private ChatroomConfig(int historySize, int maxLength, int cooldownMs, int port, int nicknameSessionDays) {
        this.historySize = historySize;
        this.maxLength = maxLength;
        this.cooldownMs = cooldownMs;
        this.port = port;
        this.nicknameSessionDays = nicknameSessionDays;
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
        int history = 1024;
        int maxLength = 256;
        int cooldown = 1000;
        int port = 8891;
        int nickDays = 30;
        try {
            if (Files.exists(path)) {
                final JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                history = clamp(o, "history_size", history, 16, 8192);
                maxLength = clamp(o, "max_length", maxLength, 16, 512);
                cooldown = clamp(o, "cooldown_ms", cooldown, 0, 60_000);
                port = clamp(o, "standalone_port", port, 1024, 65_535);
                nickDays = clamp(o, "nickname_session_days", nickDays, 1, 365);
            } else {
                final JsonObject o = new JsonObject();
                o.addProperty("history_size", history);
                o.addProperty("max_length", maxLength);
                o.addProperty("cooldown_ms", cooldown);
                o.addProperty("standalone_port", port);
                o.addProperty("nickname_session_days", nickDays);
                Files.createDirectories(path.getParent());
                Files.writeString(path, GSON.toJson(o), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            CaihongChatroom.LOGGER.warn("读取 {} 失败，使用默认配置：{}", RELATIVE, e.toString());
        }
        final ChatroomConfig config = new ChatroomConfig(history, maxLength, cooldown, port, nickDays);
        instance = config;
        return config;
    }

    private static int clamp(JsonObject o, String key, int def, int min, int max) {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return def;
        }
        try {
            final int v = o.get(key).getAsInt();
            return Math.max(min, Math.min(max, v));
        } catch (Exception e) {
            return def;
        }
    }

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE);
    }

    public static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("config/caihongcity-chatroom");
    }

    public int historySize() { return historySize; }
    public int maxLength() { return maxLength; }
    public int cooldownMs() { return cooldownMs; }
    public int port() { return port; }
    public int nicknameSessionDays() { return nicknameSessionDays; }
}