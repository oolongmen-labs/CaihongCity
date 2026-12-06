package com.caihongcity.chatroom;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 聊天室网页服务：JDK 自带 {@link HttpServer}，零外部依赖。
 *
 * <p>同源单页 + JSON API + SSE 推送。所有页面请求与 API 都带 {@code no-store}，
 * 消息一律以 JSON 下发、页面用 {@code textContent} 渲染，不拼 HTML。</p>
 */
public final class ChatWebServer {

    private static final String COOKIE = "cc_chat";

    private final ChatroomConfig config;
    private final ChatLog log;
    private final ChatBridge bridge;
    private final Sessions sessions;
    private final LinkCodes codes;
    private final Gson gson = new GsonBuilder().disableHtmlEscaping().create();
    private final Map<String, BlockingQueue<String>> clients = new ConcurrentHashMap<>();
    private final Map<String, Long> lastSendAt = new ConcurrentHashMap<>();
    private final byte[] page;
    private HttpServer server;
    private ExecutorService pool;
    private volatile boolean running;

    public ChatWebServer(ChatroomConfig config, ChatLog log, ChatBridge bridge, Sessions sessions, LinkCodes codes) {
        this.config = config;
        this.log = log;
        this.bridge = bridge;
        this.sessions = sessions;
        this.codes = codes;
        this.page = loadPage();
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        try {
            server = HttpServer.create(new InetSocketAddress(config.bind(), config.port()), 0);
        } catch (Exception e) {
            CaihongChatroom.LOGGER.error("聊天室端口 {} 启动失败：{}", config.port(), e.toString());
            return;
        }
        pool = Executors.newCachedThreadPool(r -> {
            final Thread t = new Thread(r, "caihong-chatroom-web");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(pool);
        server.createContext("/", this::index);
        server.createContext("/api/state", this::state);
        server.createContext("/api/messages", this::messages);
        server.createContext("/api/stream", this::stream);
        server.createContext("/api/link", this::link);
        server.createContext("/api/logout", this::logout);
        server.createContext("/api/send", this::send);
        log.onAppend(entry -> push(event(entry)));
        running = true;
        server.start();
        CaihongChatroom.LOGGER.info("聊天室网页已启动：http://{}:{}/", config.bind().equals("0.0.0.0") ? "localhost" : config.bind(), config.port());
    }

    public synchronized void stop() {
        running = false;
        if (server != null) {
            server.stop(1);
            server = null;
        }
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
        clients.clear();
    }

    public boolean running() {
        return running;
    }

    // ---------------- handlers ----------------

    private void index(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equals(ex.getRequestMethod()) || !(ex.getRequestURI().getPath().equals("/") || ex.getRequestURI().getPath().equals("/index.html"))) {
                text(ex, 404, "not found");
                return;
            }
            final Headers h = ex.getResponseHeaders();
            h.set("Content-Type", "text/html; charset=utf-8");
            h.set("Cache-Control", "no-store");
            security(h);
            ex.sendResponseHeaders(200, page.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(page);
            }
        } finally {
            ex.close();
        }
    }

    private void state(HttpExchange ex) throws IOException {
        try {
            final JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.addProperty("online", bridge.onlineCount());
            out.addProperty("latest", log.latestSeq());
            out.addProperty("maxLength", config.maxLength());
            out.addProperty("requireOnline", config.requireOnline());
            final Sessions.Session me = session(ex);
            if (me != null) {
                final JsonObject user = new JsonObject();
                user.addProperty("name", me.name());
                user.addProperty("uuid", me.uuid().toString());
                out.add("me", user);
            }
            json(ex, 200, out);
        } finally {
            ex.close();
        }
    }

    private void messages(HttpExchange ex) throws IOException {
        try {
            final long since = normalizeSince(since(ex));
            final JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.addProperty("latest", log.latestSeq());
            final com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
            for (ChatLog.Entry e : log.since(since)) {
                arr.add(jsonEntry(e));
            }
            out.add("items", arr);
            json(ex, 200, out);
        } finally {
            ex.close();
        }
    }

    private void stream(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) {
            ex.close();
            return;
        }
        final long since = normalizeSince(since(ex));
        final Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "text/event-stream; charset=utf-8");
        h.set("Cache-Control", "no-store");
        h.set("Connection", "keep-alive");
        security(h);
        ex.sendResponseHeaders(200, 0);
        final BlockingQueue<String> queue = new LinkedBlockingQueue<>(512);
        clients.put(queueId(queue), queue);
        try (OutputStream os = ex.getResponseBody()) {
            for (ChatLog.Entry e : log.since(since)) {
                write(os, event(e));
            }
            os.flush();
            while (running) {
                final String next = queue.poll(15, TimeUnit.SECONDS);
                write(os, next == null ? ": ping\n\n" : next);
                os.flush();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // 浏览器关页
        } finally {
            clients.remove(queueId(queue));
            ex.close();
        }
    }

    private void link(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equals(ex.getRequestMethod())) {
                json(ex, 405, error("只接受 POST"));
                return;
            }
            final JsonObject body = body(ex);
            final String code = body.has("code") ? body.get("code").getAsString() : "";
            final LinkCodes.Target target = codes.consume(code);
            if (target == null) {
                json(ex, 400, error("绑定码无效或已过期，回游戏里再执行一次 /caihongchat link"));
                return;
            }
            final String token = sessions.create(target.uuid(), target.name());
            ex.getResponseHeaders().set("Set-Cookie", COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + (config.sessionDays() * 86_400));
            final JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.addProperty("name", target.name());
            out.addProperty("uuid", target.uuid().toString());
            json(ex, 200, out);
        } finally {
            ex.close();
        }
    }

    private void logout(HttpExchange ex) throws IOException {
        try {
            sessions.revoke(cookie(ex));
            ex.getResponseHeaders().set("Set-Cookie", COOKIE + "=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0");
            json(ex, 200, ok());
        } finally {
            ex.close();
        }
    }

    private void send(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equals(ex.getRequestMethod())) {
                json(ex, 405, error("只接受 POST"));
                return;
            }
            final Sessions.Session me = session(ex);
            if (me == null) {
                json(ex, 401, error("请先用 /caihongchat link 的绑定码登录"));
                return;
            }
            final JsonObject body = body(ex);
            final String text = ChatBridge.clean(body.has("text") ? body.get("text").getAsString() : "");
            if (text.isEmpty()) {
                json(ex, 400, error("消息不能为空"));
                return;
            }
            if (text.length() > config.maxLength()) {
                json(ex, 400, error("消息太长（上限 " + config.maxLength() + " 字）"));
                return;
            }
            final String token = cookie(ex);
            final long now = System.currentTimeMillis();
            final long last = lastSendAt.getOrDefault(token, 0L);
            if (now - last < config.cooldownMs()) {
                json(ex, 429, error(String.format(java.util.Locale.ROOT, "发得太快了，稍等 %.1f 秒", (config.cooldownMs() - (now - last)) / 1000.0)));
                return;
            }
            try {
                final ChatLog.Entry entry = bridge.sendFromWeb(me.uuid(), me.name(), text);
                lastSendAt.put(token, now);
                final JsonObject out = ok();
                out.addProperty("seq", entry.seq());
                json(ex, 200, out);
            } catch (IllegalStateException e) {
                json(ex, 409, error(e.getMessage()));
            }
        } finally {
            ex.close();
        }
    }

    // ---------------- helpers ----------------

    private Sessions.Session session(HttpExchange ex) {
        return sessions.get(cookie(ex));
    }

    private String cookie(HttpExchange ex) {
        final String raw = ex.getRequestHeaders().getFirst("Cookie");
        if (raw == null) {
            return null;
        }
        for (String part : raw.split(";")) {
            final String p = part.trim();
            if (p.startsWith(COOKIE + "=")) {
                return p.substring(COOKIE.length() + 1);
            }
        }
        return null;
    }

    /** 服务器重启后序号归零，旧 since 会大于最新值：此时当作从头拉，避免客户端永远收不到。 */
    private long normalizeSince(long since) {
        return since > log.latestSeq() ? 0 : since;
    }

    private long since(HttpExchange ex) {
        final String q = ex.getRequestURI().getQuery();
        if (q == null) {
            return 0;
        }
        for (String part : q.split("&")) {
            if (part.startsWith("since=")) {
                try {
                    return Long.parseLong(part.substring(6));
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 0;
    }

    private JsonObject body(HttpExchange ex) throws IOException {
        final String raw;
        try (InputStream in = ex.getRequestBody()) {
            raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        return JsonParser.parseString(raw.isEmpty() ? "{}" : raw).getAsJsonObject();
    }

    private void push(String payload) {
        for (BlockingQueue<String> q : clients.values()) {
            q.offer(payload);
        }
    }

    private String event(ChatLog.Entry e) {
        return "data: " + gson.toJson(jsonEntry(e)) + "\n\n";
    }

    private JsonObject jsonEntry(ChatLog.Entry e) {
        final JsonObject o = new JsonObject();
        o.addProperty("seq", e.seq());
        o.addProperty("ts", e.ts());
        o.addProperty("kind", e.kind());
        o.addProperty("name", e.name());
        o.addProperty("uuid", e.uuid());
        o.addProperty("text", e.text());
        return o;
    }

    private void json(HttpExchange ex, int status, JsonObject body) throws IOException {
        final byte[] bytes = gson.toJson(body).getBytes(StandardCharsets.UTF_8);
        final Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "application/json; charset=utf-8");
        h.set("Cache-Control", "no-store");
        security(h);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void text(HttpExchange ex, int status, String body) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void security(Headers h) {
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "no-referrer");
    }

    private static JsonObject ok() {
        final JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        return o;
    }

    private static JsonObject error(String message) {
        final JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("error", message);
        return o;
    }

    private static String queueId(BlockingQueue<String> q) {
        return Integer.toHexString(System.identityHashCode(q));
    }

    private static void write(OutputStream os, String s) throws IOException {
        os.write(s.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] loadPage() {
        try (InputStream in = ChatWebServer.class.getResourceAsStream("/caihongcity_chatroom/web/index.html")) {
            if (in == null) {
                return "<h1>聊天室页面缺失</h1>".getBytes(StandardCharsets.UTF_8);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            return "<h1>聊天室页面读取失败</h1>".getBytes(StandardCharsets.UTF_8);
        }
    }

}
