package com.caihongcity.portal.auth;

import com.caihongcity.portal.CaihongPortal;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * LittleSkin「Yggdrasil Connect」：OAuth 2.0 设备代码流（RFC 8628）。
 *
 * <p>和 {@link YggdrasilProvider} 的区别是<b>完全不接触密码</b>：门户只拿到一对
 * {@code user_code} / {@code device_code}，让玩家去 LittleSkin 官方页面上自己登录并勾选授权，
 * 门户在后台按 {@code interval} 轮询换取 ID 令牌，从令牌的 {@code selectedProfile} 里读角色 UUID。
 * 玩家的密码只在 LittleSkin 的页面上输入，永远不会经过本站。</p>
 *
 * <p>每个服主需要自己在 LittleSkin 注册一个 OAuth 应用（并申请开设备码流），
 * {@code client_id} 由配置提供，这里不内置任何公共应用。</p>
 */
public final class YggdrasilConnectProvider implements VerificationProvider {

    public static final String ID = "yggdrasil_connect";
    public static final String DEFAULT_DISCOVERY =
            "https://open.littleskin.cn/.well-known/openid-configuration";
    /** {@code PlayerProfiles.Select} 让玩家在授权页挑一个角色，令牌里就带 {@code selectedProfile}。 */
    public static final String DEFAULT_SCOPES = "openid Yggdrasil.PlayerProfiles.Select";

    private static final long DISCOVERY_TTL_MS = 10 * 60 * 1000L;
    private static final long JWKS_TTL_MS = 10 * 60 * 1000L;

    /** 设备授权响应。 */
    public record DeviceCode(String deviceCode, String userCode, String verificationUri,
                             String verificationUriComplete, int expiresIn, int interval) {
    }

    /** 轮询结果。{@code uuid} 只在 {@link PollStatus#DONE} 时有值。 */
    public enum PollStatus {
        /** 玩家还没完成授权，继续等。 */
        PENDING,
        /** 轮询太快，LittleSkin 要求放慢。 */
        SLOW_DOWN,
        /** 授权完成，{@code uuid} 可用。 */
        DONE,
        /** 玩家点了拒绝。 */
        DENIED,
        /** 设备码过期。 */
        EXPIRED
    }

    public record PollResult(PollStatus status, UUID uuid, String message) {
    }

    private record Discovery(String issuer, String deviceEndpoint, String tokenEndpoint, String jwksUri) {
    }

    private final String clientId;
    private final String title;
    private final String discoveryUrl;
    private final String scopes;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private volatile Discovery discovery;
    private volatile long discoveryAt;
    private volatile JsonObject jwks;
    private volatile long jwksAt;

    public YggdrasilConnectProvider(String clientId, String title, String discoveryUrl, String scopes) {
        this.clientId = clientId == null ? "" : clientId.trim();
        this.title = title == null || title.isBlank() ? "LittleSkin" : title;
        this.discoveryUrl = discoveryUrl == null || discoveryUrl.isBlank() ? DEFAULT_DISCOVERY : discoveryUrl.trim();
        this.scopes = scopes == null || scopes.isBlank() ? DEFAULT_SCOPES : scopes.trim();
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String title() {
        return title;
    }

    @Override
    public boolean available() {
        return !clientId.isEmpty();
    }

    @Override
    public boolean browserFlow() {
        return true;
    }

    /** 申请一个设备码。服主没填 client_id 或应用不在 LittleSkin 白名单里都会在这里报错。 */
    public DeviceCode start() throws VerificationException {
        if (!available()) {
            throw new VerificationException("服务器还没有配置 LittleSkin OAuth 应用（client_id 为空）");
        }
        final Discovery d = discovery();
        final String body = "client_id=" + enc(clientId) + "&scope=" + enc(scopes);
        final JsonObject out = send(d.deviceEndpoint(), body, "申请设备码");
        final String deviceCode = str(out, "device_code");
        final String userCode = str(out, "user_code");
        if (deviceCode.isEmpty() || userCode.isEmpty()) {
            throw new VerificationException("LittleSkin 没有返回设备码，请稍后重试");
        }
        final int expiresIn = out.has("expires_in") ? out.get("expires_in").getAsInt() : 300;
        final int interval = Math.max(1, out.has("interval") ? out.get("interval").getAsInt() : 5);
        return new DeviceCode(deviceCode, userCode,
                str(out, "verification_uri"), str(out, "verification_uri_complete"), expiresIn, interval);
    }

    /** 轮询一次。{@code PENDING} / {@code SLOW_DOWN} 都不是错误，接着轮就行。 */
    public PollResult poll(String deviceCode) throws VerificationException {
        if (!available()) {
            throw new VerificationException("服务器还没有配置 LittleSkin OAuth 应用（client_id 为空）");
        }
        final Discovery d = discovery();
        final String body = "grant_type=" + enc("urn:ietf:params:oauth:grant-type:device_code")
                + "&device_code=" + enc(deviceCode)
                + "&client_id=" + enc(clientId);
        final HttpResponse<String> res = rawPost(d.tokenEndpoint(), body);
        if (res.statusCode() >= 400) {
            final JsonObject err = parse(res.body());
            final String code = str(err, "error");
            final String desc = str(err, "error_description");
            return switch (code) {
                case "authorization_pending" -> new PollResult(PollStatus.PENDING, null, "");
                case "slow_down" -> new PollResult(PollStatus.SLOW_DOWN, null, "");
                case "access_denied" -> new PollResult(PollStatus.DENIED, null, "你在授权页取消了授权");
                case "expired_token" -> new PollResult(PollStatus.EXPIRED, null, "设备码已过期，请重新验证");
                case "invalid_grant" -> new PollResult(PollStatus.EXPIRED, null, "设备码已失效，请重新验证");
                default -> throw new VerificationException(desc.isEmpty()
                        ? "LittleSkin 拒绝了请求（" + code + "）" : desc);
            };
        }
        final JsonObject token = parse(res.body());
        final UUID uuid = uuidFromToken(token, d);
        if (uuid == null) {
            throw new VerificationException("授权成功了，但令牌里没有角色信息（缺少 selectedProfile）");
        }
        return new PollResult(PollStatus.DONE, uuid, "");
    }

    /**
     * 从令牌里取角色 UUID：优先 ID 令牌的 {@code selectedProfile}，
     * 没有就退到 {@code availableProfiles}（仅当只有一个角色），再退到 userinfo 端点。
     */
    private UUID uuidFromToken(JsonObject token, Discovery d) throws VerificationException {
        final String idToken = str(token, "id_token");
        JsonObject claims = null;
        if (!idToken.isEmpty()) {
            if (jwks == null || System.currentTimeMillis() - jwksAt > JWKS_TTL_MS) {
                jwks = fetchJson(d.jwksUri(), "获取签名公钥");
                jwksAt = System.currentTimeMillis();
            }
            claims = JwtVerifier.verify(jwks, idToken, d.issuer(), clientId);
            final UUID selected = profileUuid(claims.get("selectedProfile"));
            if (selected != null) {
                return selected;
            }
            final UUID single = singleAvailableProfile(claims.get("availableProfiles"));
            if (single != null) {
                return single;
            }
        }
        final String accessToken = str(token, "access_token");
        if (!accessToken.isEmpty() && d.issuer() != null) {
            final JsonObject info = userinfo(d, accessToken);
            final UUID selected = profileUuid(info.get("selectedProfile"));
            if (selected != null) {
                return selected;
            }
            final UUID single = singleAvailableProfile(info.get("availableProfiles"));
            if (single != null) {
                return single;
            }
        }
        return null;
    }

    private JsonObject userinfo(Discovery d, String accessToken) throws VerificationException {
        final String url = d.issuer() + "/oauth/userinfo";
        try {
            final HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Accept", "application/json");
            final HttpResponse<String> res = http.send(b.GET().build(), HttpResponse.BodyHandlers.ofString());
            return res.statusCode() < 400 ? parse(res.body()) : new JsonObject();
        } catch (Exception e) {
            throw new VerificationException("读取用户信息失败：" + e.getMessage(), e);
        }
    }

    private static UUID profileUuid(JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return null;
        }
        final String id = str(element.getAsJsonObject(), "id");
        try {
            return id.isEmpty() ? null : undashed(id);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static UUID singleAvailableProfile(JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            return null;
        }
        final JsonArray array = element.getAsJsonArray();
        if (array.size() != 1) {
            return null;
        }
        return profileUuid(array.get(0));
    }

    /** Yggdrasil 的 UUID 是 32 位无连字符形式，这里补上连字符。 */
    static UUID undashed(String id) {
        final String clean = id.trim().toLowerCase(java.util.Locale.ROOT).replace("-", "");
        if (clean.length() != 32) {
            throw new IllegalArgumentException("uuid 长度不对");
        }
        return UUID.fromString(clean.substring(0, 8) + "-" + clean.substring(8, 12) + "-"
                + clean.substring(12, 16) + "-" + clean.substring(16, 20) + "-" + clean.substring(20));
    }

    // ---------------- 发现文档 / HTTP ----------------

    private Discovery discovery() throws VerificationException {
        final Discovery cached = discovery;
        if (cached != null && System.currentTimeMillis() - discoveryAt < DISCOVERY_TTL_MS) {
            return cached;
        }
        final JsonObject doc = fetchJson(discoveryUrl, "读取 OIDC 发现文档");
        final String deviceEndpoint = str(doc, "device_authorization_endpoint");
        final String tokenEndpoint = str(doc, "token_endpoint");
        if (deviceEndpoint.isEmpty() || tokenEndpoint.isEmpty()) {
            throw new VerificationException("认证服务器没有提供设备码流端点，无法使用这种方式");
        }
        final Discovery d = new Discovery(str(doc, "issuer"), deviceEndpoint, tokenEndpoint, str(doc, "jwks_uri"));
        discovery = d;
        discoveryAt = System.currentTimeMillis();
        return d;
    }

    private JsonObject fetchJson(String url, String what) throws VerificationException {
        if (url == null || url.isBlank()) {
            throw new VerificationException(what + "失败：地址为空");
        }
        try {
            final HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                    .header("Accept", "application/json").GET().build();
            final HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() >= 400) {
                throw new VerificationException(what + "失败：HTTP " + res.statusCode());
            }
            return parse(res.body());
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            throw new VerificationException(what + "失败：" + e.getMessage(), e);
        }
    }

    private JsonObject send(String url, String form, String what) throws VerificationException {
        final HttpResponse<String> res = rawPost(url, form);
        if (res.statusCode() >= 400) {
            final JsonObject err = parse(res.body());
            final String code = str(err, "error");
            final String desc = str(err, "error_description");
            if ("invalid_client".equals(code)) {
                throw new VerificationException("LittleSkin 不认这个 OAuth 应用（" + desc
                        + "）：请确认 client_id 正确，且该应用已申请设备码流白名单");
            }
            throw new VerificationException(what + "失败：" + (desc.isEmpty() ? code : desc));
        }
        return parse(res.body());
    }

    private HttpResponse<String> rawPost(String url, String form) throws VerificationException {
        try {
            final HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                    .build();
            return http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new VerificationException("连接认证服务器失败：" + e.getMessage(), e);
        }
    }

    private static JsonObject parse(String body) {
        try {
            final JsonElement element = JsonParser.parseString(body == null ? "{}" : body);
            return element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
        } catch (Exception e) {
            CaihongPortal.LOGGER.debug("解析认证服务器响应失败：{}", e.toString());
            return new JsonObject();
        }
    }

    private static String str(JsonObject object, String key) {
        return JwtVerifier.optString(object, key, "");
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** 供日志/文档用的范围说明。 */
    public static List<String> defaultScopes() {
        final List<String> list = new ArrayList<>();
        for (String s : DEFAULT_SCOPES.split(" ")) {
            if (!s.isBlank()) {
                list.add(s);
            }
        }
        return list;
    }
}