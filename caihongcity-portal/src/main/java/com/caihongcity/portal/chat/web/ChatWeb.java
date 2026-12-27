package com.caihongcity.portal.chat.web;

import com.caihongcity.portal.chat.ChatroomConfig;
import com.caihongcity.portal.chat.ChatroomModule;
import com.caihongcity.portal.chat.ChatService;
import com.caihongcity.portal.chat.ChatStore;
import com.caihongcity.portal.chat.TagColors;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 聊天接口的 HTTP 处理：只出数据，不出页面。
 *
 * <p>挂在网页接口的 {@code /chat/api/*} 下，身份来自门户会话；页面本身由网页端仓库托管。
 * 读取永远不需要登录（打开页面就是最近一页）；发言默认需要登录，服主打开
 * {@code allow_guest_send} 后匿名也可以「访客」身份发言。</p>
 */
public final class ChatWeb {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    /** 未登录发言时的显示名，写入消息记录。 */
    static final String GUEST_NAME = "访客";

    private final String base;
    private final ChatService service;
    private final Function<HttpExchange, Viewer> viewerResolver;
    /** 头像地址模板（含 {@code {uuid}}），空串表示不显示头像。 */
    private final String avatarTemplate;

    /**
     * 一页多少条：网页上滑加载用这个量级，一次给太多既慢又没人看。
     */
    public static final int PAGE_SIZE = 60;

    /** SSE 队列里塞的「在线名单变了」标记（另一种元素是聊天条目本身）。 */
    private record Presence(List<String> online) {
    }

    /**
     * @param base           挂载前缀，固定为 {@code /chat}
     * @param viewerResolver 从请求解析当前访问者（门户会话）
     */
    public ChatWeb(String base, ChatService service,
                   Function<HttpExchange, Viewer> viewerResolver, String avatarTemplate) {
        this.base = base;
        this.service = service;
        this.viewerResolver = viewerResolver;
        this.avatarTemplate = avatarTemplate == null ? "" : avatarTemplate.trim();
    }

    public void handle(HttpExchange exchange) throws IOException {
        final String path = exchange.getRequestURI().getPath();
        final String rest = path.length() >= base.length() ? path.substring(base.length()) : "";
        final Viewer viewer = viewerResolver.apply(exchange);
        try {
            if (rest.isEmpty() || rest.equals("/")) {
                text(exchange, 404, "页面由网页端提供，这里只有 /chat/api/*");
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
            text(exchange, 404, "not found");
        } catch (Exception e) {
            ChatroomModule.LOGGER.warn("聊天请求 {} 失败：{}", path, e.toString());
            try {
                json(exchange, 500, error("服务器内部错误"));
            } catch (Exception ignored) {
                // 响应可能已发出
            }
        } finally {
            exchange.close();
        }
    }

    // ---------------- 接口 ----------------

    private void state(HttpExchange exchange, Viewer viewer) throws IOException {
        final JsonObject out = ok();
        out.addProperty("loggedIn", viewer.loggedIn());
        out.addProperty("canSpeak", canSpeak(viewer));
        out.addProperty("name", viewer.name() == null ? "" : viewer.name());
        out.addProperty("uuid", viewer.uuid() == null ? "" : viewer.uuid().toString());
        out.addProperty("loginUrl", viewer.loginUrl() == null ? "" : viewer.loginUrl());
        out.addProperty("online", service.onlineCount());
        final ChatroomConfig config = ChatroomConfig.get();
        out.addProperty("maxLength", config.maxLength());
        out.addProperty("cooldownMs", config.cooldownMs());
        out.addProperty("latest", service.latestSeq());
        out.addProperty("capacity", config.historySize());
        out.addProperty("stored", service.stored());
        out.addProperty("pageSize", PAGE_SIZE);
        out.addProperty("allowGuestSend", config.allowGuestSend());
        out.addProperty("avatarUrl", avatarTemplate);
        out.addProperty("guestName", GUEST_NAME);
        // 在线名单：网页据此把标签在「在线 / 离线」之间翻面，改动由 SSE 的 presence 事件推
        final List<String> online = service.onlineUuids();
        final JsonArray onlineArr = new JsonArray();
        for (String uuid : online) {
            onlineArr.add(uuid);
            // 顺手把头像底色取回来（异步），页面第一次打开时标签就有颜色
            TagColors.forPlayer(uuid, avatarTemplate);
        }
        out.add("onlineUuids", onlineArr);
        json(exchange, 200, out);
    }

    /**
     * 历史消息，两种用法：
     *
     * <ul>
     *   <li>{@code ?before=<seq>&limit=<n>}：取 {@code seq} 之前最近的 {@code n} 条（网页上滑加载更早的）；
     *       {@code before} 省略或为 0 表示「最新一页」，首次打开页面就用这个。</li>
     *   <li>{@code ?since=<seq>}：取 {@code seq} 之后的全部（增量补拉、SSE 断线兜底）。</li>
     * </ul>
     *
     * <p>两种用法都按 {@code seq} 升序返回，并带上 {@code hasEarlier} 告诉网页还能不能继续往上翻。</p>
     */
    private void messages(HttpExchange exchange) throws IOException {
        final URI uri = exchange.getRequestURI();
        final long sinceRaw = queryLong(uri, "since", -1);
        final long before = queryLong(uri, "before", 0);
        final int limit = (int) Math.max(1, Math.min(200, queryLong(uri, "limit", PAGE_SIZE)));
        final List<ChatStore.Entry> items = sinceRaw >= 0
                ? service.since(sinceRaw)
                : service.before(before, limit);
        final JsonObject out = ok();
        out.addProperty("latest", service.latestSeq());
        out.addProperty("hasEarlier", items.isEmpty()
                ? service.hasEarlier(before <= 0 ? Long.MAX_VALUE : before)
                : service.hasEarlier(items.get(0).seq()));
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
        if (guest && !ChatroomConfig.get().allowGuestSend()) {
            json(exchange, 403, error("访客发言已关闭，登录后才能发言"));
            return;
        }
        final JsonObject body = body(exchange);
        final String text = body.has("text") ? body.get("text").getAsString() : "";
        final long replyTo = body.has("replyTo") && body.get("replyTo").isJsonPrimitive()
                ? Math.max(0L, body.get("replyTo").getAsLong()) : 0L;
        try {
            final ChatStore.Entry entry = guest
                    // 访客的标签底色由来源 IP 决定，写死进这条记录，免得以后 IP 变了颜色跟着变
                    ? service.sendFromWeb(guestKey(exchange), GUEST_NAME, null, text, replyTo,
                            TagColors.forGuest(remoteIp(exchange)))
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
        final String ip = remoteIp(exchange);
        return ip == null ? "guest:unknown" : "guest:" + ip;
    }

    /** 来源 IP：优先反代给的 {@code X-Forwarded-For} 第一段，没有才用连接的远端地址。 */
    static String remoteIp(HttpExchange exchange) {
        try {
            final String xff = exchange.getRequestHeaders().getFirst("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                final String first = xff.split(",")[0].trim();
                if (!first.isEmpty()) {
                    return first;
                }
            }
            return exchange.getRemoteAddress().getAddress().getHostAddress();
        } catch (Exception e) {
            return null;
        }
    }

    /** 登录用户永远能发言；未登录只有服主开了 {@code allow_guest_send} 才行。 */
    private boolean canSpeak(Viewer viewer) {
        return viewer.loggedIn() || ChatroomConfig.get().allowGuestSend();
    }

    // ---------------- SSE ----------------

    private void stream(HttpExchange exchange) throws IOException {
        final long since = queryLong(exchange.getRequestURI(), "since", 0);
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.getResponseHeaders().set("Connection", "keep-alive");
        exchange.getResponseHeaders().set("X-Accel-Buffering", "no");
        exchange.sendResponseHeaders(200, 0);

        final ChatroomConfig config = ChatroomConfig.get();
        final LinkedBlockingQueue<Object> queue = new LinkedBlockingQueue<>(config.streamQueueSize());
        final Consumer<ChatStore.Entry> listener = entry -> queue.offer(entry);
        final Consumer<List<String>> presence = online -> queue.offer(new Presence(online));
        service.addListener(listener);
        service.addPresenceListener(presence);

        try (OutputStream out = exchange.getResponseBody()) {
            out.write(("retry: " + config.sseRetryMs() + "\n\n").getBytes(StandardCharsets.UTF_8));
            out.flush();

            // 补上连接建立到订阅之间可能漏掉的消息
            for (ChatStore.Entry e : service.since(since)) {
                writeEvent(out, e);
            }
            // 连上就先给一次当前在线名单，页面不用再等轮询
            writePresence(out, service.onlineUuids());
            out.flush();

            while (!Thread.currentThread().isInterrupted()) {
                final Object item = queue.poll(config.streamPingSeconds(), TimeUnit.SECONDS);
                if (item == null) {
                    out.write(": ping\n\n".getBytes(StandardCharsets.UTF_8));
                } else if (item instanceof Presence p) {
                    writePresence(out, p.online());
                } else if (item instanceof ChatStore.Entry e) {
                    writeEvent(out, e);
                }
                out.flush();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            // 浏览器关页面 / 断网，正常退出
        } finally {
            service.removeListener(listener);
            service.removePresenceListener(presence);
        }
    }

    private void writeEvent(OutputStream out, ChatStore.Entry entry) throws IOException {
        out.write(("data: " + GSON.toJson(entryJson(entry)) + "\n\n").getBytes(StandardCharsets.UTF_8));
    }

    /** 在线名单变化：命名事件，网页用 {@code addEventListener('presence')} 收。 */
    private static void writePresence(OutputStream out, List<String> online) throws IOException {
        final JsonArray arr = new JsonArray();
        for (String uuid : online) {
            arr.add(uuid);
        }
        final JsonObject o = new JsonObject();
        o.add("onlineUuids", arr);
        out.write(("event: presence\ndata: " + GSON.toJson(o) + "\n\n")
                .getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 一条消息的网页形态。
     *
     * <p>{@code tagColor} 是「在线 / 离线 / 游客」标签的底色：游客用发消息时算好并存下的值，
     * 玩家用头像各像素的平均色（取不到时给一个由 UUID 推出来的稳定色）。文字黑还是白由网页按亮度算。</p>
     */
    private JsonObject entryJson(ChatStore.Entry e) {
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
        final String stored = e.tagColor();
        final String color = stored != null && !stored.isBlank()
                ? stored
                : (e.uuid() == null || e.uuid().isBlank()
                        ? "4A4E57"
                        : TagColors.forPlayer(e.uuid(), avatarTemplate));
        o.addProperty("tagColor", TagColors.css(color));
        return o;
    }

    // ---------------- 工具 ----------------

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

    /**
     * 同源检查：{@code Origin} 的主机名必须等于 {@code Host}、反代传来的 {@code X-Forwarded-Host}，
     * 或配置里的网页端地址 {@code public_url} 之一。
     *
     * <p>网页端和模组同源部署时，浏览器发的是网页端地址，而模组自己看到的是反代后的 Host
     * （或只看到 {@code 127.0.0.1:8890}），只看 {@code Host} 会把经网页端提交的请求全判成跨站。</p>
     */
    private static boolean sameOrigin(HttpExchange exchange) {
        final String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin == null) {
            // 没有 Origin：同源的非 CORS 请求（部分浏览器/命令行）不提供，按放行处理
            return true;
        }
        try {
            final String authority = URI.create(origin).getAuthority();
            if (authority == null) {
                return false;
            }
            String configured = null;
            try {
                final String publicUrl = com.caihongcity.portal.PortalConfig.get().publicUrl();
                if (!publicUrl.isBlank()) {
                    configured = URI.create(publicUrl).getAuthority();
                }
            } catch (Exception ignored) {
                // 配置还没初始化：只用请求头判断
            }
            for (String candidate : new String[]{
                    exchange.getRequestHeaders().getFirst("Host"),
                    exchange.getRequestHeaders().getFirst("X-Forwarded-Host"),
                    configured}) {
                if (candidate != null && !candidate.isBlank() && candidate.equalsIgnoreCase(authority)) {
                    return true;
                }
            }
            return false;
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
