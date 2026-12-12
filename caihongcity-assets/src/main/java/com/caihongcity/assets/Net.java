package com.caihongcity.assets;

import java.net.InetSocketAddress;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;

/**
 * 统一的 HTTP 入口：超时、UA、可选代理都在这里配，避免每个调用点各写一遍。
 *
 * <p>{@code proxy_url} 留空＝走系统默认（Java 的 {@code http.proxyHost} 或直连）；
 * 填 {@code http://127.0.0.1:7890} 这类地址就用它。</p>
 */
public final class Net {

    private Net() {
    }

    public static HttpURLConnection open(String url, AssetsConfig config) throws Exception {
        final Proxy proxy = proxyOf(config.proxyUrl());
        final URL target = new URL(url);
        final HttpURLConnection conn = (HttpURLConnection) (proxy == null
                ? target.openConnection()
                : target.openConnection(proxy));
        conn.setConnectTimeout(config.timeoutSeconds() * 1000);
        conn.setReadTimeout(config.timeoutSeconds() * 1000);
        conn.setRequestProperty("User-Agent", "CaihongCity-Assets/" + CaihongAssets.VERSION);
        conn.setInstanceFollowRedirects(true);
        return conn;
    }

    private static Proxy proxyOf(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            final URI uri = URI.create(raw.contains("://") ? raw : "http://" + raw);
            final String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return null;
            }
            final int port = uri.getPort() > 0 ? uri.getPort() : 8080;
            return new Proxy(Proxy.Type.HTTP, new InetSocketAddress(host, port));
        } catch (Exception e) {
            CaihongAssets.LOGGER.warn("代理地址无法解析，改为直连：{}", raw);
            return null;
        }
    }
}