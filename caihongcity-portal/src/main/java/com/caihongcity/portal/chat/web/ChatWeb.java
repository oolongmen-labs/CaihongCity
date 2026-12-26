package com.caihongcity.portal.chat.web;

import com.caihongcity.portal.chat.ChatroomModule;
import com.caihongcity.portal.chat.ChatService;
import com.caihongcity.portal.chat.ChatStore;
import com.caihongcity.portal.chat.ChatroomConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 聊天网页的 HTTP 处理。同一套代码跑两种宿主：
 *
 * <ul>
 *   <li>门户模式：挂在门户的 {@code /chat/} 下，身份来自门户会话；</li>
 *   <li>独立模式：自己监听 {@code standalone_port}，身份是网页里填的昵称。</li>
 * </ul>
 *
 * <p>两种模式都允许匿名访问；登录后才能发言，除非服主关掉 {@code require_login_to_read}
 * （此时匿名可以以「访客」身份发言，但只读模式一开就只有登录用户能发言）。</p>
 */
public final class ChatWeb {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String PAGE_RESOURCE = "caihongcity_chatroom/web/index.html";
    /** 未登录发言时的显示名，写入消息记录。 */
    static final String GUEST_NAME = "访客";

    /** 独立模式的昵称会话：token → 昵称。 */
    private final Map<String, String> nickSessions = new ConcurrentHashMap<>();

    private final String base;
    private final ChatService service;
    private final ChatroomConfig config;
    private final Function<HttpExchange, Viewer> viewerResolver;
    private final String mode;
    /** 头像地址模板（含 {@code {uuid}}），空串表示不显示头像。 */
    private final String avatarTemplate;
    /** 本模块自己的样式地址：门户模式下是 {@code /chat/custom.css}，独立模式是 {@code /custom.css}。 */
    private final String styleHref;
    /** 样式落盘位置：{@code config/caihongcity-chatroom/custom.css}，两种模式都是它。 */
    private final java.nio.file.Path customCssFile;

    /**
     * @param base           挂载前缀，门户模式为 {@code /chat}，独立模式为 {@code ""}
     * @param mode           {@code portal} 或 {@code standalone}
     * @param viewerResolver 从请求解析当前访问者
     */
    public ChatWeb(String base, String mode, ChatService service, ChatroomConfig config,
                   Function<HttpExchange, Viewer> viewerResolver, String avatarTemplate) {
        this.base = base;
        this.mode = mode;
        this.service = service;
        this.config = config;
        this.viewerResolver = viewerResolver;
        this.avatarTemplate = avatarTemplate == null ? "" : avatarTemplate.trim();
        // 聊天室是独立模组，样式也自己一份：不再和门户共用文件
        this.styleHref = (base == null ? "" : base) + "/custom.css";
        this.customCssFile = net.fabricmc.loader.api.FabricLoader.getInstance()
                .getConfigDir().resolve("caihongcity-chatroom").resolve("custom.css");
    }

    public void handle(HttpExchange exchange) throws IOException {
        final String path = exchange.getRequestURI().getPath();
        final String rest = path.length() >= base.length() ? path.substring(base.length()) : "";
        final Viewer viewer = viewerResolver.apply(exchange);
        try {
            if (rest.isEmpty() || rest.equals("/")) {
                page(exchange);
                return;
            }
            if (rest.equals("/api/state")) {
                state(exchange, viewer);
                return;
            }
            if (rest.equals("/api/messages")) {
                messages(exchange);
                return;
            }
            if (rest.equals("/api/stream")) {
                stream(exchange);
                return;
            }
            if (rest.equals("/api/send")) {
                send(exchange, viewer);
                return;
            }
            if (rest.equals("/custom.css")) {
                customCss(exchange);
                return;
            }
            if (rest.equals("/api/nick") || rest.equals("/api/logout")) {
                nick(exchange, rest);
                return;
            }
            text(exchange, 404, "not found");
        } catch (Exception e) {
            ChatroomModule.LOGGER.warn("聊天网页请求 {} 失败：{}", path, e.toString());
            try {
                json(exchange, 500, error("服务器内部错误"));
            } catch (Exception ignored) {
                // 响应可能已发出
            }
        } finally {
            exchange.close();
        }
    }

    // ---------------- 页面与接口 ----------------

    private void page(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            text(exchange, 405, "method not allowed");
            return;
        }
        final byte[] bytes = decorate(loadPage()).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Referrer-Policy", "same-origin");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /**
     * 把自定义样式挂上去，并给 {@code <body>} 打 {@code cc-page cc-page-chat} 标识，
     * 这样一份 {@code custom.css} 就能用页面前缀区分聊天室和门户其它页。
     */
    private String decorate(String html) {
        if (!styleHref.isEmpty() && !html.contains(styleHref)) {
            final int head = html.toLowerCase(java.util.Locale.ROOT).lastIndexOf("</head>");
            final String link = "<link rel=\"stylesheet\" href=\"" + styleHref + "\">";
            html = head >= 0 ? html.substring(0, head) + link + "\n" + html.substring(head) : link + "\n" + html;
        }
        final java.util.regex.Matcher body = java.util.regex.Pattern
                .compile("(?i)<body\\b([^>]*)>").matcher(html);
        if (body.find()) {
            final String attrs = body.group(1);
            final java.util.regex.Matcher cls = java.util.regex.Pattern
                    .compile("(?i)class\\s*=\\s*\"([^\"]*)\"").matcher(attrs);
            final String cls2 = "cc-page cc-page-chat";
            final String newAttrs = cls.find()
                    ? attrs.substring(0, cls.start(1)) + (cls.group(1).isBlank() ? cls2 : cls.group(1) + " " + cls2)
                    + attrs.substring(cls.end(1))
                    : attrs + " class=\"" + cls2 + "\"";
            html = html.substring(0, body.start()) + "<body" + newAttrs + ">" + html.substring(body.end());
        }
        return html;
    }

    /**
     * 本模块的 {@code /custom.css}（门户模式下是 {@code /chat/custom.css}）：读
     * {@code config/caihongcity-chatroom/custom.css}，每次请求重读；文件不在就先写一份内置模板出去。
     * 两种模式都是这一份，和门户的 custom.css 互不相干。
     */
    private void customCss(HttpExchange exchange) throws IOException {
        byte[] bytes = null;
        if (customCssFile != null) {
            try {
                if (java.nio.file.Files.isRegularFile(customCssFile)) {
                    bytes = java.nio.file.Files.readAllBytes(customCssFile);
                } else {
                    bytes = starterCss();
                    java.nio.file.Files.createDirectories(customCssFile.getParent());
                    java.nio.file.Files.write(customCssFile, bytes);
                    ChatroomModule.LOGGER.info("已生成自定义样式模板：{}", customCssFile);
                }
            } catch (Exception e) {
                ChatroomModule.LOGGER.warn("读取自定义样式 {} 失败：{}", customCssFile, e.toString());
            }
        }
        if (bytes == null) {
            bytes = starterCss();
        }
        exchange.getResponseHeaders().set("Content-Type", "text/css; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static byte[] starterCss() {
        try (InputStream in = ChatWeb.class.getClassLoader()
                .getResourceAsStream("caihongcity_chatroom/web/custom.css")) {
            if (in != null) {
                return in.readAllBytes();
            }
        } catch (IOException ignored) {
            // 资源缺失就当空样式
        }
        return "/* 自定义样式（模板缺失） */\n".getBytes(StandardCharsets.UTF_8);
    }

    private static volatile String cachedPage;

    private static String loadPage() {
        String page = cachedPage;
        if (page != null) {
            return page;
        }
        try (InputStream in = ChatWeb.class.getClassLoader().getResourceAsStream(PAGE_RESOURCE)) {
            if (in == null) {
                return "<!doctype html><meta charset=\"utf-8\"><p>聊天页面缺失：" + PAGE_RESOURCE + "</p>";
            }
            page = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            cachedPage = page;
            return page;
        } catch (IOException e) {
            return "<!doctype html><meta charset=\"utf-8\"><p>聊天页面读取失败：" + e + "</p>";
        }
    }

    private void state(HttpExchange exchange, Viewer viewer) throws IOException {
        final JsonObject out = ok();
        out.addProperty("mode", mode);
        out.addProperty("loggedIn", viewer.loggedIn());
        out.addProperty("canSpeak", canSpeak(viewer));
        out.addProperty("name", viewer.name() == null ? "" : viewer.name());
        out.addProperty("uuid", viewer.uuid() == null ? "" : viewer.uuid().toString());
        out.addProperty("loginUrl", viewer.loginUrl() == null ? "" : viewer.loginUrl());
        out.addProperty("online", service.onlineCount());
        out.addProperty("maxLength", config.maxLength());
        out.addProperty("cooldownMs", config.cooldownMs());
        out.addProperty("latest", service.latestSeq());
        out.addProperty("capacity", config.historySize());
        out.addProperty("nicknameMaxLength", config.nicknameMaxLength());
        out.addProperty("avatarUrl", avatarTemplate);
        out.addProperty("guestName", GUEST_NAME);
        json(exchange, 200, out);
    }

    private void messages(HttpExchange exchange) throws IOException {
        final long since = queryLong(exchange.getRequestURI(), "since", 0);
        final List<ChatStore.Entry> items = service.since(since);
        final JsonObject out = ok();
        out.addProperty("latest", service.latestSeq());
        final JsonArray arr = new JsonArray();
        for (ChatStore.Entry e : items) {
            arr.add(entryJson(e));
        }
        out.add("items", arr);
        json(exchange, 200, out);
    }

    private void send(HttpExchange exchange, Viewer viewer) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            json(exchange, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(exchange)) {
            json(exchange, 403, error("跨站请求被拒绝"));
            return;
        }
        final boolean guest = !viewer.loggedIn();
        if (guest && config.requireLoginToRead()) {
            json(exchange, 403, error(mode.equals("portal") ? "当前为只读模式，登录后才能发言" : "当前为只读模式，填写昵称后才能发言"));
            return;
        }
        final JsonObject body = body(exchange);
        final String text = body.has("text") ? body.get("text").getAsString() : "";
        final long replyTo = body.has("replyTo") && body.get("replyTo").isJsonPrimitive()
                ? Math.max(0L, body.get("replyTo").getAsLong()) : 0L;
        try {
            final ChatStore.Entry entry = guest
                    ? service.sendFromWeb(guestKey(exchange), GUEST_NAME, null, text, replyTo)
                    : service.sendFromWeb(viewer.key(), viewer.name(), viewer.uuid(), text, replyTo);
            final JsonObject out = ok();
            out.add("item", entryJson(entry));
            json(exchange, 200, out);
        } catch (IllegalStateException e) {
            json(exchange, 400, error(e.getMessage()));
        }
    }

    /** 匿名访客的限流键：按来源 IP，避免一个人刷屏拖累其他人。 */
    private static String guestKey(HttpExchange exchange) {
        try {
            return "guest:" + exchange.getRemoteAddress().getAddress().getHostAddress();
        } catch (Exception e) {
            return "guest:unknown";
        }
    }

    /** 只读模式下一律只有登录用户能发言；非只读模式允许匿名以「访客」发言。 */
    private boolean canSpeak(Viewer viewer) {
        return viewer.loggedIn() || !config.requireLoginToRead();
    }

    private void nick(HttpExchange exchange, String rest) throws IOException {
        if (!mode.equals("standalone")) {
            json(exchange, 404, error("not found"));
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            json(exchange, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(exchange)) {
            json(exchange, 403, error("跨站请求被拒绝"));
            return;
        }
        if (rest.equals("/api/logout")) {
            final String token = cookie(exchange, "cc_chat");
            if (token != null) {
                nickSessions.remove(token);
            }
            exchange.getResponseHeaders().add("Set-Cookie", "cc_chat=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax");
            json(exchange, 200, ok());
            return;
        }
        final JsonObject body = body(exchange);
        final String raw = body.has("name") ? body.get("name").getAsString() : "";
        final String name = ChatService.clean(raw);
        if (name.isEmpty() || name.length() > config.nicknameMaxLength()) {
            json(exchange, 400, error("昵称需为 1–" + config.nicknameMaxLength() + " 个字符"));
            return;
        }
        final String token = java.util.UUID.randomUUID().toString().replace("-", "")
                + Long.toHexString(System.nanoTime());
        nickSessions.put(token, name);
        final int maxAge = config.nicknameSessionDays() * 86_400;
        exchange.getResponseHeaders().add("Set-Cookie",
                "cc_chat=" + token + "; Path=/; Max-Age=" + maxAge + "; HttpOnly; SameSite=Lax");
        final JsonObject out = ok();
        out.addProperty("name", name);
        json(exchange, 200, out);
    }

    // ---------------- SSE ----------------

    private void stream(HttpExchange exchange) throws IOException {
        final long since = queryLong(exchange.getRequestURI(), "since", 0);
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.getResponseHeaders().set("Connection", "keep-alive");
        exchange.getResponseHeaders().set("X-Accel-Buffering", "no");
        exchange.sendResponseHeaders(200, 0);

        final LinkedBlockingQueue<ChatStore.Entry> queue = new LinkedBlockingQueue<>(config.streamQueueSize());
        final Consumer<ChatStore.Entry> listener = entry -> queue.offer(entry);
        service.addListener(listener);

        try (OutputStream out = exchange.getResponseBody()) {
            out.write(("retry: " + config.sseRetryMs() + "\n\n").getBytes(StandardCharsets.UTF_8));
            out.flush();

            // 补上连接建立到订阅之间可能漏掉的消息
            for (ChatStore.Entry e : service.since(since)) {
                writeEvent(out, e);
            }
            out.flush();

            while (!Thread.currentThread().isInterrupted()) {
                final ChatStore.Entry entry = queue.poll(config.streamPingSeconds(), TimeUnit.SECONDS);
                if (entry == null) {
                    out.write(": ping\n\n".getBytes(StandardCharsets.UTF_8));
                } else {
                    writeEvent(out, entry);
                }
                out.flush();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            // 浏览器关页面 / 断网，正常退出
        } finally {
            service.removeListener(listener);
        }
    }

    private static void writeEvent(OutputStream out, ChatStore.Entry entry) throws IOException {
        out.write(("data: " + GSON.toJson(entryJson(entry)) + "\n\n").getBytes(StandardCharsets.UTF_8));
    }

    private static JsonObject entryJson(ChatStore.Entry e) {
        final JsonObject o = new JsonObject();
        o.addProperty("seq", e.seq());
        o.addProperty("id", e.id());
        o.addProperty("ts", e.ts());
        o.addProperty("kind", e.kind());
        o.addProperty("name", e.name());
        o.addProperty("uuid", e.uuid());
        o.addProperty("text", e.text());
        if (e.replyTo() > 0) {
            o.addProperty("replyTo", e.replyTo());
        }
        if (e.deleted()) {
            o.addProperty("deleted", true);
        }
        return o;
    }

    // ---------------- 工具 ----------------

    static String cookie(HttpExchange exchange, String name) {
        final String raw = exchange.getRequestHeaders().getFirst("Cookie");
        if (raw == null) {
            return null;
        }
        for (String part : raw.split(";")) {
            final String p = part.trim();
            if (p.startsWith(name + "=")) {
                return p.substring(name.length() + 1);
            }
        }
        return null;
    }

    /** 独立模式的昵称会话查找。 */
    public String nickname(HttpExchange exchange) {
        final String token = cookie(exchange, "cc_chat");
        return token == null ? null : nickSessions.get(token);
    }

    private static long queryLong(URI uri, String key, long def) {
        final String query = uri.getQuery();
        if (query == null) {
            return def;
        }
        for (String part : query.split("&")) {
            final int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(key)) {
                try {
                    return Long.parseLong(part.substring(eq + 1));
                } catch (NumberFormatException e) {
                    return def;
                }
            }
        }
        return def;
    }

    private static JsonObject body(HttpExchange exchange) throws IOException {
        final String raw = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (raw.isBlank()) {
            return new JsonObject();
        }
        try {
            return JsonParser.parseString(raw).getAsJsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static boolean sameOrigin(HttpExchange exchange) {
        final String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin == null || origin.equals("null")) {
            return origin == null;
        }
        final String host = exchange.getRequestHeaders().getFirst("Host");
        try {
            return host != null && URI.create(origin).getAuthority() != null
                    && URI.create(origin).getAuthority().equalsIgnoreCase(host);
        } catch (Exception e) {
            return false;
        }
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

    private static void json(HttpExchange exchange, int status, JsonObject body) throws IOException {
        final byte[] bytes = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void text(HttpExchange exchange, int status, String body) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}