package com.caihongcity.transit.tool;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 绑定工作台的 HTTP 骨架。
 *
 * <p>安全边界：默认只监听 {@code 127.0.0.1}；一次性 token 打印在控制台，30 分钟过期。
 * 端口被占用时顺延（最多 +10），不劫持别人的端口。</p>
 */
public final class Workbench {

    public record Endpoint(String url, String token, int port) {
    }

    private static final long TOKEN_TTL_MILLIS = 30L * 60L * 1000L;
    private static final int MAX_PORT_TRIES = 11;

    private static volatile Workbench current;

    private final ToolPaths paths;
    private final String token;
    private final AtomicLong expiresAt = new AtomicLong();
    private HttpServer server;
    private int port;

    private Workbench(ToolPaths paths, String token) {
        this.paths = paths;
        this.token = token;
    }

    public static Workbench current() {
        return current;
    }

    /** 起服务；已有一个在跑时先停掉旧的（避免端口被自己占着）。 */
    public static Endpoint start(ToolPaths paths, int preferredPort, boolean allowLan, PrintStream out) {
        stopCurrent();
        final String token = newToken();
        final Workbench workbench = new Workbench(paths, token);
        workbench.expiresAt.set(System.currentTimeMillis() + TOKEN_TTL_MILLIS);

        final String host = allowLan ? "0.0.0.0" : "127.0.0.1";
        Exception last = null;
        for (int i = 0; i < MAX_PORT_TRIES; i++) {
            final int candidate = preferredPort + i;
            if (candidate > 65535) {
                break;
            }
            try {
                final HttpServer server = HttpServer.create(
                        new InetSocketAddress(InetAddress.getByName(host), candidate), 0);
                workbench.attach(server, candidate);
                current = workbench;
                final String urlHost = allowLan ? "<本机局域网 IP>" : "127.0.0.1";
                out.println("工作台已启动：" + "http://" + urlHost + ":" + candidate + "/?token=" + token);
                out.println("  token 有效期 30 分钟，进程退出即失效");
                out.println("  状态接口  GET /api/state?token=" + token);
                out.println("  存活检查  GET /api/health?token=" + token);
                if (!allowLan) {
                    out.println("  只监听 127.0.0.1（如需局域网访问，把 config.json 的 tool.allow_lan 设为 true）");
                }
                return new Endpoint("http://" + urlHost + ":" + candidate + "/?token=" + token, token, candidate);
            } catch (Exception e) {
                last = e;
            }
        }
        out.println("工作台启动失败：端口 " + preferredPort + "–" + (preferredPort + MAX_PORT_TRIES - 1) + " 全部不可用");
        if (last != null) {
            out.println("  最后一个错误：" + last.getMessage());
        }
        return null;
    }

    private void attach(HttpServer httpServer, int chosenPort) {
        this.server = httpServer;
        this.port = chosenPort;
        httpServer.setExecutor(Executors.newFixedThreadPool(2, runnable -> {
            final Thread thread = new Thread(runnable, "caihong-workbench");
            thread.setDaemon(true);
            return thread;
        }));
        httpServer.createContext("/", this::handle);
        httpServer.start();
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (current == this) {
            current = null;
        }
    }

    public static void stopCurrent() {
        final Workbench running = current;
        if (running != null) {
            running.stop();
        }
    }

    private void handle(HttpExchange exchange) {
        try {
            final String path = exchange.getRequestURI().getPath();
            if (!path.startsWith("/api/")) {
                send(exchange, 200, "text/html; charset=utf-8", indexPage());
                return;
            }
            if (!authorized(exchange)) {
                sendJson(exchange, 403, Map.of("ok", false, "error", "token 无效或已过期，请回控制台重新获取"));
                return;
            }
            switch (path) {
                case "/api/health" -> sendJson(exchange, 200, Map.of("ok", true, "port", port));
                case "/api/state" -> sendJson(exchange, 200, state());
                case "/api/stop" -> {
                    sendJson(exchange, 200, Map.of("ok", true, "message", "已停止"));
                    new Thread(() -> {
                        try {
                            Thread.sleep(200);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                        }
                        stop();
                    }, "caihong-workbench-stop").start();
                }
                default -> sendJson(exchange, 404, Map.of("ok", false, "error", "未知接口 " + path));
            }
        } catch (Exception e) {
            try {
                sendJson(exchange, 500, Map.of("ok", false, "error", String.valueOf(e.getMessage())));
            } catch (Exception ignored) {
                // 客户端已断开
            }
        }
    }

    private boolean authorized(HttpExchange exchange) {
        if (System.currentTimeMillis() > expiresAt.get()) {
            return false;
        }
        final String header = exchange.getRequestHeaders().getFirst("X-Caihong-Token");
        if (token.equals(header)) {
            return true;
        }
        final String query = exchange.getRequestURI().getQuery();
        if (query != null) {
            for (String pair : query.split("&")) {
                final int eq = pair.indexOf('=');
                if (eq > 0 && "token".equals(pair.substring(0, eq)) && token.equals(pair.substring(eq + 1))) {
                    return true;
                }
            }
        }
        return false;
    }

    private Map<String, Object> state() {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("ok", true);
        root.put("port", port);
        root.put("gameDir", paths.gameDir().toString());
        root.put("expiresInSeconds", Math.max(0, (expiresAt.get() - System.currentTimeMillis()) / 1000));
        root.put("network", describeNetwork());
        root.put("bindings", describeBindings());
        root.put("config", describeConfig());
        return root;
    }

    private Map<String, Object> describeNetwork() {
        final Map<String, Object> info = new LinkedHashMap<>();
        if (!Io.exists(paths.networkFile())) {
            info.put("present", false);
            return info;
        }
        try {
            final Map<String, Object> network = Json.parseObject(Io.read(paths.networkFile()));
            final List<Object> stations = Json.list(network, "stations");
            final List<Object> edges = Json.list(network, "edges");
            info.put("present", true);
            info.put("id", Json.string(network, "id", ""));
            info.put("stations", stations == null ? 0 : stations.size());
            info.put("edges", edges == null ? 0 : edges.size());
            info.put("bounds", Json.map(network, "bounds"));
        } catch (RuntimeException e) {
            info.put("present", true);
            info.put("error", String.valueOf(e.getMessage()));
        }
        return info;
    }

    private Map<String, Object> describeBindings() {
        final Map<String, Object> info = new LinkedHashMap<>();
        if (!Io.exists(paths.bindingsFile())) {
            info.put("present", false);
            info.put("count", 0);
            return info;
        }
        try {
            final Bindings bindings = Bindings.load(paths.bindingsFile());
            final List<Object> issues = new ArrayList<>();
            for (Bindings.Issue issue : bindings.validate(null)) {
                issues.add(issue.severity() + ":" + issue.code() + ":" + issue.message());
            }
            info.put("present", true);
            info.put("count", bindings.size());
            info.put("issues", issues);
        } catch (RuntimeException e) {
            info.put("present", true);
            info.put("error", String.valueOf(e.getMessage()));
        }
        return info;
    }

    private Map<String, Object> describeConfig() {
        final ToolConfig config = ToolConfig.load(paths.configFile());
        final Map<String, Object> info = new LinkedHashMap<>();
        info.put("defaultPage", config.defaultPage());
        info.put("defaultStyle", config.rmpDefaultStyle());
        info.put("defaultFallback", config.rmpDefaultFallback());
        info.put("silentDowngrade", config.rmpSilentDowngrade());
        return info;
    }

    private String indexPage() {
        return """
                <!doctype html>
                <html lang="zh-CN"><head><meta charset="utf-8">
                <title>彩虹市：交通 · 绑定工作台</title>
                <style>
                  body{font:14px/1.6 system-ui,sans-serif;margin:0;padding:24px;background:#0f1115;color:#e6e8eb}
                  h1{font-size:18px;margin:0 0 4px} .dim{color:#8b93a1} code{background:#1b1f27;padding:1px 6px;border-radius:4px}
                  .card{background:#161a21;border:1px solid #232833;border-radius:10px;padding:16px;margin-top:16px;max-width:720px}
                </style></head><body>
                <h1>绑定工作台</h1>
                <div class="dim">服务端所有者专用。网页只读，全部写盘都经由这个本地程序。</div>
                <div class="card">
                  <div>当前状态：<b id="state">读取中…</b></div>
                  <div class="dim" style="margin-top:8px">
                    这个页面在 T3a 会变成完整的绑定界面（左侧线路图、右侧未绑定清单、整线批量）。
                    现在可以先看状态：<code>GET /api/state?token=…</code>
                  </div>
                </div>
                <script>
                  const token = new URLSearchParams(location.search).get('token') || '';
                  fetch('/api/state?token=' + encodeURIComponent(token))
                    .then(r => r.json())
                    .then(d => {
                      const n = d.network || {}, b = d.bindings || {};
                      document.getElementById('state').textContent =
                        (n.present ? n.stations + ' 站 / ' + n.edges + ' 线' : '尚未导入线路图') +
                        ' · ' + (b.count || 0) + ' 个已绑定 · 端口 ' + d.port;
                    })
                    .catch(e => document.getElementById('state').textContent = '读取失败：' + e);
                </script>
                </body></html>
                """;
    }

    private static void sendJson(HttpExchange exchange, int status, Map<String, Object> body) throws java.io.IOException {
        send(exchange, status, "application/json; charset=utf-8", Json.write(body));
    }

    private static void send(HttpExchange exchange, int status, String contentType, String body) throws java.io.IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String newToken() {
        final byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
