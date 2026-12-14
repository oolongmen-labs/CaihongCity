package com.caihongcity.map.tool.web;

import com.caihongcity.map.tool.Json;
import com.caihongcity.map.tool.ToolConfig;
import com.caihongcity.map.tool.ToolPaths;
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
import java.util.concurrent.Executors;

/**
 * 独立宿主：线路图工具自己监听 {@code config/caihongcity-map/config.json} 的 {@code tool.port}
 * （默认 8899，绑 0.0.0.0），不再依赖 OPanel。
 *
 * <p>访问控制只有一层：客户端 IP 白名单（{@link ToolAccess}）。本机总是放行，其余地址需要管理员
 * 在游戏内 {@code /caihongmap tool allow} 授权，7 天过期。没有登录、没有密钥、没有会话 cookie。</p>
 */
public final class ToolServer {

    /** 监听地址固定 0.0.0.0，靠白名单拦，不提供监听范围开关。 */
    public static final String HOST = "0.0.0.0";

    public record Endpoint(String url, int port) {
    }

    private static volatile ToolServer current;

    private final ToolService service;
    private final ToolAccess access;
    private final ToolRouter router;
    private HttpServer server;
    private int port;

    private ToolServer(ToolPaths paths) {
        this.service = ToolService.of(paths);
        this.access = ToolAccess.load(paths);
        this.router = new ToolRouter(service);
    }

    public static synchronized Endpoint start(ToolPaths paths, PrintStream out) {
        stopCurrent();
        final ToolServer instance = new ToolServer(paths);
        final int pruned = instance.access.prune();
        if (pruned > 0) {
            out.println("已清理 " + pruned + " 条过期白名单");
        }

        final int port = ToolConfig.load(paths.configFile()).toolPort();
        try {
            final HttpServer http = HttpServer.create(
                    new InetSocketAddress(InetAddress.getByName(HOST), port), 0);
            instance.attach(http, port);
            current = instance;
        } catch (Exception e) {
            out.println("线路图工具启动失败：无法监听 " + HOST + ":" + port + "（" + e.getMessage() + "）");
            out.println("  端口来自 config/caihongcity-map/config.json 的 tool.port；改端口或先停掉占用它的程序");
            return null;
        }

        out.println("线路图工具已启动：http://<本机 IP>:" + port + "/（仅白名单 IP 可访问）");
        out.println("  本机直接打开即可；其他地址让管理员在游戏内执行 /caihongmap tool allow（有效期 7 天）");
        out.println("  白名单文件：" + instance.access.file());
        return new Endpoint("http://<本机 IP>:" + port + "/", port);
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
            final String ip = remoteIp(exchange);
            if (!access.allows(ip)) {
                if ("/".equals(path)) {
                    send(exchange, forbidden(ip));
                } else {
                    send(exchange, HttpResponse.json(403,
                            "{\"ok\":false,\"error\":\"此 IP 不在白名单内\"}"));
                }
                return;
            }
            if ("/".equals(path)) {
                send(exchange, HttpResponse.html(page("index.html")));
                return;
            }
            if (!path.startsWith("/api/tool")) {
                send(exchange, HttpResponse.json(404, "{\"ok\":false,\"error\":\"not found\"}"));
                return;
            }
            final String logical = path.substring("/api/tool".length());
            send(exchange, router.handle(toRequest(exchange, logical)));
        } catch (RuntimeException e) {
            send(exchange, HttpResponse.json(500,
                    "{\"ok\":false,\"error\":" + Json.write(String.valueOf(e.getMessage())) + "}"));
        } finally {
            exchange.close();
        }
    }

    /** 客户端地址；取不到（极端情况）按未授权处理。 */
    private static String remoteIp(HttpExchange exchange) {
        final InetAddress address = exchange.getRemoteAddress().getAddress();
        return address == null ? "" : address.getHostAddress();
    }

    private static HttpResponse forbidden(String ip) {
        final String html = """
                <!doctype html>
                <html lang="zh-CN"><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>彩虹市 · 未授权</title>
                <style>
                  body { margin:0; min-height:100vh; display:grid; place-items:center; background:#f5f6f8;
                         font:14px/1.7 system-ui, "Noto Sans SC", sans-serif; color:#1d2129; }
                  .box { max-width: 520px; padding: 28px 32px; background:#fff; border:1px solid #e5e7eb;
                         border-radius: 12px; }
                  h1 { margin:0 0 12px; font-size:17px; }
                  code { background:#f3f4f6; border-radius:4px; padding:1px 5px; font-size:12px; }
                  .ip { color:#6b7280; font-size:12px; margin-top:18px; }
                </style>
                <div class="box">
                  <h1>此地址没有访问权限</h1>
                  <p>线路图工具只对白名单内的 IP 开放，每条授权有效期 7 天。</p>
                  <p>请让管理员在游戏内用你自己的账号执行：<br><code>/caihongmap tool allow</code></p>
                  <p>命令会把执行者当前连接的 IP 加入白名单；在服务器本机打开的浏览器不需要授权。</p>
                  <p class="ip">你的地址：%s</p>
                </div>
                </html>
                """.formatted(ip);
        return HttpResponse.html(html).header("X-Frame-Options", "SAMEORIGIN");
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
        try (InputStream in = ToolServer.class.getResourceAsStream("/caihongcity_map/tool/" + name)) {
            if (in == null) {
                return "<!doctype html><meta charset=utf-8><p>缺少页面资源：" + name;
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "<!doctype html><meta charset=utf-8><p>读取页面失败：" + e.getMessage();
        }
    }
}