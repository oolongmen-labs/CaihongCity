package com.caihongcity.portal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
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
    private final int loginMaxAttempts;
    private final int loginWindowSeconds;
    private final int pendingMaxAttempts;
    private final int minPasswordLength;
    private final String provider;
    private final String yggdrasilApiRoot;
    private final String yggdrasilTitle;
    private final String microsoftClientId;
    private final String microsoftClientSecret;
    private final String microsoftRedirectUri;
    private final String microsoftTenant;
    private final Connect connect;
    private final Pairing pairing;
    /** 配置里手写的首页入口，启动时注册到门户。 */
    private final java.util.List<String[]> extraLinks;

    private PortalConfig(int port, String bind, String publicUrl, int sessionDays, int pendingMinutes,
                         int loginMaxAttempts, int loginWindowSeconds, int pendingMaxAttempts,
                         int minPasswordLength, String provider, String yggdrasilApiRoot, String yggdrasilTitle,
                         String microsoftClientId, String microsoftClientSecret, String microsoftRedirectUri,
                         String microsoftTenant, Connect connect, Pairing pairing,
                         java.util.List<String[]> extraLinks) {
        this.port = port;
        this.bind = bind;
        this.publicUrl = publicUrl;
        this.sessionDays = sessionDays;
        this.pendingMinutes = pendingMinutes;
        this.loginMaxAttempts = loginMaxAttempts;
        this.loginWindowSeconds = loginWindowSeconds;
        this.pendingMaxAttempts = pendingMaxAttempts;
        this.minPasswordLength = minPasswordLength;
        this.provider = provider;
        this.yggdrasilApiRoot = yggdrasilApiRoot;
        this.yggdrasilTitle = yggdrasilTitle;
        this.microsoftClientId = microsoftClientId;
        this.microsoftClientSecret = microsoftClientSecret;
        this.microsoftRedirectUri = microsoftRedirectUri;
        this.microsoftTenant = microsoftTenant;
        this.connect = connect;
        this.pairing = pairing;
        this.extraLinks = java.util.List.copyOf(extraLinks);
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
        int loginMaxAttempts = 5;
        int loginWindowSeconds = 300;
        int pendingMaxAttempts = 5;
        int minPassword = 8;
        String provider = "yggdrasil";
        String apiRoot = "https://littleskin.cn/api/yggdrasil";
        String title = "LittleSkin";
        String msClientId = "";
        String msClientSecret = System.getenv().getOrDefault("CAIHONG_MICROSOFT_CLIENT_SECRET", "");
        String msRedirectUri = "";
        String msTenant = "consumers";
        String connectClientId = "";
        String connectClientSecret = System.getenv().getOrDefault("CAIHONG_LITTLESKIN_CLIENT_SECRET", "");
        String connectTitle = "LittleSkin";
        String connectFlow = "auto";
        String connectRedirectUri = "";
        String connectDiscoveryUrl = "https://open.littleskin.cn/.well-known/openid-configuration";
        String connectScopes = "openid Yggdrasil.PlayerProfiles.Select";
        String connectAuthorize = "https://littleskin.cn/oauth/authorize";
        String connectToken = "https://littleskin.cn/oauth/token";
        boolean pairingEnabled = true;
        int pairTtl = 300;
        int pairAttempts = 3;
        int pairWindow = 300;
        String pairSecret = "";
        final java.util.List<String[]> extraLinks = new java.util.ArrayList<>();

        try {
            if (!Files.isRegularFile(path)) {
                Files.createDirectories(path.getParent());
                final JsonObject def = new JsonObject();
                def.addProperty("port", port);
                def.addProperty("bind", bind);
                def.addProperty("public_url", "");
                def.addProperty("session_days", sessionDays);
                def.addProperty("pending_minutes", pendingMinutes);
                def.addProperty("login_max_attempts", loginMaxAttempts);
                def.addProperty("login_window_seconds", loginWindowSeconds);
                def.addProperty("pending_max_attempts", pendingMaxAttempts);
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
                def.add("yggdrasil_connect", connectDefaults(connectClientId, connectClientSecret,
                        connectTitle, connectFlow, connectRedirectUri, connectDiscoveryUrl,
                        connectScopes, connectAuthorize, connectToken));
                def.add("pairing", pairingDefaults(true, 300, 3, 300, ""));
                def.add("links", new JsonArray());
                Files.writeString(path, GSON.toJson(def) + System.lineSeparator(), StandardCharsets.UTF_8);
            } else {
                final JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                port = clamp(o, "port", port, 1, 65535);
                bind = str(o, "bind", bind);
                publicUrl = str(o, "public_url", publicUrl);
                sessionDays = clamp(o, "session_days", sessionDays, 1, 365);
                pendingMinutes = clamp(o, "pending_minutes", pendingMinutes, 1, 120);
                loginMaxAttempts = clamp(o, "login_max_attempts", loginMaxAttempts, 1, 100);
                loginWindowSeconds = clamp(o, "login_window_seconds", loginWindowSeconds, 10, 86_400);
                pendingMaxAttempts = clamp(o, "pending_max_attempts", pendingMaxAttempts, 1, 20);

                // 老配置里没有的新键补写进去，升级后能在文件里看到并直接改
                final JsonObject defaults = new JsonObject();
                defaults.addProperty("login_max_attempts", loginMaxAttempts);
                defaults.addProperty("login_window_seconds", loginWindowSeconds);
                defaults.addProperty("pending_max_attempts", pendingMaxAttempts);
                boolean changed = false;
                for (String key : defaults.keySet()) {
                    if (!o.has(key)) {
                        o.add(key, defaults.get(key));
                        changed = true;
                    }
                }
                if (changed) {
                    Files.writeString(path, GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
                }
                minPassword = clamp(o, "min_password_length", minPassword, 6, 64);
                provider = str(o, "provider", provider);
                if (o.has("yggdrasil") && o.get("yggdrasil").isJsonObject()) {
                    final JsonObject ygg = o.getAsJsonObject("yggdrasil");
                    apiRoot = str(ygg, "api_root", apiRoot);
                    title = str(ygg, "title", title);
                }
                // 首页入口：手写的 [{id,title,url,description}]，例如指向独立端口的线路图工具
                if (o.has("links") && o.get("links").isJsonArray()) {
                    for (JsonElement element : o.getAsJsonArray("links")) {
                        if (!element.isJsonObject()) {
                            continue;
                        }
                        final JsonObject l = element.getAsJsonObject();
                        final String id = str(l, "id", "");
                        final String linkTitle = str(l, "title", "");
                        final String url = str(l, "url", "");
                        if (!id.isBlank() && !linkTitle.isBlank() && !url.isBlank()) {
                            extraLinks.add(new String[]{id, linkTitle, url, str(l, "description", "")});
                        }
                    }
                }
                if (!o.has("links")) {
                    o.add("links", new JsonArray());
                    Files.writeString(path, GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
                }
                if (o.has("microsoft") && o.get("microsoft").isJsonObject()) {
                    final JsonObject ms = o.getAsJsonObject("microsoft");
                    msClientId = str(ms, "client_id", msClientId);
                    msClientSecret = str(ms, "client_secret", msClientSecret);
                    msRedirectUri = str(ms, "redirect_uri", msRedirectUri);
                    msTenant = str(ms, "tenant", msTenant);
                }
                // 游戏内登录码（配对码）：老配置没有这一段就补写默认块并生成密钥
                if (!o.has("pairing") || !o.get("pairing").isJsonObject()) {
                    o.add("pairing", pairingDefaults(true, pairTtl, pairAttempts, pairWindow, ""));
                    Files.writeString(path, GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
                }
                {
                    final JsonObject pair = o.getAsJsonObject("pairing");
                    if (pair.has("enabled")) {
                        try {
                            pairingEnabled = pair.get("enabled").getAsBoolean();
                        } catch (Exception ignored) {
                            pairingEnabled = true;
                        }
                    }
                    pairTtl = clamp(pair, "code_ttl_seconds", pairTtl, 60, 3600);
                    pairAttempts = clamp(pair, "max_attempts", pairAttempts, 1, 20);
                    pairWindow = clamp(pair, "window_seconds", pairWindow, 10, 86_400);
                    pairSecret = str(pair, "code_secret", "");
                    boolean fill = !pair.has("enabled") || !pair.has("code_ttl_seconds")
                            || !pair.has("max_attempts") || !pair.has("window_seconds");
                    if (pairSecret.isBlank()) {
                        pairSecret = newSecret();
                        fill = true;
                    }
                    if (fill) {
                        final JsonObject filled = pairingDefaults(pairingEnabled, pairTtl, pairAttempts, pairWindow, pairSecret);
                        for (String key : filled.keySet()) {
                            if (!pair.has(key)) {
                                pair.add(key, filled.get(key));
                            }
                        }
                        pair.addProperty("enabled", pairingEnabled);
                        pair.addProperty("code_ttl_seconds", pairTtl);
                        pair.addProperty("max_attempts", pairAttempts);
                        pair.addProperty("window_seconds", pairWindow);
                        pair.addProperty("code_secret", pairSecret);
                        Files.writeString(path, GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
                    }
                }
                // 老配置没有这一段，补写默认块，服主能在文件里看到要填哪个键
                if (!o.has("yggdrasil_connect") || !o.get("yggdrasil_connect").isJsonObject()) {
                    o.add("yggdrasil_connect", connectDefaults(connectClientId, connectClientSecret,
                            connectTitle, connectFlow, connectRedirectUri, connectDiscoveryUrl,
                            connectScopes, connectAuthorize, connectToken));
                    Files.writeString(path, GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
                } else {
                    final JsonObject connect = o.getAsJsonObject("yggdrasil_connect");
                    connectClientId = str(connect, "client_id", connectClientId);
                    connectClientSecret = str(connect, "client_secret", connectClientSecret);
                    connectTitle = str(connect, "title", connectTitle);
                    connectFlow = str(connect, "flow", connectFlow);
                    connectRedirectUri = str(connect, "redirect_uri", connectRedirectUri);
                    connectDiscoveryUrl = str(connect, "discovery_url", connectDiscoveryUrl);
                    connectScopes = str(connect, "scopes", connectScopes);
                    connectAuthorize = str(connect, "authorization_endpoint", connectAuthorize);
                    connectToken = str(connect, "token_endpoint", connectToken);
                    // 缺的键补写回文件，服主升级后能直接看到全部可改项
                    final JsonObject filled = connectDefaults(connectClientId, connectClientSecret,
                            connectTitle, connectFlow, connectRedirectUri, connectDiscoveryUrl,
                            connectScopes, connectAuthorize, connectToken);
                    boolean missing = false;
                    for (String key : filled.keySet()) {
                        if (!connect.has(key)) {
                            connect.add(key, filled.get(key));
                            missing = true;
                        }
                    }
                    if (missing) {
                        Files.writeString(path, GSON.toJson(o) + System.lineSeparator(), StandardCharsets.UTF_8);
                    }
                }
            }
        } catch (Exception e) {
            CaihongPortal.LOGGER.warn("读取门户配置失败，使用默认值：{}", e.toString());
        }
        final String envSecret = System.getenv("CAIHONG_MICROSOFT_CLIENT_SECRET");
        if (envSecret != null && !envSecret.isBlank()) {
            msClientSecret = envSecret;
        }
        instance = new PortalConfig(port, bind, publicUrl, sessionDays, pendingMinutes,
                loginMaxAttempts, loginWindowSeconds, pendingMaxAttempts,
                minPassword, provider, apiRoot, title,
                msClientId, msClientSecret, msRedirectUri, msTenant,
                new Connect(connectClientId, connectClientSecret, connectTitle, connectFlow,
                        connectRedirectUri, connectDiscoveryUrl, connectScopes,
                        connectAuthorize, connectToken),
                new Pairing(pairingEnabled, pairTtl, pairAttempts, pairWindow, pairSecret), extraLinks);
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

    /** 对外地址原值（网页端部署地址），空串表示没配。 */
    public String publicUrl() {
        return publicUrl;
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
    public int loginMaxAttempts() { return loginMaxAttempts; }
    public int loginWindowSeconds() { return loginWindowSeconds; }
    public int pendingMaxAttempts() { return pendingMaxAttempts; }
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

    /** LittleSkin（Yggdrasil Connect）配置。 */
    public Connect connect() { return connect; }

    /** 游戏内登录码（配对码）配置。 */
    public Pairing pairing() { return pairing; }

    public boolean pairingEnabled() { return pairing != null && pairing.enabled(); }
    public int pairingCodeTtlSeconds() { return pairing == null ? 300 : pairing.codeTtlSeconds(); }
    public int pairingMaxAttempts() { return pairing == null ? 3 : pairing.maxAttempts(); }
    public int pairingWindowSeconds() { return pairing == null ? 300 : pairing.windowSeconds(); }
    /** 登录码摘要用的服务端密钥（空串表示没配，此时拒绝发码）。 */
    public String pairingSecret() { return pairing == null ? "" : pairing.codeSecret(); }

    private static String newSecret() {
        final byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static JsonObject pairingDefaults(boolean enabled, int ttl, int attempts, int window, String secret) {
        final JsonObject o = new JsonObject();
        o.addProperty("enabled", enabled);
        o.addProperty("code_ttl_seconds", ttl);
        o.addProperty("max_attempts", attempts);
        o.addProperty("window_seconds", window);
        o.addProperty("code_secret", secret);
        return o;
    }

    /**
     * 游戏内登录码（配对码）：玩家在游戏里敲 {@code /account code} 领 8 位码，网页凭码建号或重设密码。
     *
     * <p>{@code code_secret} 是码摘要的 HMAC 密钥，首启自动生成；改了它等于作废所有未用的码。
     * {@code enabled=false} 可以整体关掉这条注册路径（回到只走 OAuth 的老流程）。</p>
     */
    public record Pairing(boolean enabled, int codeTtlSeconds, int maxAttempts, int windowSeconds,
                          String codeSecret) {
    }

    /** LittleSkin OAuth 应用 ID，空表示没配置这种登录方式。 */
    public String connectClientId() { return connect == null ? "" : connect.clientId(); }
    public String connectClientSecret() { return connect == null ? "" : connect.clientSecret(); }
    public String connectTitle() { return connect == null ? "LittleSkin" : connect.titleOr(); }
    /** code / device / auto。 */
    public String connectFlow() { return connect == null ? "auto" : connect.flow(); }
    /** 授权码流的回调地址；未配置时按 public_url 推导。 */
    public String connectRedirectUri() {
        if (connect != null && connect.redirectUri() != null && !connect.redirectUri().isBlank()) {
            return connect.redirectUri();
        }
        return baseUrl() + "/api/browser/callback";
    }
    public String connectAuthorizeEndpoint() {
        return connect == null || connect.authorizeEndpoint().isBlank()
                ? "https://littleskin.cn/oauth/authorize" : connect.authorizeEndpoint();
    }
    public String connectTokenEndpoint() {
        return connect == null || connect.tokenEndpoint().isBlank()
                ? "https://littleskin.cn/oauth/token" : connect.tokenEndpoint();
    }
    public String connectDiscoveryUrl() {
        return connect == null || connect.discoveryUrl().isBlank()
                ? "https://open.littleskin.cn/.well-known/openid-configuration" : connect.discoveryUrl();
    }
    /** 配置里的首页入口：{id, title, url, description}。 */
    public java.util.List<String[]> extraLinks() { return extraLinks; }

    public String connectScopes() {
        if (connect == null || connect.scopes().isBlank()) {
            return "openid Yggdrasil.PlayerProfiles.Select";
        }
        return connect.scopes();
    }

    private static JsonObject connectDefaults(String clientId, String clientSecret, String title, String flow,
                                             String redirectUri, String discoveryUrl, String scopes,
                                             String authorizeEndpoint, String tokenEndpoint) {
        final JsonObject connect = new JsonObject();
        connect.addProperty("client_id", clientId);
        connect.addProperty("client_secret", clientSecret);
        connect.addProperty("title", title);
        connect.addProperty("flow", flow);
        connect.addProperty("redirect_uri", redirectUri);
        connect.addProperty("discovery_url", discoveryUrl);
        connect.addProperty("scopes", scopes);
        connect.addProperty("authorization_endpoint", authorizeEndpoint);
        connect.addProperty("token_endpoint", tokenEndpoint);
        return connect;
    }

    /**
     * LittleSkin（Yggdrasil Connect）登录配置。
     *
     * <p>两套标准都能用：{@code code} 走授权码流（需要 client_secret 与回调地址），
     * {@code device} 走设备码流（只需要 client_id，玩家在浏览器里输验证码）；
     * {@code auto} 表示填了 client_secret 就用授权码流，否则用设备码流。</p>
     */
    public record Connect(String clientId, String clientSecret, String title, String flow,
                          String redirectUri, String discoveryUrl, String scopes,
                          String authorizeEndpoint, String tokenEndpoint) {

        public boolean code() {
            final String f = flow == null ? "" : flow.trim().toLowerCase(java.util.Locale.ROOT);
            if ("code".equals(f)) {
                return true;
            }
            if ("device".equals(f)) {
                return false;
            }
            return clientSecret != null && !clientSecret.isBlank();
        }

        public boolean device() {
            return !code();
        }

        public String titleOr() {
            return title == null || title.isBlank() ? "LittleSkin" : title;
        }
    }
}
