package com.caihongcity.portal.auth;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 设备码流的会话：一个待验证链接（{@code /account create} 生成的那条）对应一个设备码。
 *
 * <p>玩家在浏览器里看到的 {@code user_code} 与门户轮询用的 {@code device_code} 都放在这里，
 * 只存内存，不落盘。对象很小（一条几十字节的字符串 + 一个时间戳），几十个人同时验证也只有几 KB，
 * 真正要省的是<strong>请求数</strong>而不是内存：页面用长轮询，{@code /api/device/poll?wait=1}
 * 会在服务端等结果，最多 20 秒，所以浏览器每 20 秒才发一次请求。</p>
 *
 * <p>玩家中途关掉页面时不会有任何回调，所以这里带过期清理：{@link #purgeExpired()} 会在每次
 * {@link #put} 时顺手清掉过期的条目，{@link #get} 命中过期条目也会返回 {@code null}。</p>
 */
public final class DeviceFlowStore {

    /** 一条设备码会话。{@code expiresAt} 是设备码自身的过期时间（LittleSkin 默认 300 秒）。 */
    public static final class Flow {
        private final String pendingToken;
        private final String deviceCode;
        private final String userCode;
        private final String verificationUri;
        private final String verificationUriComplete;
        private final long expiresAt;
        private final int intervalSeconds;

        public Flow(String pendingToken, String deviceCode, String userCode, String verificationUri,
                    String verificationUriComplete, long expiresAt, int intervalSeconds) {
            this.pendingToken = pendingToken;
            this.deviceCode = deviceCode;
            this.userCode = userCode;
            this.verificationUri = verificationUri;
            this.verificationUriComplete = verificationUriComplete;
            this.expiresAt = expiresAt;
            this.intervalSeconds = intervalSeconds;
        }

        public String pendingToken() {
            return pendingToken;
        }

        public String deviceCode() {
            return deviceCode;
        }

        public String userCode() {
            return userCode;
        }

        public String verificationUri() {
            return verificationUri;
        }

        public String verificationUriComplete() {
            return verificationUriComplete;
        }

        public long expiresAt() {
            return expiresAt;
        }

        public int intervalSeconds() {
            return intervalSeconds;
        }

        public boolean expired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    private final Map<String, Flow> flows = new ConcurrentHashMap<>();

    public void put(Flow flow) {
        purgeExpired();
        flows.put(flow.pendingToken(), flow);
    }

    public Flow get(String pendingToken) {
        final Flow flow = flows.get(pendingToken);
        if (flow == null) {
            return null;
        }
        if (flow.expired()) {
            flows.remove(pendingToken);
            return null;
        }
        return flow;
    }

    public void remove(String pendingToken) {
        flows.remove(pendingToken);
    }

    /** 清掉过期的设备码，避免玩家关掉页面后条目一直留在内存里。 */
    public void purgeExpired() {
        flows.entrySet().removeIf(e -> e.getValue().expired());
    }

    public int size() {
        return flows.size();
    }
}