package com.caihongcity.portal.auth;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 设备码流的会话：一个待验证链接（{@code /account create} 生成的那条）对应一个设备码。
 *
 * <p>玩家在浏览器里看到的 {@code user_code} 与服主端轮询用的 {@code device_code} 都放在这里，
 * 只存内存，不落盘；链接本身过期（{@code pending_minutes}）或验证完成后就不再使用。</p>
 */
public final class DeviceFlowStore {

    /** 一条设备码会话。{@code expiresAt} 是设备码自身的过期时间（LittleSkin 默认 300 秒）。 */
    public record Flow(String pendingToken, String deviceCode, String userCode,
                       String verificationUri, String verificationUriComplete,
                       long expiresAt, int intervalSeconds) {
    }

    private final Map<String, Flow> flows = new ConcurrentHashMap<>();

    public void put(Flow flow) {
        flows.put(flow.pendingToken(), flow);
    }

    public Flow get(String pendingToken) {
        return flows.get(pendingToken);
    }

    public void remove(String pendingToken) {
        flows.remove(pendingToken);
    }
}