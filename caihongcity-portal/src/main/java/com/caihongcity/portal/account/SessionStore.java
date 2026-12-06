package com.caihongcity.portal.account;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 网页登录会话：token → 账号，内存保存；改密会吊销该账号全部会话。 */
public final class SessionStore {

    public record Session(String token, UUID uuid, String name, long expiresAt) {
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final int days;

    public SessionStore(int days) {
        this.days = days;
    }

    public Session create(UUID uuid, String name) {
        final byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        final String token = HexFormat.of().formatHex(bytes);
        sessions.put(token, new Session(token, uuid, name, System.currentTimeMillis() + days * 86_400_000L));
        return sessions.get(token);
    }

    public Session get(String token) {
        if (token == null) {
            return null;
        }
        final Session s = sessions.get(token);
        if (s == null) {
            return null;
        }
        if (s.expiresAt() < System.currentTimeMillis()) {
            sessions.remove(token);
            return null;
        }
        return s;
    }

    public void revoke(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }

    public void revokeAll(UUID uuid) {
        sessions.entrySet().removeIf(e -> e.getValue().uuid().equals(uuid));
    }
}
