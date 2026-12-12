package com.caihongcity.portal.auth;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PSSParameterSpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * 最小 JWT 校验：只用 JWKS 里的公钥验签，再检查 {@code iss} / {@code aud} / {@code exp}。
 *
 * <p>支持 RS256 / PS256 / ES256（LittleSkin 的 JWKS 就是这几类）。不解析 {@code jku}、
 * 不信任 token 自带的任何密钥来源——公钥只从发现文档给出的 {@code jwks_uri} 取。</p>
 */
public final class JwtVerifier {

    private static final long SKEW_SECONDS = 60;

    private JwtVerifier() {
    }

    /** 验签并返回 payload。任何一步不对都抛 {@link VerificationException}。 */
    public static JsonObject verify(JsonObject jwks, String jwt, String expectedIssuer, String expectedAudience)
            throws VerificationException {
        final String[] parts = jwt.split("\\.");
        if (parts.length != 3) {
            throw new VerificationException("ID 令牌格式不正确");
        }
        final JsonObject header = json(parts[0], "ID 令牌头");
        final JsonObject payload = json(parts[1], "ID 令牌内容");
        final byte[] signed = (parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII);
        final byte[] signature = Base64.getUrlDecoder().decode(pad(parts[2]));

        final String alg = optString(header, "alg", "");
        final String kid = optString(header, "kid", "");
        final JsonObject jwk = findKey(jwks, kid, alg);
        if (jwk == null) {
            throw new VerificationException("找不到 ID 令牌对应的签名公钥（kid=" + kid + "）");
        }
        if (!verifySignature(jwk, alg, signed, signature)) {
            throw new VerificationException("ID 令牌签名校验失败，拒绝使用");
        }

        final String iss = optString(payload, "iss", "");
        if (expectedIssuer != null && !expectedIssuer.isBlank() && !expectedIssuer.equals(iss)) {
            throw new VerificationException("ID 令牌的签发方不是预期的认证服务器");
        }
        if (expectedAudience != null && !expectedAudience.isBlank()) {
            final JsonElement aud = payload.get("aud");
            if (aud != null && !aud.isJsonNull()) {
                final boolean match = aud.isJsonArray()
                        ? containsString(aud.getAsJsonArray(), expectedAudience)
                        : expectedAudience.equals(aud.getAsString());
                if (!match) {
                    throw new VerificationException("ID 令牌不是发给本站的（aud 不匹配）");
                }
            }
        }
        final long now = System.currentTimeMillis() / 1000L;
        if (payload.has("exp") && payload.get("exp").isJsonPrimitive()) {
            final long exp = payload.get("exp").getAsLong();
            if (now > exp + SKEW_SECONDS) {
                throw new VerificationException("ID 令牌已过期");
            }
        }
        if (payload.has("nbf") && payload.get("nbf").isJsonPrimitive()) {
            final long nbf = payload.get("nbf").getAsLong();
            if (now + SKEW_SECONDS < nbf) {
                throw new VerificationException("ID 令牌还没到生效时间");
            }
        }
        return payload;
    }

    private static boolean containsString(JsonArray array, String value) {
        for (JsonElement element : array) {
            if (element.isJsonPrimitive() && value.equals(element.getAsString())) {
                return true;
            }
        }
        return false;
    }

    private static JsonObject findKey(JsonObject jwks, String kid, String alg) {
        if (jwks == null || !jwks.has("keys") || !jwks.get("keys").isJsonArray()) {
            return null;
        }
        JsonObject fallback = null;
        for (JsonElement element : jwks.getAsJsonArray("keys")) {
            if (!element.isJsonObject()) {
                continue;
            }
            final JsonObject key = element.getAsJsonObject();
            final String keyKid = optString(key, "kid", "");
            if (!kid.isEmpty() && kid.equals(keyKid)) {
                return key;
            }
            if (kid.isEmpty()) {
                final String use = optString(key, "use", "sig");
                final String kty = optString(key, "kty", "");
                if ("sig".equals(use) && matchesAlg(kty, alg)) {
                    if (fallback == null) {
                        fallback = key;
                    }
                }
            }
        }
        return fallback;
    }

    private static boolean matchesAlg(String kty, String alg) {
        if (alg.startsWith("RS") || alg.startsWith("PS")) {
            return "RSA".equals(kty);
        }
        if (alg.startsWith("ES")) {
            return "EC".equals(kty);
        }
        return false;
    }

    private static boolean verifySignature(JsonObject jwk, String alg, byte[] data, byte[] signature)
            throws VerificationException {
        try {
            final PublicKey key = publicKey(jwk);
            switch (alg) {
                case "RS256" -> {
                    final Signature s = Signature.getInstance("SHA256withRSA");
                    s.initVerify(key);
                    s.update(data);
                    return s.verify(signature);
                }
                case "PS256" -> {
                    final Signature s = Signature.getInstance("RSASSA-PSS");
                    s.setParameter(new PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, 32, 1));
                    s.initVerify(key);
                    s.update(data);
                    return s.verify(signature);
                }
                case "ES256" -> {
                    final Signature s = Signature.getInstance("SHA256withECDSA");
                    s.initVerify(key);
                    s.update(data);
                    return s.verify(joseToDer(signature));
                }
                default -> throw new VerificationException("不支持的签名算法：" + alg);
            }
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            throw new VerificationException("校验签名时出错：" + e.getMessage(), e);
        }
    }

    private static PublicKey publicKey(JsonObject jwk) throws Exception {
        final String kty = optString(jwk, "kty", "");
        if ("RSA".equals(kty)) {
            final BigInteger n = new BigInteger(1, Base64.getUrlDecoder().decode(pad(optString(jwk, "n", ""))));
            final BigInteger e = new BigInteger(1, Base64.getUrlDecoder().decode(pad(optString(jwk, "e", ""))));
            return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(n, e));
        }
        if ("EC".equals(kty)) {
            final String crv = optString(jwk, "crv", "P-256");
            if (!"P-256".equals(crv)) {
                throw new VerificationException("不支持的椭圆曲线：" + crv);
            }
            final BigInteger x = new BigInteger(1, Base64.getUrlDecoder().decode(pad(optString(jwk, "x", ""))));
            final BigInteger y = new BigInteger(1, Base64.getUrlDecoder().decode(pad(optString(jwk, "y", ""))));
            final AlgorithmParameters params = AlgorithmParameters.getInstance("EC");
            params.init(new ECGenParameterSpec("secp256r1"));
            final ECParameterSpec spec = params.getParameterSpec(ECParameterSpec.class);
            return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), spec));
        }
        throw new VerificationException("不支持的密钥类型：" + kty);
    }

    /** JOSE 的 ES256 签名是 r||s（各 32 字节），Java 要 DER。 */
    private static byte[] joseToDer(byte[] jose) {
        if (jose.length != 64) {
            return jose;
        }
        final byte[] r = Arrays.copyOfRange(jose, 0, 32);
        final byte[] s = Arrays.copyOfRange(jose, 32, 64);
        final byte[] rb = derInt(r);
        final byte[] sb = derInt(s);
        final int len = 2 + rb.length + 2 + sb.length;
        final byte[] out = new byte[2 + len];
        int i = 0;
        out[i++] = 0x30;
        out[i++] = (byte) len;
        out[i++] = 0x02;
        out[i++] = (byte) rb.length;
        System.arraycopy(rb, 0, out, i, rb.length);
        i += rb.length;
        out[i++] = 0x02;
        out[i++] = (byte) sb.length;
        System.arraycopy(sb, 0, out, i, sb.length);
        return out;
    }

    private static byte[] derInt(byte[] raw) {
        int start = 0;
        while (start < raw.length - 1 && raw[start] == 0) {
            start++;
        }
        final byte[] trimmed = Arrays.copyOfRange(raw, start, raw.length);
        if ((trimmed[0] & 0x80) != 0) {
            final byte[] out = new byte[trimmed.length + 1];
            System.arraycopy(trimmed, 0, out, 1, trimmed.length);
            return out;
        }
        return trimmed;
    }

    private static JsonObject json(String part, String what) throws VerificationException {
        try {
            return JsonParser.parseString(new String(Base64.getUrlDecoder().decode(pad(part)), StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (Exception e) {
            throw new VerificationException(what + "无法解析", e);
        }
    }

    /** base64url 去掉了 padding，这里补回来。 */
    private static String pad(String value) {
        final int mod = value.length() % 4;
        if (mod == 0) {
            return value;
        }
        return value + "=".repeat(4 - mod);
    }

    static String optString(JsonObject object, String key, String fallback) {
        if (object != null && object.has(key) && object.get(key).isJsonPrimitive()) {
            return object.get(key).getAsString();
        }
        return fallback;
    }
}