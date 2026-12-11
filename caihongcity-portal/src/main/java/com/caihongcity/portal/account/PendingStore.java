package com.caihongcity.portal.account;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 待验证的注册/改密请求：一次性的 token，默认 15 分钟过期，最多试 {@code maxAttempts} 次
 * （{@code config/caihongcity-portal/config.json} 的 {@code pending_minutes} / {@code pending_max_attempts}）。
 *
 * <p>只存内存：服务器重启后玩家重新执行命令即可。</p>
 */
public final class PendingStore {

    public enum Kind { CREATE, CHANGE }

    public record Pending(String token, Kind kind, UUID uuid, String name,
                          PasswordHash.Record password, long expiresAt, int attempts) {
    }

    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final int minutes;
    private final int maxAttempts;

    public PendingStore(int minutes) {
        this(minutes, 5);
    }

    public PendingStore(int minutes, int maxAttempts) {
        this.minutes = minutes;
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    public Pending create(Kind kind, UUID uuid, String name, PasswordHash.Record password) {
        purge();
        final byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        final String token = HexFormat.of().formatHex(bytes);
        pending.put(token, new Pending(token, kind, uuid, name, password,
                System.currentTimeMillis() + minutes * 60_000L, 0));
        return pending.get(token);
    }

    public Pending get(String token) {
        if (token == null) {
            return null;
        }
        final Pending p = pending.get(token);
        if (p == null) {
            return null;
        }
        if (p.expiresAt() < System.currentTimeMillis()) {
            pending.remove(token);
            return null;
        }
        return p;
    }

    public boolean hasActive(UUID uuid) {
        purge();
        return pending.values().stream().anyMatch(p -> p.uuid().equals(uuid));
    }

    public void complete(String token) {
        pending.remove(token);
    }

    /** 验证失败记一次，超过上限直接作废。 */
    public void fail(String token) {
        final Pending p = pending.get(token);
        if (p == null) {
            return;
        }
        if (p.attempts() + 1 >= maxAttempts) {
            pending.remove(token);
        } else {
            pending.put(token, new Pending(p.token(), p.kind(), p.uuid(), p.name(), p.password(),
                    p.expiresAt(), p.attempts() + 1));
        }
    }

    private void purge() {
        final long now = System.currentTimeMillis();
        pending.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
    }
}
