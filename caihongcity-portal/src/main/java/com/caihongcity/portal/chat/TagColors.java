package com.caihongcity.portal.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 网页上「在线 / 离线 / 游客」小标签的底色。
 *
 * <p>规则（服主口径）：</p>
 * <ul>
 *   <li><b>玩家</b>：取玩家头像各像素颜色的平均值；头像还没取到时先用一个由 UUID 推出的稳定颜色顶着，
 *       取到之后（同一进程内）新出现的消息就用平均值——颜色不会因为在线/离线而变。</li>
 *   <li><b>游客</b>：把来源 IPv4 的后三段当 RGB，各加 {@code 0x22}（钳到 255）：
 *       {@code 123.45.67.89 → 45/67/89 → 2D4359 + 222222 = 4F657B}。</li>
 * </ul>
 *
 * <p>头像走服务端取：浏览器里 {@code <img>} 画到 canvas 再读像素会被跨域污染，
 * 而服务端取一次就能缓存、对所有人一致，离线玩家的头像也照样算得出来。</p>
 */
public final class TagColors {

    /** 头像里完全透明的像素不参与平均（否则透明背景会整体拉暗）。 */
    private static final int ALPHA_FLOOR = 16;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
    private static final Set<String> MISSED = ConcurrentHashMap.newKeySet();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
        final Thread t = new Thread(r, "CaihongChatroom-Avatar");
        t.setDaemon(true);
        return t;
    });
    private static HttpClient client;
    private static volatile Path cacheFile;

    private TagColors() {
    }

    /** 读回上次算好的颜色（重启不用重新拉一遍头像）。 */
    public static void load(Path file) {
        cacheFile = file;
        try {
            if (!Files.exists(file)) {
                return;
            }
            final JsonObject o = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            for (String key : o.keySet()) {
                final String v = o.get(key).getAsString();
                if (v != null && v.length() == 6) {
                    CACHE.put(key, v.toUpperCase(Locale.ROOT));
                }
            }
        } catch (Exception e) {
            ChatroomModule.LOGGER.warn("头像底色缓存读不出来，当没有：{}", e.toString());
        }
    }

    /**
     * 玩家标签底色（{@code RRGGBB}，不带 #）。
     *
     * @param template 头像地址模板（含 {@code {uuid}}），空串表示没开头像 → 直接用 UUID 推出的颜色
     */
    public static String forPlayer(String uuid, String template) {
        if (uuid == null || uuid.isBlank()) {
            return "4A4E57";
        }
        final String key = uuid.toLowerCase(Locale.ROOT);
        final String hit = CACHE.get(key);
        if (hit != null) {
            return hit;
        }
        // 没算过就先去取；取到之前先用稳定色顶着（屏幕不会空着）
        fetchAsync(key, template);
        return fallback(key);
    }

    /**
     * 游客标签底色：IPv4 后三段各加 {@code 0x22}。
     *
     * <p>不是 IPv4（IPv6、回环、代理给不出地址）时退化成按地址做的稳定色，避免整页游客一个颜色。</p>
     */
    public static String forGuest(String ip) {
        final int[] rgb = ipv4Tail(ip);
        if (rgb == null) {
            return lighten(fallback("guest:" + (ip == null ? "?" : ip)));
        }
        return hex(clamp(rgb[0] + 0x22), clamp(rgb[1] + 0x22), clamp(rgb[2] + 0x22));
    }

    /** 亮度（0xRRGGBB 里三段的加权和），网页用它决定标签文字黑还是白；阈值 {@code 0x888888}。 */
    public static int luma(int r, int g, int b) {
        return (int) Math.round(0.299 * r + 0.587 * g + 0.114 * b);
    }

    // ---------------- 内部 ----------------

    private static int[] ipv4Tail(String ip) {
        if (ip == null) {
            return null;
        }
        String s = ip.trim();
        // 反代环境可能是 "1.2.3.4" 或 "1.2.3.4:5678"
        final int colon = s.indexOf(':');
        if (colon > 0 && s.indexOf(':') == s.lastIndexOf(':') && s.startsWith("1")) {
            s = s.substring(0, colon);
        }
        if (s.chars().filter(c -> c == '.').count() != 3 || s.indexOf(':') >= 0) {
            return null;
        }
        final String[] parts = s.split("\\.");
        if (parts.length != 4) {
            return null;
        }
        final int[] out = new int[3];
        try {
            for (int i = 0; i < 4; i++) {
                final int v = Integer.parseInt(parts[i]);
                if (v < 0 || v > 255) {
                    return null;
                }
                if (i > 0) {
                    out[i - 1] = v;
                }
            }
            return out;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 取头像算平均色；同一个 UUID 只飞一次。 */
    private static void fetchAsync(String uuid, String template) {
        if (template == null || template.isBlank() || MISSED.contains(uuid) || !PENDING.add(uuid)) {
            return;
        }
        POOL.submit(() -> {
            try {
                final String url = template.replace("{uuid}", uuid);
                final byte[] bytes = get(url);
                final BufferedImage img = bytes == null ? null : ImageIO.read(new ByteArrayInputStream(bytes));
                if (img == null) {
                    MISSED.add(uuid);
                    return;
                }
                final String hex = average(img);
                if (hex != null) {
                    CACHE.put(uuid, hex);
                    saveLater();
                } else {
                    MISSED.add(uuid);
                }
            } catch (Exception e) {
                MISSED.add(uuid);
                ChatroomModule.LOGGER.debug("取头像失败 {}：{}", uuid, e.toString());
            } finally {
                PENDING.remove(uuid);
            }
        });
    }

    private static byte[] get(String url) {
        try {
            if (client == null) {
                client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(6))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
            }
            final HttpResponse<byte[]> r = client.send(
                    HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode() / 100 != 2 || r.body() == null || r.body().length == 0) {
                return null;
            }
            return r.body();
        } catch (Exception e) {
            return null;
        }
    }

    /** 所有不透明像素的算术平均。 */
    private static String average(BufferedImage img) {
        long r = 0;
        long g = 0;
        long b = 0;
        long n = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                final int argb = img.getRGB(x, y);
                final int a = (argb >>> 24) & 0xFF;
                final boolean hasAlpha = img.getColorModel().hasAlpha();
                if (hasAlpha && a < ALPHA_FLOOR) {
                    continue;
                }
                r += (argb >> 16) & 0xFF;
                g += (argb >> 8) & 0xFF;
                b += argb & 0xFF;
                n++;
            }
        }
        if (n == 0) {
            return null;
        }
        return hex((int) (r / n), (int) (g / n), (int) (b / n));
    }

    /** 由 UUID 推出的稳定颜色：取摘要前三个字节压到 80–200，保证文字对比度不会太极端。 */
    private static String fallback(String key) {
        try {
            final MessageDigest md = MessageDigest.getInstance("MD5");
            final byte[] d = md.digest(key.getBytes(StandardCharsets.UTF_8));
            return hex(80 + (d[0] & 0x7F) % 121, 80 + (d[1] & 0x7F) % 121, 80 + (d[2] & 0x7F) % 121);
        } catch (Exception e) {
            return "4A4E57";
        }
    }

    private static String lighten(String hex) {
        final int v = Integer.parseInt(hex, 16);
        return hex(clamp(((v >> 16) & 0xFF) + 0x22),
                clamp(((v >> 8) & 0xFF) + 0x22),
                clamp((v & 0xFF) + 0x22));
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static String hex(int r, int g, int b) {
        return String.format("%02X%02X%02X", clamp(r), clamp(g), clamp(b));
    }

    /** 写盘串行化，避免同一次启动里几个线程同时重写。 */
    private static synchronized void saveLater() {
        final Path file = cacheFile;
        if (file == null) {
            return;
        }
        POOL.submit(() -> {
            try {
                final Map<String, String> snapshot = new HashMap<>(CACHE);
                Files.createDirectories(file.getParent());
                Files.writeString(file, GSON.toJson(snapshot), StandardCharsets.UTF_8);
            } catch (Exception e) {
                ChatroomModule.LOGGER.debug("头像底色缓存写不进去：{}", e.toString());
            }
        });
    }

    /** 给网页的十六进制（带 #）；空值回退中性灰。 */
    public static String css(String hex) {
        if (hex == null || hex.length() != 6) {
            return "#4A4E57";
        }
        return "#" + hex;
    }

    /** 供自测：直接从字节算平均色。 */
    static String averageOf(InputStream in) throws Exception {
        final BufferedImage img = ImageIO.read(in);
        return img == null ? null : average(img);
    }
}
