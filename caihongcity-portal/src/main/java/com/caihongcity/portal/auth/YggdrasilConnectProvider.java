package com.caihongcity.portal.auth;

import com.caihongcity.portal.CaihongPortal;
import com.caihongcity.portal.PortalConfig;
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
 * LittleSkin「Yggdrasil Connect」登录，支持两种标准 OAuth 流程。
 *
 * <ul>
 *   <li><b>授权码流</b>（{@code flow=code}）：门户把浏览器跳到 {@code littleskin.cn/oauth/authorize}，
 *   玩家在 LittleSkin 官方页面登录并选角色，回调带着 {@code code} 回到门户，门户用
 *   {@code client_id + client_secret} 换令牌。这是 LittleSkin 后台「OAuth2 应用」里登记回调 URL 的那套流程。</li>
 *   <li><b>设备码流</b>（{@code flow=device}，RFC 8628）：门户只拿 {@code user_code}/{@code device_code}，
 *   玩家在任意设备的浏览器里输验证码完成授权，门户按 {@code interval} 轮询换令牌。只需 {@code client_id}。</li>
 * </ul>
 *
 * <p>两种方式都<b>完全不接触玩家密码</b>，密码只在 LittleSkin 页面上输入。令牌里的
 * {@code selectedProfile} 就是玩家选的角色 UUID，门户拿它和游戏内角色比对。</p>
 */
public final class YggdrasilConnectProvider implements BrowserVerificationProvider {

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
    private final String clientSecret;
    private final String title;
    private final String discoveryUrl;
    private final String scopes;
    private final boolean codeFlow;
    private final String authorizeEndpoint;
    private final String tokenEndpoint;
    private final String defaultRedirectUri;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private volatile Discovery discovery;
    private volatile long discoveryAt;
    private volatile JsonObject jwks;
    private volatile long jwksAt;

    public YggdrasilConnectProvider(PortalConfig.Connect connect, String fallbackRedirectUri) {
        this.clientId = connect == null || connect.clientId() == null ? "" : connect.clientId().trim();
        this.clientSecret = connect == null || connect.clientSecret() == null ? "" : connect.clientSecret().trim();
        this.title = connect == null ? "LittleSkin" : connect.titleOr();
        this.discoveryUrl = connect == null || connect.discoveryUrl() == null || connect.discoveryUrl().isBlank()
                ? DEFAULT_DISCOVERY : connect.discoveryUrl().trim();
        this.scopes = connect == null || connect.scopes() == null || connect.scopes().isBlank()
                ? DEFAULT_SCOPES : connect.scopes().trim();
        this.codeFlow = connect != null && connect.code();
        this.authorizeEndpoint = connect == null || connect.authorizeEndpoint() == null
                || connect.authorizeEndpoint().isBlank()
                ? "https://littleskin.cn/oauth/authorize" : connect.authorizeEndpoint().trim();
        this.tokenEndpoint = connect == null || connect.tokenEndpoint() == null
                || connect.tokenEndpoint().isBlank()
                ? "https://littleskin.cn/oauth/token" : connect.tokenEndpoint().trim();
        this.defaultRedirectUri = fallbackRedirectUri == null ? "" : fallbackRedirectUri.trim();
    }

    /** 当前用的是授权码流还是设备码流。 */
    public boolean codeFlow() {
        return codeFlow;
    }

    /** 是否使用设备码流（授权码流时为 false，验证页就不显示验证码框）。 */
    public boolean deviceFlow() {
        return !codeFlow;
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
        if (d.deviceEndpoint().isEmpty()) {
            throw new VerificationException("认证服务器没有提供设备码流端点，请改用授权码流（flow=code）");
        }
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

    // ---------------- 授权码流 ----------------

    @Override
    public String authorizationUrl(String state, String codeChallenge, String redirectUri) {
        final StringBuilder url = new StringBuilder(authorizeEndpoint)
                .append(authorizeEndpoint.contains("?") ? '&' : '?')
                .append("client_id=").append(enc(clientId))
                .append("&response_type=code")
                .append("&redirect_uri=").append(enc(redirectUri == null || redirectUri.isBlank()
                        ? defaultRedirectUri : redirectUri))
                .append("&scope=").append(enc(scopes))
                .append("&state=").append(enc(state));
        // 机密客户端（有 client_secret）不额外用 PKCE；公开客户端才带，避免服务端不认
        if (clientSecret.isEmpty() && codeChallenge != null && !codeChallenge.isBlank()) {
            url.append("&code_challenge=").append(enc(codeChallenge))
                    .append("&code_challenge_method=S256");
        }
        return url.toString();
    }

    @Override
    public UUID verifyAuthorizationCode(String code, String codeVerifier, String redirectUri)
            throws VerificationException {
        if (!available()) {
            throw new VerificationException("服务器还没有配置 LittleSkin OAuth 应用（client_id 为空）");
        }
        final String target = redirectUri == null || redirectUri.isBlank() ? defaultRedirectUri : redirectUri;
        final StringBuilder body = new StringBuilder("grant_type=authorization_code")
                .append("&code=").append(enc(code))
                .append("&redirect_uri=").append(enc(target))
                .append("&client_id=").append(enc(clientId));
        if (!clientSecret.isEmpty()) {
            body.append("&client_secret=").append(enc(clientSecret));
        } else if (codeVerifier != null && !codeVerifier.isBlank()) {
            body.append("&code_verifier=").append(enc(codeVerifier));
        }
        final JsonObject token = send(tokenEndpoint, body.toString(), "用授权码换令牌");
        final UUID uuid = uuidFromToken(token, discovery());
        if (uuid == null) {
            throw new VerificationException("登录成功了，但令牌里没有角色信息（缺少 selectedProfile）");
        }
        return uuid;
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
            try {
                claims = JwtVerifier.verify(jwks, idToken, d.issuer(), clientId);
            } catch (VerificationException e) {
                // 授权码流的令牌由 littleskin.cn 签发，issuer 可能与 open.* 的发现文档不一致；
                // 验签不过就退到 userinfo（同样走 TLS 直连官方端点），不因此判定登录失败
                CaihongPortal.LOGGER.warn("LittleSkin ID 令牌校验未通过，改用 userinfo：{}", e.getMessage());
                claims = null;
            }
            if (claims == null || claims.size() == 0) {
                return uuidFromUserinfo(token, d);
            }
            final UUID selected = profileUuid(claims.get("selectedProfile"));
            if (selected != null) {
                return selected;
            }
            final UUID single = singleAvailableProfile(claims.get("availableProfiles"));
            if (single != null) {
                return single;
            }
        }
        return uuidFromUserinfo(token, d);
    }

    private UUID uuidFromUserinfo(JsonObject token, Discovery d) throws VerificationException {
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
        if (tokenEndpoint.isEmpty()) {
            throw new VerificationException("认证服务器没有提供令牌端点，无法使用这种方式");
        }
        // 授权码流不依赖设备端点：LittleSkin 的 open.* 发现文档本身就没有 authorization_endpoint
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