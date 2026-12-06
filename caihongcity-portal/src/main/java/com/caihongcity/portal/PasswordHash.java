package com.caihongcity.portal.account;

import com.google.gson.JsonObject;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * PBKDF2-HMAC-SHA256 密码哈希。参数写进记录，后续可以无痛提高迭代次数。
 */
public final class PasswordHash {

    public static final String ALGO = "pbkdf2-sha256";
    public static final int ITERATIONS = 210_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Record(String algo, int iterations, String salt, String hash) {
        public JsonObject toJson() {
            final JsonObject o = new JsonObject();
            o.addProperty("algo", algo);
            o.addProperty("iterations", iterations);
            o.addProperty("salt", salt);
            o.addProperty("hash", hash);
            return o;
        }

        public static Record fromJson(JsonObject o) {
            return new Record(
                    o.has("algo") ? o.get("algo").getAsString() : ALGO,
                    o.has("iterations") ? o.get("iterations").getAsInt() : ITERATIONS,
                    o.get("salt").getAsString(),
                    o.get("hash").getAsString());
        }
    }

    private PasswordHash() {
    }

    public static Record create(String password) {
        final byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        final byte[] hash = derive(password, salt, ITERATIONS);
        return new Record(ALGO, ITERATIONS, Base64.getEncoder().encodeToString(salt),
                Base64.getEncoder().encodeToString(hash));
    }

    public static boolean verify(String password, Record record) {
        if (record == null) {
            return false;
        }
        try {
            final byte[] salt = Base64.getDecoder().decode(record.salt());
            final byte[] expected = Base64.getDecoder().decode(record.hash());
            final byte[] actual = derive(password, salt, record.iterations());
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        try {
            final PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("密码哈希不可用", e);
        }
    }
}
