package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.ToolPaths;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;

/**
 * 独立模式的会话：{@code <expiry>.<HMAC-SHA256>} 的 cookie，密钥存本地文件。
 *
 * <p>不复刻 OPanel 的 JWT：这里只有一个使用方，无状态签名的收益为零；密钥本身仍与 OPanel 共用，
 * 所以“同一把密钥两边都能登”成立。</p>
 */
public final class Sessions {

    private static final long TTL_MILLIS = 24L * 60L * 60L * 1000L;
    public static final String COOKIE = "caihong_session";

    private final byte[] secret;

    private Sessions(byte[] secret) {
        this.secret = secret;
    }

    public static Sessions load(ToolPaths paths) {
        final Path file = paths.configDir().resolve("session.key");
        if (Io.exists(file)) {
            try {
                return new Sessions(Base64.getDecoder().decode(Io.read(file).trim()));
            } catch (RuntimeException ignored) {
                // 文件坏了就重建
            }
        }
        final byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        Io.write(file, Base64.getEncoder().encodeToString(secret));
        restrict(file);
        return new Sessions(secret);
    }

    private static void restrict(Path file) {
        try {
            Files.setPosixFilePermissions(file, Set.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (Exception ignored) {
            // 非 POSIX 文件系统
        }
    }

    public String issue() {
        final long expiry = System.currentTimeMillis() + TTL_MILLIS;
        return expiry + "." + sign(Long.toString(expiry));
    }

    public boolean valid(String token) {
        if (token == null) {
            return false;
        }
        final int dot = token.indexOf('.');
        if (dot <= 0) {
            return false;
        }
        final String expiry = token.substring(0, dot);
        final String signature = token.substring(dot + 1);
        try {
            if (Long.parseLong(expiry) < System.currentTimeMillis()) {
                return false;
            }
        } catch (NumberFormatException e) {
            return false;
        }
        return MessageDigest.isEqual(
                sign(expiry).getBytes(StandardCharsets.US_ASCII),
                signature.getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(String payload) {
        try {
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 不可用", e);
        }
    }
}
