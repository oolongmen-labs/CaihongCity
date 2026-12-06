package com.caihongcity.chatroom;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 一次性绑定码：游戏内 {@code /caihongchat link} 生成，网页输入后换取会话。
 *
 * <p>只存在内存里，重启即全部失效；有效期默认 10 分钟，用过一次立即删除。</p>
 */
public final class LinkCodes {

    public record Target(UUID uuid, String name, long expiresAt) {
    }

    /** 去掉 0/O/1/I 等易混字符。 */
    private static final char[] ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int LENGTH = 6;

    private final Map<String, Target> codes = new ConcurrentHashMap<>();
    private final int minutes;

    public LinkCodes(int minutes) {
        this.minutes = minutes;
    }

    public String create(UUID uuid, String name) {
        purge();
        String code;
        do {
            code = randomCode();
        } while (codes.putIfAbsent(code, new Target(uuid, name, System.currentTimeMillis() + minutes * 60_000L)) != null);
        return code;
    }

    /** 校验并消费；无效/过期返回 null。 */
    public Target consume(String raw) {
        if (raw == null) {
            return null;
        }
        final String code = raw.trim().toUpperCase(Locale.ROOT);
        final Target target = codes.remove(code);
        if (target == null || target.expiresAt() < System.currentTimeMillis()) {
            return null;
        }
        return target;
    }

    public int minutes() {
        return minutes;
    }

    private void purge() {
        final long now = System.currentTimeMillis();
        codes.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
    }

    private static String randomCode() {
        final StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }
}
