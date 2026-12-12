package com.caihongcity.assets.manifest;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.CaihongAssets;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * 拉取清单（只是清单，不含资源本体）。启动时后台跑一次，界面也可以手动重拉。
 *
 * <p>配了公钥就一定要验签：先拉 {@code <manifest_url>.sig}，再按清单**原始字节**验，
 * 验不过整份拒绝——宁可没有清单，也不要一份来路不明的清单。</p>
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
        final byte[] raw = get(url, config, "application/json");
        final String publicKey = config.publicKey();

        if (publicKey != null && !publicKey.isBlank()) {
            final String sigUrl = url + (url.endsWith("/") ? "manifest.sig" : ".sig");
            final String signature = new String(get(sigUrl, config, "text/plain"), StandardCharsets.UTF_8);
            if (!Signing.verify(raw, signature, publicKey)) {
                throw new IllegalStateException("清单签名校验失败，拒绝使用（公钥 " + Signing.shortKey(publicKey) + "）");
            }
            CaihongAssets.LOGGER.info("清单签名校验通过（公钥 {}）", Signing.shortKey(publicKey));
        }

        return Manifest.parse(new String(raw, StandardCharsets.UTF_8), url);
    }

    private static byte[] get(String url, AssetsConfig config, String accept) throws Exception {
        final HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(config.timeoutSeconds() * 1000);
        conn.setReadTimeout(config.timeoutSeconds() * 1000);
        conn.setRequestProperty("User-Agent", "CaihongCity-Assets/" + CaihongAssets.VERSION);
        conn.setRequestProperty("Accept", accept);
        try {
            final int code = conn.getResponseCode();
            if (code != 200) {
                throw new IllegalStateException("请求失败：HTTP " + code + "（" + url + "）");
            }
            try (InputStream in = conn.getInputStream()) {
                return in.readAllBytes();
            }
        } finally {
            conn.disconnect();
        }
    }
}