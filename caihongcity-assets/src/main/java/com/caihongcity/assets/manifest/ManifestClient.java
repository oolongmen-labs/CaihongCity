package com.caihongcity.assets.manifest;

import com.caihongcity.assets.AssetsConfig;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * 拉取清单（只是清单，不含资源本体）。启动时后台跑一次，界面也可以手动重拉。
 */
public final class ManifestClient {

    private ManifestClient() {
    }

    public static CompletableFuture<Manifest> fetchAsync(AssetsConfig config) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return fetch(config);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    public static Manifest fetch(AssetsConfig config) throws Exception {
        final String url = config.manifestUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalStateException("还没有配置清单地址（manifest_url）");
        }
        final HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(config.timeoutSeconds() * 1000);
        conn.setReadTimeout(config.timeoutSeconds() * 1000);
        conn.setRequestProperty("User-Agent", "CaihongCity-Assets/0.1.0");
        conn.setRequestProperty("Accept", "application/json");
        try {
            final int code = conn.getResponseCode();
            if (code != 200) {
                throw new IllegalStateException("清单请求失败：HTTP " + code);
            }
            try (InputStream in = conn.getInputStream()) {
                return Manifest.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), url);
            }
        } finally {
            conn.disconnect();
        }
    }
}