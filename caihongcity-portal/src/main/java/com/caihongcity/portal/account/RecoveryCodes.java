package com.caihongcity.portal.account;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * 恢复码：忘记口令、又进不了游戏时的第二把钥匙。
 *
 * <p>形态是 12 位 Crockford Base32（分组显示成 {@code K7QD-3M2F-9TPX}），约 60 bit。
 * 与 {@link CodeStore} 的 8 位登录码用同一套字母表与容错规则（O→0、I/L→1、U→V），
 * 但长度和用途不同，所以两套码不可能互相顶掉。</p>
 *
 * <p><strong>服务端只存 {@code HMAC-SHA256(码, 密钥)}，不存明文</strong>：恢复码是长期凭据，
 * 一旦 {@code accounts.json} 泄漏，明文就等于送人。HMAC 的密钥复用 {@code pairing.code_secret}
 * （域前缀 {@code recovery:} 做隔离），密钥不在同一个文件里。</p>
 *
 * <p>发放时机只有四个，都是「本人刚刚证明过身份」的场合：用登录码建号、用登录码重设口令、
 * 用恢复码找回、管理员重置后。每次发放都会覆盖旧码，所以旧码立即失效。</p>
 */
public final class RecoveryCodes {

    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    public static final int LENGTH = 12;
    private static final String DOMAIN = "recovery:";
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryCodes() {
    }

    /** 生成一个新的恢复码（已分组，给人看、给人抄）。 */
    public static String generate() {
        final StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return format(sb.toString());
    }

    /** 抄写形态：每 4 位一组，{@code K7QD-3M2F-9TPX}。 */
    public static String format(String code) {
        final String c = normalize(code);
        if (c == null) {
            return code == null ? "" : code;
        }
        return c.substring(0, 4) + "-" + c.substring(4, 8) + "-" + c.substring(8, 12);
    }

    /** 容错解析：大小写、空格、横线都接受，O→0、I/L→1、U→V；长度不对返回 null。 */
    public static String normalize(String input) {
        if (input == null) {
            return null;
        }
        final StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < input.length(); i++) {
            char c = Character.toUpperCase(input.charAt(i));
            if (c == 'O') {
                c = '0';
            } else if (c == 'I' || c == 'L') {
                c = '1';
            } else if (c == 'U') {
                c = 'V';
            }
            if (ALPHABET.indexOf(c) >= 0) {
                sb.append(c);
            }
        }
        return sb.length() == LENGTH ? sb.toString() : null;
    }

    /** 落盘用的摘要；密钥为空时退回无密钥的 SHA-256（不推荐，但比存明文强）。 */
    public static String hash(String code, String secret) {
        final String normalized = normalize(code);
        if (normalized == null) {
            return "";
        }
        final byte[] payload = (DOMAIN + normalized).getBytes(StandardCharsets.UTF_8);
        try {
            if (secret != null && !secret.isEmpty()) {
                final Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
                return HexFormat.of().formatHex(mac.doFinal(payload));
            }
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
        } catch (Exception e) {
            throw new IllegalStateException("无法计算恢复码摘要", e);
        }
    }

    /** 常数时间比较，避免按字节比较泄漏前缀长度。 */
    public static boolean matches(String code, String storedHash, String secret) {
        if (storedHash == null || storedHash.isEmpty()) {
            return false;
        }
        final String candidate = hash(code, secret);
        if (candidate.isEmpty() || candidate.length() != storedHash.length()) {
            return false;
        }
        return MessageDigest.isEqual(candidate.getBytes(StandardCharsets.UTF_8),
                storedHash.getBytes(StandardCharsets.UTF_8));
    }
}
