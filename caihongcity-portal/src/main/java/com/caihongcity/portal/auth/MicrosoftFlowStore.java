package com.caihongcity.portal.auth;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 微软 OAuth 的一次性 state：绑定待验证记录、PKCE verifier 与回调地址，10 分钟过期。
 */
public final class MicrosoftFlowStore {

    public record Flow(String state, String pendingToken, String verifier, String challenge,
                       String redirectUri, long expiresAt) {
    }

    private static final long TTL_MILLIS = 10 * 60_000L;
    private final Map<String, Flow> flows = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public Flow create(String pendingToken, String redirectUri) {
        purge();
        final byte[] stateBytes = new byte[24];
        random.nextBytes(stateBytes);
        final String state = HexFormat.of().formatHex(stateBytes);

        final byte[] verifierBytes = new byte[32];
        random.nextBytes(verifierBytes);
        final String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(verifierBytes);
        final String challenge = challenge(verifier);

        final Flow flow = new Flow(state, pendingToken, verifier, challenge, redirectUri,
                System.currentTimeMillis() + TTL_MILLIS);
        flows.put(state, flow);
        return flow;
    }

    /** 一次性消费；state 不存在/过期/重复使用都返回 null。 */
    public Flow consume(String state) {
        if (state == null) {
            return null;
        }
        final Flow flow = flows.remove(state);
        if (flow == null || flow.expiresAt() < System.currentTimeMillis()) {
            return null;
        }
        return flow;
    }

    public static String challenge(String verifier) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private void purge() {
        final long now = System.currentTimeMillis();
        flows.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
    }
}
