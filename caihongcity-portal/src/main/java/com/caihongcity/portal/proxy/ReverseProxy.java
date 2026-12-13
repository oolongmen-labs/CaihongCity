package com.caihongcity.portal.proxy;

import com.caihongcity.portal.CaihongPortal;
import com.caihongcity.portal.web.HtmlInject;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把门户的一个前缀反向代理到后端（localhost 上的地图网页）。
 *
 * <p>支持：普通资源、分块流（SSE / 长连接）、HTML 里绝对路径改写、{@code Location} 与
 * {@code Set-Cookie} 的路径改写。**不支持 WebSocket**：命中 {@code Upgrade: websocket} 时返回
 * 501，页面里的地图会退回轮询式刷新。</p>
 */
public final class ReverseProxy {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private static final Set<String> HOP_BY_HOP = Set.of(
            "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
            "te", "trailer", "transfer-encoding", "upgrade", "host", "content-length", "accept-encoding");

    private static final Pattern ABSOLUTE_REF = Pattern.compile(
            "(?i)(href|src|action)=\"/(?!/)");

    private ReverseProxy() {
    }

    public static void handle(HttpExchange ex, ProxyTargets.Target target) throws IOException {
        final String path = ex.getRequestURI().getPath();
        final String rawPath = ex.getRequestURI().getRawPath() == null ? path : ex.getRequestURI().getRawPath();
        final String prefix = target.prefix();
        // /dynmap → /dynmap/，否则相对路径会算错
        if (path.equals(prefix.substring(0, prefix.length() - 1))) {
            ex.getResponseHeaders().set("Location", prefix);
            ex.sendResponseHeaders(302, -1);
            return;
        }

        final String upgrade = ex.getRequestHeaders().getFirst("Upgrade");
        if (upgrade != null && upgrade.toLowerCase().contains("websocket")) {
            final byte[] body = ("{\"ok\":false,\"error\":\"门户不代理 WebSocket；实时更新已降级为轮询，" +
                    "如需完整实时请直接访问 " + target.backend() + "\"}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            ex.sendResponseHeaders(501, body.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
            return;
        }

        final String rest = normalizePath(rawPath.substring(prefix.length()));
        final String query = ex.getRequestURI().getRawQuery() == null ? null : normalizePath(ex.getRequestURI().getRawQuery());
        final String targetUrl = target.backend() + "/" + rest + (query == null ? "" : "?" + query);

        final HttpRequest.Builder builder;
        try {
            builder = HttpRequest.newBuilder(URI.create(targetUrl)).timeout(Duration.ofSeconds(60));
        } catch (Exception e) {
            fail(ex, 502, "后端地址非法：" + targetUrl);
            return;
        }

        final HttpRequest.BodyPublisher publisher;
        final String method = ex.getRequestMethod().toUpperCase();
        if (method.equals("POST") || method.equals("PUT") || method.equals("PATCH")) {
            publisher = HttpRequest.BodyPublishers.ofByteArray(ex.getRequestBody().readAllBytes());
        } else {
            publisher = HttpRequest.BodyPublishers.noBody();
        }
        builder.method(method, publisher);

        for (Map.Entry<String, List<String>> header : ex.getRequestHeaders().entrySet()) {
            final String name = header.getKey();
            if (name == null || HOP_BY_HOP.contains(name.toLowerCase())) {
                continue;
            }
            for (String value : header.getValue()) {
                try {
                    builder.header(name, value);
                } catch (IllegalArgumentException ignored) {
                    // 受限头（如 Host）跳过
                }
            }
        }
        // 不要压缩，方便改写 HTML 里的路径
        builder.header("Accept-Encoding", "identity");
        builder.header("X-Forwarded-For", ex.getRemoteAddress().getAddress().getHostAddress());
        builder.header("X-Forwarded-Prefix", prefix.substring(0, prefix.length() - 1));

        final HttpResponse<InputStream> response;
        try {
            response = CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail(ex, 502, "请求被中断");
            return;
        } catch (Exception e) {
            CaihongPortal.LOGGER.debug("反代 {} 失败：{}", targetUrl, e.toString());
            fail(ex, 502, "后端未就绪或已停止：" + target.backend() + "（" + target.id() + "）");
            return;
        }

        final int status = response.statusCode();
        if (status >= 400) {
            // 地图页出问题时，先看这一行就知道是哪个请求被后端拒了
            CaihongPortal.LOGGER.warn("反代 {} {} → {}", method, targetUrl, status);
        }
        final String contentType = response.headers().firstValue("content-type").orElse("");
        final boolean html = contentType.toLowerCase().startsWith("text/html");
        final boolean encoded = response.headers().firstValue("content-encoding").isPresent();

        // 先拷响应头（跳过的在下面按需补）
        for (Map.Entry<String, List<String>> header : response.headers().map().entrySet()) {
            final String name = header.getKey();
            final String lower = name.toLowerCase();
            if (HOP_BY_HOP.contains(lower) || lower.startsWith(":")) {
                continue;
            }
            if (lower.equals("location") || lower.equals("set-cookie")) {
                continue;
            }
            ex.getResponseHeaders().put(name, header.getValue());
        }

        response.headers().firstValue("location").ifPresent(location -> {
            if (location.startsWith("/") && !location.startsWith("//")) {
                ex.getResponseHeaders().set("Location", prefix.substring(0, prefix.length() - 1) + location);
            } else {
                ex.getResponseHeaders().set("Location", location);
            }
        });
        response.headers().allValues("set-cookie").forEach(cookie -> {
            // 把后端根路径的 Cookie 收进前缀下，避免和门户自己的 Cookie 抢名字
            final String rewritten = cookie.replaceAll("(?i);\\s*Path=/(;|$)", "; Path=" + prefix + "$1");
            ex.getResponseHeaders().add("Set-Cookie", rewritten);
        });

        try (InputStream in = response.body()) {
            if (html && !encoded && status >= 200 && status < 300) {
                final String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                final byte[] body = rewriteHtml(text, prefix, target.id()).getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(status, body.length);
                try (OutputStream out = ex.getResponseBody()) {
                    out.write(body);
                }
                return;
            }
            // 流式转发：瓦片、JS、SSE、长轮询都走这里
            if (status == 204 || status == 304) {
                ex.sendResponseHeaders(status, -1);
                return;
            }
            ex.sendResponseHeaders(status, 0);
            try (OutputStream out = ex.getResponseBody()) {
                final byte[] buffer = new byte[16 * 1024];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    out.write(buffer, 0, n);
                    out.flush();
                }
            }
        } catch (IOException e) {
            // 客户端提前断开（关页面、切地图）属于正常现象
            CaihongPortal.LOGGER.debug("反代 {} 传输中断：{}", targetUrl, e.toString());
        }
    }

    /**
     * 注入 {@code <base>}，把 HTML 里的绝对路径引用改成带前缀的形式，
     * 再挂上地图页专用的 {@code /maps.css} 与 {@code cc-page-map cc-page-<地图>} 标识，
     * 这样服主改一份 CSS 就能把地图页也一起调了。
     */
    static String rewriteHtml(String html, String prefix, String pageId) {
        final String base = prefix.substring(0, prefix.length() - 1);
        // 先改绝对引用，再插 base；顺序反过来会把自己插进去的 /前缀/ 再改一遍
        String out = ABSOLUTE_REF.matcher(html).replaceAll("$1=\"" + base + "/");
        final Matcher head = Pattern.compile("(?i)<head[^>]*>").matcher(out);
        if (head.find()) {
            out = out.substring(0, head.end()) + "<base href=\"" + prefix + "\">" + out.substring(head.end());
        } else {
            out = "<base href=\"" + prefix + "\">" + out;
        }
        out = HtmlInject.addToHead(out, HtmlInject.styleTag(HtmlInject.MAP_CSS));
        return HtmlInject.addBodyClass(out, "cc-page cc-page-map cc-page-" + pageId);
    }

    /**
     * dynmap 前端用 JS 的 escape() 拼瓦片地址，中文世界名会变成 %u86CB 这种非法百分号编码；
     * com.sun 的 HttpServer 又要求路径是 ASCII。统一转成标准 UTF-8 百分号编码再转发。
     */
    static String normalizePath(String raw) {
        final StringBuilder sb = new StringBuilder(raw.length() + 16);
        for (int i = 0; i < raw.length(); ) {
            final char c = raw.charAt(i);
            if (c == '%' && i + 6 <= raw.length() && (raw.charAt(i + 1) == 'u' || raw.charAt(i + 1) == 'U')
                    && isHex(raw, i + 2, 4)) {
                sb.append(percentEncode(String.valueOf((char) Integer.parseInt(raw.substring(i + 2, i + 6), 16))));
                i += 6;
                continue;
            }
            if (c <= 0x20 || c > 0x7E) {
                sb.append(percentEncode(String.valueOf(c)));
            } else {
                sb.append(c);
            }
            i++;
        }
        return sb.toString();
    }

    private static boolean isHex(String s, int from, int len) {
        for (int i = from; i < from + len; i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    private static String percentEncode(String s) {
        final StringBuilder out = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            out.append('%').append(String.format("%02X", b));
        }
        return out.toString();
    }

    private static void fail(HttpExchange ex, int status, String message) throws IOException {
        final byte[] body = ("<!doctype html><meta charset=\"utf-8\"><title>后端不可用</title>" +
                "<body style=\"font:16px/1.7 system-ui;padding:40px;background:#111;color:#ddd\">" +
                "<h2>地图暂时打不开</h2><p>" + escape(message) + "</p>" +
                "<p style=\"color:#888\">确认对应模组已正常启动、端口未被占用。</p></body>")
                .getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(body);
        }
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}