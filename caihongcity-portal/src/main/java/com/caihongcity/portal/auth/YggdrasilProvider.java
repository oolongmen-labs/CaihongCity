package com.caihongcity.portal.auth;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/**
 * Yggdrasil 验证：向 api_root 的 {@code /authserver/authenticate} 提交账号密码，
 * 用返回的 {@code selectedProfile.id} 与游戏角色 UUID 比对。
 *
 * <p>LittleSkin 与 authlib-injector 都兼容这套接口。第三方密码只在本机内存里转发给
 * 认证服务器，不写日志、不落库。</p>
 */
public final class YggdrasilProvider implements PasswordVerificationProvider {

    private static final Gson GSON = new Gson();

    private final String apiRoot;
    private final String title;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public YggdrasilProvider(String apiRoot, String title) {
        this.apiRoot = apiRoot.endsWith("/") ? apiRoot.substring(0, apiRoot.length() - 1) : apiRoot;
        this.title = title;
    }

    @Override
    public String id() {
        return "yggdrasil";
    }

    @Override
    public String title() {
        return title;
    }

    @Override
    public boolean available() {
        return !apiRoot.isBlank();
    }

    @Override
    public UUID verify(String username, String password) throws VerificationException {
        final JsonObject body = new JsonObject();
        final JsonObject agent = new JsonObject();
        agent.addProperty("name", "Minecraft");
        agent.addProperty("version", 1);
        body.add("agent", agent);
        body.addProperty("username", username);
        body.addProperty("password", password);
        body.addProperty("requestUser", false);

        final HttpRequest request = HttpRequest.newBuilder(URI.create(apiRoot + "/authserver/authenticate"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
                .build();
        try {
            final HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            final JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            if (response.statusCode() != 200 || (json.has("error") && !json.get("error").isJsonNull())) {
                throw new VerificationException(errorText(json));
            }
            if (!json.has("selectedProfile") || json.get("selectedProfile").isJsonNull()) {
                throw new VerificationException("该账号下没有可用的角色");
            }
            final String raw = json.getAsJsonObject("selectedProfile").get("id").getAsString();
            return undashed(raw);
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            throw new VerificationException("连接验证服务器失败，请稍后重试", e);
        }
    }

    private static String errorText(JsonObject json) {
        if (json.has("errorMessage") && !json.get("errorMessage").isJsonNull()) {
            return json.get("errorMessage").getAsString();
        }
        if (json.has("error") && !json.get("error").isJsonNull()) {
            final String code = json.get("error").getAsString();
            return switch (code) {
                case "ForbiddenOperationException" -> "账号或密码错误";
                case "InvalidCredentialsException" -> "账号或密码错误";
                default -> "验证失败：" + code;
            };
        }
        return "验证失败，请检查账号密码";
    }

    private static UUID undashed(String raw) {
        final String hex = raw.replace("-", "");
        if (hex.length() != 32) {
            throw new IllegalArgumentException("返回的 UUID 格式不对");
        }
        return UUID.fromString(hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16)
                + "-" + hex.substring(16, 20) + "-" + hex.substring(20));
    }
}
