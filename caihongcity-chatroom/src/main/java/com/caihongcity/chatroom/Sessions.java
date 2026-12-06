package com.caihongcity.chatroom;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 网页登录会话：token → 玩家，内存保存，重启失效。 */
public final class Sessions {

    public record Session(UUID uuid, String name, long expiresAt) {
    }

    private final Map<String, Session> tokens = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final int days;

    public Sessions(int days) {
        this.days = days;
    }

    public String create(UUID uuid, String name) {
        final byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        final String token = HexFormat.of().formatHex(bytes);
        tokens.put(token, new Session(uuid, name, System.currentTimeMillis() + days * 86_400_000L));
        return token;
    }

    public Session get(String token) {
        if (token == null) {
            return null;
        }
        final Session session = tokens.get(token);
        if (session == null) {
            return null;
        }
        if (session.expiresAt() < System.currentTimeMillis()) {
            tokens.remove(token);
            return null;
        }
        return session;
    }

    public void revoke(String token) {
        if (token != null) {
            tokens.remove(token);
        }
    }
}
