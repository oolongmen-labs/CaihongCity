package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Json;
import com.caihongcity.transit.tool.ToolPaths;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 独立宿主：没有 OPanel 时，自己在 {@code config/opanel.json} 的 webServerPort 上提供服务。
 *
 * <p>密钥与 OPanel 共用（{@link OpanelConfig}），登录成功发一个 HttpOnly 会话 cookie。
 * 静态页与 API 都走同一套 {@link ToolRouter}，与 OPanel 扩展宿主行为一致。</p>
 */
public final class ToolServer {

    public record Endpoint(String url, int port) {
    }

    private static volatile ToolServer current;

    private final ToolService service;
    private final OpanelConfig config;
    private final Sessions sessions;
    private final ToolRouter router;
    private HttpServer server;
    private int port;

    /** 简单限速：每 IP 每分钟最多 5 次失败。 */
    private final Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();
    private final Map<String, Long> windowStart = new ConcurrentHashMap<>();

    private ToolServer(ToolPaths paths) {
        this.service = ToolService.of(paths);
        this.config = OpanelConfig.load(paths);
        this.sessions = Sessions.load(paths);
        this.router = new ToolRouter(service);
    }

    public static synchronized Endpoint start(ToolPaths paths, PrintStream out) {
        stopCurrent();
        final ToolServer instance = new ToolServer(paths);

        final String generated = instance.config.initializeKeyIfMissing();
        if (generated != null) {
            out.println("已生成 OPanel 兼容密钥，明文见：" + instance.config.keyFile());
            out.println("  首次登录后该文件会自动删除");
        }

        final int port = instance.config.port();
        final String host = instance.config.host();
        try {
            final HttpServer http = HttpServer.create(
                    new InetSocketAddress(InetAddress.getByName(host), port), 0);
            instance.attach(http, port);
            current = instance;
        } catch (Exception e) {
            out.println("线路图工具启动失败：无法监听 " + host + ":" + port + "（" + e.getMessage() + "）");
            out.println("  端口来自 config/opanel.json 的 webServerPort；改端口或先停掉占用它的程序");
            return null;
        }

        final String displayHost = "0.0.0.0".equals(host) ? "<本机 IP>" : host;
        out.println("线路图工具已启动：http://" + displayHost + ":" + port + "/");
        out.println("  密钥与 OPanel 共用（config/opanel.json）");
        if (instance.config.hasKey()) {
            out.println("  忘记密钥？删除 config/opanel.json 里的 accessKey 后重启即可重新生成");
        }
        return new Endpoint("http://" + displayHost + ":" + port + "/", port);
    }

    public static ToolServer current() {
        return current;
    }

    public static synchronized void stopCurrent() {
        final ToolServer running = current;
        if (running != null) {
            running.stop();
            current = null;
        }
    }

    private void attach(HttpServer http, int chosenPort) {
        this.server = http;
        this.port = chosenPort;
        http.setExecutor(Executors.newFixedThreadPool(4, runnable -> {
            final Thread thread = new Thread(runnable, "caihong-tool");
            thread.setDaemon(true);
            return thread;
        }));
        http.createContext("/", this::handle);
        http.start();
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    public int port() {
        return port;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            final String path = exchange.getRequestURI().getPath();
            if ("/login".equals(path)) {
                send(exchange, HttpResponse.html(page("login.html")));
                return;
            }
            if ("/".equals(path)) {
                if (!authorized(exchange)) {
                    send(exchange, HttpResponse.redirect("/login"));
                } else {
                    send(exchange, HttpResponse.html(page("index.html")));
                }
                return;
            }
            if (!path.startsWith("/api/tool")) {
                send(exchange, HttpResponse.json(404, "{\"ok\":false,\"error\":\"not found\"}"));
                return;
            }
            final String logical = path.substring("/api/tool".length());
            if ("POST /session".equals(exchange.getRequestMethod() + " " + logical)) {
                send(exchange, login(exchange));
                return;
            }
            if ("DELETE /session".equals(exchange.getRequestMethod() + " " + logical)) {
                send(exchange, logout());
                return;
            }
            if (!authorized(exchange)) {
                send(exchange, HttpResponse.json(401, "{\"ok\":false,\"error\":\"未登录\"}"));
                return;
            }
            if ("/revision".equals(logical)) {
                send(exchange, router.handle(toRequest(exchange, logical)));
                return;
            }
            send(exchange, router.handle(toRequest(exchange, logical)));
        } catch (RuntimeException e) {
            send(exchange, HttpResponse.json(500,
                    "{\"ok\":false,\"error\":" + Json.write(String.valueOf(e.getMessage())) + "}"));
        } finally {
            exchange.close();
        }
    }

    private HttpResponse login(HttpExchange exchange) throws IOException {
        final String ip = exchange.getRemoteAddress().getAddress().getHostAddress();
        if (tooManyFailures(ip)) {
            return HttpResponse.json(429, "{\"ok\":false,\"error\":\"尝试过于频繁，请稍后再试\"}");
        }
        final String body = new String(readAll(exchange.getRequestBody()), StandardCharsets.UTF_8);
        String key = "";
        try {
            key = Json.string(Json.parseObject(body), "key", "");
        } catch (RuntimeException ignored) {
            // 当空处理
        }
        if (!config.verify(key)) {
            recordFailure(ip);
            return HttpResponse.json(401, "{\"ok\":false,\"error\":\"密钥不正确\"}");
        }
        failures.remove(ip);
        windowStart.remove(ip);
        config.clearInitialKeyFile();
        return HttpResponse.json(200, "{\"ok\":true}")
                .header("Set-Cookie", Sessions.COOKIE + "=" + sessions.issue()
                        + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=86400");
    }

    private HttpResponse logout() {
        return HttpResponse.json(200, "{\"ok\":true}")
                .header("Set-Cookie", Sessions.COOKIE + "=; Path=/; HttpOnly; Max-Age=0");
    }

    private boolean authorized(HttpExchange exchange) {
        final String header = exchange.getRequestHeaders().getFirst("Cookie");
        if (header == null) {
            return false;
        }
        for (String part : header.split(";")) {
            final int eq = part.indexOf('=');
            if (eq > 0 && Sessions.COOKIE.equals(part.substring(0, eq).trim())) {
                return sessions.valid(part.substring(eq + 1).trim());
            }
        }
        return false;
    }

    private boolean tooManyFailures(String ip) {
        final Long start = windowStart.get(ip);
        final long now = System.currentTimeMillis();
        if (start == null || now - start > 60_000L) {
            windowStart.put(ip, now);
            failures.put(ip, new AtomicInteger());
            return false;
        }
        final AtomicInteger counter = failures.get(ip);
        return counter != null && counter.get() >= 5;
    }

    private void recordFailure(String ip) {
        windowStart.putIfAbsent(ip, System.currentTimeMillis());
        failures.computeIfAbsent(ip, key -> new AtomicInteger()).incrementAndGet();
    }

    private HttpRequest toRequest(HttpExchange exchange, String logical) throws IOException {
        final Map<String, String> query = new LinkedHashMap<>();
        final String raw = exchange.getRequestURI().getRawQuery();
        if (raw != null && !raw.isEmpty()) {
            for (String pair : raw.split("&")) {
                final int eq = pair.indexOf('=');
                if (eq > 0) {
                    query.put(decode(pair.substring(0, eq)), decode(pair.substring(eq + 1)));
                }
            }
        }
        final Map<String, String> headers = new LinkedHashMap<>();
        exchange.getRequestHeaders().forEach((name, values) -> {
            if (!values.isEmpty()) {
                headers.put(name, values.get(0));
            }
        });
        final byte[] body = readAll(exchange.getRequestBody());
        return new HttpRequest(exchange.getRequestMethod(), logical.isEmpty() ? "/" : logical,
                query, headers, body);
    }

    private void send(HttpExchange exchange, HttpResponse response) throws IOException {
        response.headers().forEach((name, value) -> exchange.getResponseHeaders().set(name, value));
        exchange.getResponseHeaders().set("Content-Type", response.contentType());
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        final byte[] body = response.body();
        exchange.sendResponseHeaders(response.status(), body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    private static String decode(String value) {
        return java.net.URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        return in.readAllBytes();
    }

    private static String page(String name) {
        try (InputStream in = ToolServer.class.getResourceAsStream("/caihongcity_transit/tool/" + name)) {
            if (in == null) {
                return "<!doctype html><meta charset=utf-8><p>缺少页面资源：" + name;
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "<!doctype html><meta charset=utf-8><p>读取页面失败：" + e.getMessage();
        }
    }
}
