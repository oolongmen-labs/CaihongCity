package com.caihongcity.portal.chat;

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
 *
 * <p>升级时会顺手清掉已经作废的键：{@code standalone_port} / {@code standalone_bind}
 * （聊天室早年独立开端口）、{@code nickname_session_days} / {@code nickname_max_length}
 * （昵称登录）、{@code require_login_to_read}（已由 {@code allow_guest_send} 取代）。
 * 留着它们只会让人以为这些开关还有用。</p>
 */
public final class ChatroomConfig {

    public static final String RELATIVE = "config/caihongcity-chatroom/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static volatile ChatroomConfig instance;

    private final int historySize;
    private final int maxLength;
    private final int cooldownMs;
    private final int streamPingSeconds;
    private final int streamQueueSize;
    private final int sseRetryMs;
    private final boolean allowGuestSend;
    private final String avatarSource;
    private final String avatarUrl;

    private ChatroomConfig(int historySize, int maxLength, int cooldownMs,
                           int streamPingSeconds,
                           int streamQueueSize, int sseRetryMs, boolean allowGuestSend,
                           String avatarSource, String avatarUrl) {
        this.historySize = historySize;
        this.maxLength = maxLength;
        this.cooldownMs = cooldownMs;
        this.streamPingSeconds = streamPingSeconds;
        this.streamQueueSize = streamQueueSize;
        this.sseRetryMs = sseRetryMs;
        this.allowGuestSend = allowGuestSend;
        this.avatarSource = avatarSource;
        this.avatarUrl = avatarUrl;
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
        int history = 1000;
        int maxLength = 256;
        int cooldown = 1000;
        int pingSeconds = 15;
        int queueSize = 128;
        int retryMs = 3000;
        boolean allowGuestSend = false;
        String avatarSource = "auto";
        String avatarUrl = "";
        try {
            if (Files.exists(path)) {
                final JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                history = clamp(o, "history_size", history, 16, 8192);
                maxLength = clamp(o, "max_length", maxLength, 16, 512);
                cooldown = clamp(o, "cooldown_ms", cooldown, 0, 60_000);
                pingSeconds = clamp(o, "stream_ping_seconds", pingSeconds, 5, 120);
                queueSize = clamp(o, "stream_queue_size", queueSize, 8, 4096);
                retryMs = clamp(o, "sse_retry_ms", retryMs, 500, 60_000);
                // 老键 require_login_to_read 反过来读一次：它等于「强制登录」，等价于「不允许游客发言」
                allowGuestSend = o.has("require_login_to_read")
                        ? !bool(o, "require_login_to_read", true)
                        : bool(o, "allow_guest_send", allowGuestSend);
                avatarSource = str(o, "avatar_source", avatarSource);
                avatarUrl = optional(o, "avatar_url", avatarUrl);

                // 老配置里没有的新键补写进去，升级后能在文件里看到并直接改
                final JsonObject defaults = new JsonObject();
                defaults.addProperty("history_size", history);
                defaults.addProperty("max_length", maxLength);
                defaults.addProperty("cooldown_ms", cooldown);
                defaults.addProperty("stream_ping_seconds", pingSeconds);
                defaults.addProperty("stream_queue_size", queueSize);
                defaults.addProperty("sse_retry_ms", retryMs);
                defaults.addProperty("allow_guest_send", allowGuestSend);
                defaults.addProperty("avatar_source", avatarSource);
                defaults.addProperty("avatar_url", avatarUrl);
                boolean changed = false;
                // 作废的键读一次就删掉：留着会让人以为它们还有用（require_login_to_read 尤其危险，
                // 它会盖住 allow_guest_send）
                for (String dead : new String[]{"require_login_to_read", "standalone_port", "standalone_bind",
                        "nickname_session_days", "nickname_max_length"}) {
                    if (o.has(dead)) {
                        o.remove(dead);
                        changed = true;
                    }
                }
                // 1024 是旧默认值，从没被手工改过；按新口径统一成 1000
                if (o.has("history_size") && o.get("history_size").getAsInt() == 1024) {
                    history = 1000;
                    o.addProperty("history_size", history);
                    changed = true;
                }
                for (String key : defaults.keySet()) {
                    if (!o.has(key)) {
                        o.add(key, defaults.get(key));
                        changed = true;
                    }
                }
                if (changed) {
                    Files.writeString(path, GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
                }
            } else {
                final JsonObject o = new JsonObject();
                o.addProperty("history_size", history);
                o.addProperty("max_length", maxLength);
                o.addProperty("cooldown_ms", cooldown);
                o.addProperty("stream_ping_seconds", pingSeconds);
                o.addProperty("stream_queue_size", queueSize);
                o.addProperty("sse_retry_ms", retryMs);
                o.addProperty("allow_guest_send", allowGuestSend);
                o.addProperty("avatar_source", avatarSource);
                o.addProperty("avatar_url", avatarUrl);
                Files.createDirectories(path.getParent());
                Files.writeString(path, GSON.toJson(o), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            ChatroomModule.LOGGER.warn("读取 {} 失败，使用默认配置：{}", RELATIVE, e.toString());
        }
        final ChatroomConfig config = new ChatroomConfig(history, maxLength, cooldown,
                pingSeconds, queueSize, retryMs, allowGuestSend, avatarSource, avatarUrl);
        instance = config;
        return config;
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

    /** 允许空串（头像地址留空表示不显示头像），只做去空格。 */
    private static String optional(JsonObject o, String key, String def) {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return def;
        }
        try {
            return o.get(key).getAsString().trim();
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
    public int streamPingSeconds() { return streamPingSeconds; }
    public int streamQueueSize() { return streamQueueSize; }
    public int sseRetryMs() { return sseRetryMs; }
    /** 是否允许未登录的访客以「访客」身份发言（默认关闭）。读取始终不需要登录。 */
    public boolean allowGuestSend() { return allowGuestSend; }
    /** 头像来源：auto / mojang / littleskin / off。 */
    public String avatarSource() { return avatarSource; }
    /** 自定义头像地址模板（用 {uuid} 占位），非空时优先于 avatar_source。 */
    public String avatarUrl() { return avatarUrl; }
}