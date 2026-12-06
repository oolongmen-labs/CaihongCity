package com.caihongcity.portal.auth;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 微软正版登录（OAuth 授权码 + PKCE + Web 回调）。
 *
 * <p>门户作为机密 Web 客户端：client id + client secret + 公网 HTTPS 回调。
 * 只拿一次性的 Microsoft token，再走 Xbox Live → XSTS → Minecraft，
 * 最后用 Minecraft 档案 UUID 与游戏角色 UUID 比对；token 不落库、不打日志。</p>
 */
public final class MicrosoftProvider implements BrowserVerificationProvider {

    private static final Gson GSON = new Gson();
    private static final String SCOPE = "XboxLive.signin offline_access";
    private static final String XBL_USER = "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS = "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MC_LOGIN = "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String MC_PROFILE = "https://api.minecraftservices.com/minecraft/profile";

    private final String clientId;
    private final String clientSecret;
    private final String tenant;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public MicrosoftProvider(String clientId, String clientSecret, String tenant) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        final String t = tenant == null || tenant.isBlank() ? "consumers" : tenant.trim();
        this.tenant = t.matches("[A-Za-z0-9.-]+") ? t : "consumers";
    }

    @Override
    public String id() {
        return "microsoft";
    }

    @Override
    public String title() {
        return "Microsoft";
    }

    @Override
    public boolean available() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }

    @Override
    public boolean browserFlow() {
        return true;
    }

    @Override
    public String authorizationUrl(String state, String codeChallenge, String redirectUri) {
        final String base = "https://login.microsoftonline.com/" + tenant + "/oauth2/v2.0/authorize";
        return base + "?client_id=" + enc(clientId)
                + "&response_type=code"
                + "&redirect_uri=" + enc(redirectUri)
                + "&response_mode=query"
                + "&scope=" + enc(SCOPE)
                + "&state=" + enc(state)
                + "&code_challenge=" + enc(codeChallenge)
                + "&code_challenge_method=S256"
                + "&prompt=select_account";
    }

    @Override
    public UUID verifyAuthorizationCode(String code, String codeVerifier, String redirectUri) throws VerificationException {
        final String accessToken = exchangeCode(code, codeVerifier, redirectUri);
        final String xblToken;
        final String uhs;
        try {
            final JsonObject xbl = postJson(XBL_USER, xblBody(accessToken), null);
            xblToken = required(xbl, "Token");
            final JsonObject claims = xbl.getAsJsonObject("DisplayClaims");
            uhs = claims.getAsJsonArray("xui").get(0).getAsJsonObject().get("uhs").getAsString();
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            throw new VerificationException("Xbox Live 登录失败，请稍后重试", e);
        }

        final String xstsToken;
        try {
            final JsonObject xsts = postJson(XSTS, xstsBody(xblToken), null);
            xstsToken = required(xsts, "Token");
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            throw new VerificationException("Xbox 授权失败，请稍后重试", e);
        }

        final String minecraftToken;
        try {
            final JsonObject body = new JsonObject();
            body.addProperty("identityToken", "XBL3.0 x=" + uhs + ";" + xstsToken);
            minecraftToken = required(postJson(MC_LOGIN, body, null), "access_token");
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            throw new VerificationException("Minecraft 登录失败，请稍后重试", e);
        }

        final JsonObject profile = getJson(MC_PROFILE, minecraftToken);
        if (!profile.has("id") || profile.get("id").isJsonNull()) {
            throw new VerificationException("该微软账号没有 Minecraft Java 版档案");
        }
        try {
            return undashed(profile.get("id").getAsString());
        } catch (Exception e) {
            throw new VerificationException("Minecraft 返回的档案 UUID 无法识别", e);
        }
    }

    private String exchangeCode(String code, String codeVerifier, String redirectUri) throws VerificationException {
        final Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret);
        form.put("code", code);
        form.put("grant_type", "authorization_code");
        form.put("redirect_uri", redirectUri);
        form.put("code_verifier", codeVerifier);
        form.put("scope", SCOPE);
        final JsonObject json = postForm("https://login.microsoftonline.com/" + tenant + "/oauth2/v2.0/token", form);
        if (!json.has("access_token") || json.get("access_token").isJsonNull()) {
            throw new VerificationException("微软登录没有返回访问令牌，请重试");
        }
        return json.get("access_token").getAsString();
    }

    private JsonObject xblBody(String accessToken) {
        final JsonObject props = new JsonObject();
        props.addProperty("AuthMethod", "RPS");
        props.addProperty("SiteName", "user.auth.xboxlive.com");
        props.addProperty("RpsTicket", "d=" + accessToken);
        final JsonObject body = new JsonObject();
        body.add("Properties", props);
        body.addProperty("RelyingParty", "http://auth.xboxlive.com");
        body.addProperty("TokenType", "JWT");
        return body;
    }

    private JsonObject xstsBody(String xblToken) {
        final JsonObject props = new JsonObject();
        props.addProperty("SandboxId", "RETAIL");
        final JsonArray tokens = new JsonArray();
        tokens.add(xblToken);
        props.add("UserTokens", tokens);
        final JsonObject body = new JsonObject();
        body.add("Properties", props);
        body.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        body.addProperty("TokenType", "JWT");
        return body;
    }

    private JsonObject postForm(String url, Map<String, String> form) throws VerificationException {
        final StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : form.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        }
        final HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(sb.toString(), StandardCharsets.UTF_8))
                .build();
        return send(request, false, null);
    }

    private JsonObject postJson(String url, JsonObject body, String bearer) throws VerificationException {
        final HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8));
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return send(builder.build(), url.contains("xsts.auth.xboxlive.com"), "Xbox 授权失败");
    }

    private JsonObject getJson(String url, String bearer) throws VerificationException {
        final HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + bearer)
                .GET()
                .build();
        return send(request, false, "读取 Minecraft 档案失败");
    }

    private JsonObject send(HttpRequest request, boolean xsts, String fallback) throws VerificationException {
        try {
            final HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonObject json = null;
            try {
                if (!response.body().isBlank()) {
                    json = JsonParser.parseString(response.body()).getAsJsonObject();
                }
            } catch (Exception ignored) {
                // 非 JSON 错误页
            }
            if (response.statusCode() >= 200 && response.statusCode() < 300 && json != null) {
                return json;
            }
            if (xsts && json != null && json.has("XErr")) {
                throw new VerificationException(xstsMessage(json.get("XErr").getAsLong()));
            }
            throw new VerificationException(friendlyError(response.statusCode(), json, fallback));
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            throw new VerificationException("连接微软服务器失败，请检查服务器网络后重试", e);
        }
    }

    private static String friendlyError(int status, JsonObject json, String fallback) {
        final String code = json != null && json.has("error") ? json.get("error").getAsString() : "";
        if ("invalid_grant".equals(code)) {
            return "微软授权已过期或被拒绝，请重新发起验证";
        }
        if ("invalid_client".equals(code)) {
            return "服务器的微软应用配置有误（client id / secret），请联系管理员";
        }
        if (code.contains("redirect")) {
            return "回调地址与 Azure 应用配置不一致，请联系管理员";
        }
        if (status == 404) {
            return "该微软账号没有 Minecraft Java 版，或档案尚未创建";
        }
        if (fallback != null) {
            return fallback + (code.isEmpty() ? "" : "（" + code + "）");
        }
        return "微软登录失败，请稍后重试";
    }

    private static String xstsMessage(long xerr) {
        if (xerr == 2148916233L) {
            return "该微软账号还没有 Xbox 档案，请先用官方启动器登录一次 Minecraft";
        }
        if (xerr == 2148916235L) {
            return "该账号所在地区不支持 Xbox Live";
        }
        if (xerr == 2148916238L) {
            return "未成年账号需要家长在 Microsoft 家庭组中批准";
        }
        if (xerr == 2148916237L) {
            return "该 Xbox 账号已被封禁，无法登录";
        }
        return "Xbox 授权失败（XErr " + xerr + "）";
    }

    private static String required(JsonObject json, String key) throws VerificationException {
        if (!json.has(key) || json.get(key).isJsonNull()) {
            throw new VerificationException("微软返回的数据缺少 " + key);
        }
        return json.get(key).getAsString();
    }

    private static UUID undashed(String raw) {
        final String hex = raw.replace("-", "");
        if (hex.length() != 32) {
            throw new IllegalArgumentException("Minecraft 档案 UUID 格式不对");
        }
        return UUID.fromString(hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16)
                + "-" + hex.substring(16, 20) + "-" + hex.substring(20));
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
