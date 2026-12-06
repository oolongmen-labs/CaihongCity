package com.caihongcity.portal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * {@code config/caihongcity-portal/config.json}
 *
 * <p>启动时读一次，改完重启。非法值回落默认，配置错不让服务器起不来。</p>
 */
public final class PortalConfig {

    public static final String RELATIVE = "config/caihongcity-portal/config.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static volatile PortalConfig instance;

    private final int port;
    private final String bind;
    private final String publicUrl;
    private final int sessionDays;
    private final int pendingMinutes;
    private final int minPasswordLength;
    private final String provider;
    private final String yggdrasilApiRoot;
    private final String yggdrasilTitle;
    private final String microsoftClientId;
    private final String microsoftClientSecret;
    private final String microsoftRedirectUri;
    private final String microsoftTenant;

    private PortalConfig(int port, String bind, String publicUrl, int sessionDays, int pendingMinutes,
                         int minPasswordLength, String provider, String yggdrasilApiRoot, String yggdrasilTitle,
                         String microsoftClientId, String microsoftClientSecret, String microsoftRedirectUri,
                         String microsoftTenant) {
        this.port = port;
        this.bind = bind;
        this.publicUrl = publicUrl;
        this.sessionDays = sessionDays;
        this.pendingMinutes = pendingMinutes;
        this.minPasswordLength = minPasswordLength;
        this.provider = provider;
        this.yggdrasilApiRoot = yggdrasilApiRoot;
        this.yggdrasilTitle = yggdrasilTitle;
        this.microsoftClientId = microsoftClientId;
        this.microsoftClientSecret = microsoftClientSecret;
        this.microsoftRedirectUri = microsoftRedirectUri;
        this.microsoftTenant = microsoftTenant;
    }

    public static PortalConfig get() {
        PortalConfig local = instance;
        if (local == null) {
            local = load();
        }
        return local;
    }

    public static synchronized PortalConfig load() {
        final Path path = path();
        int port = 8890;
        String bind = "0.0.0.0";
        String publicUrl = "";
        int sessionDays = 30;
        int pendingMinutes = 15;
        int minPassword = 8;
        String provider = "yggdrasil";
        String apiRoot = "https://littleskin.cn/api/yggdrasil";
        String title = "LittleSkin";
        String msClientId = "";
        String msClientSecret = System.getenv().getOrDefault("CAIHONG_MICROSOFT_CLIENT_SECRET", "");
        String msRedirectUri = "";
        String msTenant = "consumers";

        try {
            if (!Files.isRegularFile(path)) {
                Files.createDirectories(path.getParent());
                final JsonObject def = new JsonObject();
                def.addProperty("port", port);
                def.addProperty("bind", bind);
                def.addProperty("public_url", "");
                def.addProperty("session_days", sessionDays);
                def.addProperty("pending_minutes", pendingMinutes);
                def.addProperty("min_password_length", minPassword);
                def.addProperty("provider", provider);
                final JsonObject ygg = new JsonObject();
                ygg.addProperty("api_root", apiRoot);
                ygg.addProperty("title", title);
                def.add("yggdrasil", ygg);
                final JsonObject ms = new JsonObject();
                ms.addProperty("client_id", "");
                ms.addProperty("client_secret", "");
                ms.addProperty("redirect_uri", "");
                ms.addProperty("tenant", "consumers");
                def.add("microsoft", ms);
                Files.writeString(path, GSON.toJson(def) + System.lineSeparator(), StandardCharsets.UTF_8);
            } else {
                final JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                port = clamp(o, "port", port, 1, 65535);
                bind = str(o, "bind", bind);
                publicUrl = str(o, "public_url", publicUrl);
                sessionDays = clamp(o, "session_days", sessionDays, 1, 365);
                pendingMinutes = clamp(o, "pending_minutes", pendingMinutes, 1, 120);
                minPassword = clamp(o, "min_password_length", minPassword, 6, 64);
                provider = str(o, "provider", provider);
                if (o.has("yggdrasil") && o.get("yggdrasil").isJsonObject()) {
                    final JsonObject ygg = o.getAsJsonObject("yggdrasil");
                    apiRoot = str(ygg, "api_root", apiRoot);
                    title = str(ygg, "title", title);
                }
                if (o.has("microsoft") && o.get("microsoft").isJsonObject()) {
                    final JsonObject ms = o.getAsJsonObject("microsoft");
                    msClientId = str(ms, "client_id", msClientId);
                    msClientSecret = str(ms, "client_secret", msClientSecret);
                    msRedirectUri = str(ms, "redirect_uri", msRedirectUri);
                    msTenant = str(ms, "tenant", msTenant);
                }
            }
        } catch (Exception e) {
            CaihongPortal.LOGGER.warn("读取门户配置失败，使用默认值：{}", e.toString());
        }
        final String envSecret = System.getenv("CAIHONG_MICROSOFT_CLIENT_SECRET");
        if (envSecret != null && !envSecret.isBlank()) {
            msClientSecret = envSecret;
        }
        instance = new PortalConfig(port, bind, publicUrl, sessionDays, pendingMinutes, minPassword, provider, apiRoot, title,
                msClientId, msClientSecret, msRedirectUri, msTenant);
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

    private static String str(JsonObject o, String key, String def) {
        if (!o.has(key)) {
            return def;
        }
        try {
            final String v = o.get(key).getAsString().trim();
            return v.isEmpty() ? def : v;
        } catch (Exception e) {
            return def;
        }
    }

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE).toAbsolutePath().normalize();
    }

    public static Path configDir() {
        return path().getParent();
    }

    /** 聊天里展示给玩家、供浏览器打开的地址；没配就用本机端口。 */
    public String baseUrl() {
        if (!publicUrl.isEmpty()) {
            return publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        }
        return "http://localhost:" + port;
    }

    public int port() { return port; }
    public String bind() { return bind; }
    public int sessionDays() { return sessionDays; }
    public int pendingMinutes() { return pendingMinutes; }
    public int minPasswordLength() { return minPasswordLength; }
    public String provider() { return provider; }
    public String yggdrasilApiRoot() { return yggdrasilApiRoot; }
    public String yggdrasilTitle() { return yggdrasilTitle; }
    public String microsoftClientId() { return microsoftClientId; }
    public String microsoftClientSecret() { return microsoftClientSecret; }
    public String microsoftRedirectUri() {
        return microsoftRedirectUri.isBlank() ? baseUrl() + "/api/microsoft/callback" : microsoftRedirectUri;
    }
    public String microsoftTenant() { return microsoftTenant.isBlank() ? "consumers" : microsoftTenant; }
}
