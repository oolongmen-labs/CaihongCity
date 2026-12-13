package com.caihongcity.portal.web;

import com.caihongcity.portal.CaihongPortal;
import com.caihongcity.portal.Portal;
import com.caihongcity.portal.PortalConfig;
import com.caihongcity.portal.account.AccountStore;
import com.caihongcity.portal.account.PendingStore;
import com.caihongcity.portal.account.PasswordHash;
import com.caihongcity.portal.account.SessionStore;
import com.caihongcity.portal.auth.BrowserVerificationProvider;
import com.caihongcity.portal.auth.DeviceFlowStore;
import com.caihongcity.portal.auth.MicrosoftFlowStore;
import com.caihongcity.portal.auth.PasswordVerificationProvider;
import com.caihongcity.portal.auth.VerificationException;
import com.caihongcity.portal.auth.VerificationProvider;
import com.caihongcity.portal.auth.YggdrasilConnectProvider;
import com.caihongcity.portal.proxy.ProxyTargets;
import com.caihongcity.portal.proxy.ReverseProxy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 门户网页宿主：单端口，静态页 + JSON API，子模块按前缀分发。
 */
public final class PortalServer {

    private record Fail(int count, long windowStart) {
    }

    private final PortalConfig config;
    private final AccountStore accounts;
    private final PendingStore pending;
    private final SessionStore sessions;
    private final VerificationProvider provider;
    private final MicrosoftFlowStore microsoftFlows = new MicrosoftFlowStore();
    private final DeviceFlowStore deviceFlows = new DeviceFlowStore();
    /** 长轮询在服务端最多等多久：等于 LittleSkin 设备码最短有效期的一半，够久又不占线程太久。 */
    private static final long DEVICE_WAIT_MS = 20_000L;
    private final Gson gson = new GsonBuilder().disableHtmlEscaping().create();
    private final Map<String, Fail> loginFails = new ConcurrentHashMap<>();
    private HttpServer server;
    private ExecutorService pool;
    private volatile boolean running;

    public PortalServer(PortalConfig config, AccountStore accounts, PendingStore pending,
                        SessionStore sessions, VerificationProvider provider) {
        this.config = config;
        this.accounts = accounts;
        this.pending = pending;
        this.sessions = sessions;
        this.provider = provider;
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        try {
            server = HttpServer.create(new InetSocketAddress(config.bind(), config.port()), 0);
        } catch (Exception e) {
            CaihongPortal.LOGGER.error("门户端口 {} 启动失败：{}", config.port(), e.toString());
            return;
        }
        pool = Executors.newCachedThreadPool(r -> {
            final Thread t = new Thread(r, "caihong-portal-web");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(pool);
        server.createContext("/", this::route);
        running = true;
        server.start();
        CaihongPortal.LOGGER.info("网页门户已启动：{}（端口 {}）", config.baseUrl(), config.port());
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
    }

    public boolean running() {
        return running;
    }

    // ---------------- routing ----------------

    private void route(HttpExchange ex) throws IOException {
        try {
            final String path = ex.getRequestURI().getPath();
            if (path.equals("/") || path.equals("/index.html") || path.equals(Portal.LOBBY_PATH)
                    || path.equals("/lobby.html")) {
                lobby(ex);
                return;
            }
            if (path.equals(Portal.LOGIN_PATH) || path.equals("/login.html")) {
                loginPage(ex);
                return;
            }
            if (path.equals("/verify") || path.equals("/verify.html")) {
                page(ex, renderPage(null, "verify.html", Portal.session(ex), "verify"));
                return;
            }
            if (path.equals("/portal-api.js")) {
                script(ex);
                return;
            }
            if (path.equals("/hero.jpg")) {
                hero(ex);
                return;
            }
            if (path.equals(HtmlInject.CUSTOM_CSS)) {
                customCss(ex, HtmlInject.CUSTOM_CSS);
                return;
            }
            if (path.equals(HtmlInject.MAP_CSS)) {
                customCss(ex, HtmlInject.MAP_CSS);
                return;
            }
            if (path.equals("/api/state")) {
                state(ex);
                return;
            }
            if (path.equals("/api/links")) {
                linksApi(ex);
                return;
            }
            if (path.equals("/api/login")) {
                login(ex);
                return;
            }
            if (path.equals("/api/logout")) {
                logout(ex);
                return;
            }
            if (path.equals("/api/pending")) {
                pendingInfo(ex);
                return;
            }
            if (path.equals("/api/verify")) {
                verify(ex);
                return;
            }
            if (path.equals("/api/device/start")) {
                deviceStart(ex);
                return;
            }
            if (path.equals("/api/device/poll")) {
                devicePoll(ex);
                return;
            }
            if (path.equals("/api/browser/start") || path.equals("/api/microsoft/start")) {
                microsoftStart(ex);
                return;
            }
            if (path.equals("/api/browser/callback") || path.equals("/api/microsoft/callback")) {
                microsoftCallback(ex);
                return;
            }
            final ProxyTargets.Target proxy = ProxyTargets.match(path);
            if (proxy != null) {
                ReverseProxy.handle(ex, proxy);
                return;
            }
            final Portal.Registration module = Portal.match(path);
            if (module != null) {
                // 门户不再替模块做登录拦截：requiresLogin 只是大厅角标。
                // 模块自己需要拦，就在处理器开头调用 Portal.ensureLogin(exchange)。
                module.handler().handle(ex, Portal.session(ex));
                return;
            }
            text(ex, 404, "not found");
        } catch (Exception e) {
            CaihongPortal.LOGGER.warn("门户请求 {} 失败：{}", ex.getRequestURI(), e.toString());
            try {
                json(ex, 500, error("服务器内部错误"));
            } catch (Exception ignored) {
                // 响应可能已发出
            }
        } finally {
            ex.close();
        }
    }

    // ---------------- handlers ----------------

    private void state(HttpExchange ex) throws IOException {
        final JsonObject out = ok();
        final SessionStore.Session me = Portal.session(ex);
        out.addProperty("loggedIn", me != null);
        if (me != null) {
            out.addProperty("name", me.name());
            out.addProperty("uuid", me.uuid().toString());
        }
        final JsonObject p = new JsonObject();
        p.addProperty("id", provider.id());
        p.addProperty("title", provider.title());
        p.addProperty("available", provider.available());
        p.addProperty("browserFlow", provider.browserFlow());
        p.addProperty("deviceFlow", deviceFlow());
        out.add("provider", p);
        out.addProperty("registrationEnabled", provider.available());
        final JsonArray arr = new JsonArray();
        for (Portal.Module m : Portal.modules()) {
            final JsonObject o = new JsonObject();
            o.addProperty("id", m.id());
            o.addProperty("title", m.title());
            o.addProperty("path", m.path());
            o.addProperty("requiresLogin", m.requiresLogin());
            arr.add(o);
        }
        out.add("modules", arr);
        out.add("links", linksJson());
        final JsonArray maps = new JsonArray();
        for (ProxyTargets.Target t : ProxyTargets.all()) {
            final JsonObject o = new JsonObject();
            o.addProperty("id", t.id());
            o.addProperty("title", t.title());
            o.addProperty("path", t.prefix());
            maps.add(o);
        }
        out.add("maps", maps);
        json(ex, 200, out);
    }

    /** 首页入口：外部链接与站内路径统一成 {id,title,url,description,external}。 */
    private JsonArray linksJson() {
        final JsonArray arr = new JsonArray();
        for (Portal.Link l : Portal.links()) {
            final JsonObject o = new JsonObject();
            o.addProperty("id", l.id());
            o.addProperty("title", l.title());
            o.addProperty("url", l.url());
            o.addProperty("description", l.description());
            o.addProperty("external", l.external());
            arr.add(o);
        }
        return arr;
    }

    private void login(HttpExchange ex) throws IOException {
        if (!post(ex)) {
            json(ex, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(ex)) {
            json(ex, 403, error("请求来源不合法"));
            return;
        }
        final JsonObject body = body(ex);
        final String name = body.has("name") ? body.get("name").getAsString().trim() : "";
        final String password = body.has("password") ? body.get("password").getAsString() : "";
        final String ip = ex.getRemoteAddress().getAddress().getHostAddress();
        final String key = ip + "|" + name.toLowerCase(java.util.Locale.ROOT);
        if (tooManyFails(key)) {
            json(ex, 429, error("尝试次数太多，请 " + retryHint() + "后再试"));
            return;
        }
        final var account = accounts.authenticate(name, password);
        if (account.isEmpty()) {
            recordFail(key);
            json(ex, 401, error("账号或密码错误"));
            return;
        }
        loginFails.remove(key);
        final String token = sessions.create(UUID.fromString(account.get().uuid()), account.get().name()).token();
        ex.getResponseHeaders().set("Set-Cookie", cookie(token, config.sessionDays() * 86_400));
        final JsonObject out = ok();
        out.addProperty("name", account.get().name());
        json(ex, 200, out);
    }

    private void logout(HttpExchange ex) throws IOException {
        sessions.revoke(Portal.cookie(ex));
        ex.getResponseHeaders().set("Set-Cookie", Portal.COOKIE + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0");
        json(ex, 200, ok());
    }

    private void pendingInfo(HttpExchange ex) throws IOException {
        final String token = query(ex, "token");
        final PendingStore.Pending p = pending.get(token);
        if (p == null) {
            json(ex, 404, error("链接无效或已过期，请回游戏重新执行命令"));
            return;
        }
        final JsonObject out = ok();
        out.addProperty("kind", p.kind().name());
        out.addProperty("name", p.name());
        out.addProperty("provider", provider.title());
        out.addProperty("providerId", provider.id());
        out.addProperty("available", provider.available());
        out.addProperty("browserFlow", provider.browserFlow());
        out.addProperty("deviceFlow", deviceFlow());
        if (deviceFlow()) {
            out.addProperty("startUrl", "/api/device/start?token=" + enc(token));
        } else if (provider.browserFlow()) {
            out.addProperty("startUrl", "/api/browser/start?token=" + enc(token));
        }
        json(ex, 200, out);
    }

    private void verify(HttpExchange ex) throws IOException {
        if (!post(ex)) {
            json(ex, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(ex)) {
            json(ex, 403, error("请求来源不合法"));
            return;
        }
        if (!provider.available()) {
            json(ex, 503, error("服务器还没有配置身份验证方式，请联系管理员"));
            return;
        }
        if (!(provider instanceof PasswordVerificationProvider passwordProvider)) {
            json(ex, 400, error("当前验证方式需要跳转浏览器登录，请回到验证页点击登录按钮"));
            return;
        }
        final JsonObject body = body(ex);
        final String token = body.has("token") ? body.get("token").getAsString() : "";
        final PendingStore.Pending p = pending.get(token);
        if (p == null) {
            json(ex, 404, error("链接无效或已过期，请回游戏重新执行命令"));
            return;
        }
        final String username = body.has("username") ? body.get("username").getAsString().trim() : "";
        final String password = body.has("password") ? body.get("password").getAsString() : "";
        if (username.isEmpty() || password.isEmpty()) {
            json(ex, 400, error("请填写" + provider.title() + "账号和密码"));
            return;
        }
        final UUID verified;
        try {
            verified = passwordProvider.verify(username, password);
        } catch (VerificationException e) {
            pending.fail(token);
            json(ex, 401, error(e.getMessage()));
            return;
        }
        if (!verified.equals(p.uuid())) {
            pending.fail(token);
            json(ex, 403, error("验证的账号与游戏角色不匹配，已拒绝"));
            return;
        }
        final Completion done = complete(p);
        if (!done.ok()) {
            json(ex, 409, error(done.message()));
            return;
        }
        final JsonObject out = ok();
        out.addProperty("kind", p.kind().name());
        out.addProperty("name", p.name());
        out.addProperty("message", done.message());
        json(ex, 200, out);
    }

    // ---------------- LittleSkin 设备码流（OAuth 2.0 Device Authorization Grant） ----------------

    /**
     * 申请设备码。玩家拿到 {@code user_code} 去 LittleSkin 授权页登录并选角色；
     * 门户这边只是把设备码记下来，等着轮询，全程不接触密码。
     */
    private void deviceStart(HttpExchange ex) throws IOException {
        if (!post(ex)) {
            json(ex, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(ex)) {
            json(ex, 403, error("请求来源不合法"));
            return;
        }
        if (!(provider instanceof YggdrasilConnectProvider connect) || !provider.available()) {
            json(ex, 503, error("服务器还没有配置 LittleSkin OAuth 应用（yggdrasil_connect.client_id），请联系管理员"));
            return;
        }
        final String token = query(ex, "token");
        if (pending.get(token) == null) {
            json(ex, 404, error("链接无效或已过期，请回游戏重新执行命令"));
            return;
        }
        final YggdrasilConnectProvider.DeviceCode code;
        try {
            code = connect.start();
        } catch (VerificationException e) {
            json(ex, 502, error(e.getMessage()));
            return;
        }
        deviceFlows.put(new DeviceFlowStore.Flow(token, code.deviceCode(), code.userCode(),
                code.verificationUri(), code.verificationUriComplete(),
                System.currentTimeMillis() + code.expiresIn() * 1000L, code.interval()));
        final JsonObject out = ok();
        out.addProperty("userCode", code.userCode());
        out.addProperty("verificationUri", code.verificationUri());
        out.addProperty("verificationUriComplete", code.verificationUriComplete());
        out.addProperty("expiresIn", code.expiresIn());
        out.addProperty("interval", code.interval());
        json(ex, 200, out);
    }

    /**
     * 查询授权结果。默认只查一次；带 {@code wait=1} 时长轮询：最多在服务端等
     * {@link #DEVICE_WAIT_MS} 毫秒，期间按 LittleSkin 要求的 {@code interval} 打远端，
     * 一有结果立刻返回。这样浏览器空闲时每 20 秒才发一次请求，而不是每 5 秒一次。
     *
     * <p>内存上不需要担心：每条设备码只是一个字符串 + 时间戳，几十个人同时验证也只有几 KB；
     * 长轮询占的是线程，且只占一个请求的时间，玩家几百人的服务器也够用。</p>
     *
     * <p>UUID 与游戏角色对上才落库（建号/改密），对不上就作废这条待验证记录。</p>
     */
    private void devicePoll(HttpExchange ex) throws IOException {
        if (!post(ex)) {
            json(ex, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(ex)) {
            json(ex, 403, error("请求来源不合法"));
            return;
        }
        if (!(provider instanceof YggdrasilConnectProvider connect) || !provider.available()) {
            json(ex, 503, error("服务器还没有配置 LittleSkin OAuth 应用，请联系管理员"));
            return;
        }
        final String token = query(ex, "token");
        final PendingStore.Pending p = pending.get(token);
        if (p == null) {
            deviceFlows.remove(token);
            json(ex, 404, error("链接已失效，请回游戏重新执行命令"));
            return;
        }
        DeviceFlowStore.Flow flow = deviceFlows.get(token);
        if (flow == null) {
            json(ex, 409, error("设备码不存在或已被清理，请刷新页面重新开始"));
            return;
        }
        if (flow.expired()) {
            deviceFlows.remove(token);
            json(ex, 200, status("expired", "设备码已过期，请刷新页面重新获取"));
            return;
        }

        final boolean longPoll = "1".equals(query(ex, "wait"));
        final long deadline = longPoll
                ? Math.min(System.currentTimeMillis() + DEVICE_WAIT_MS, flow.expiresAt())
                : System.currentTimeMillis();

        while (true) {
            final YggdrasilConnectProvider.PollResult result;
            // 同一个设备码同时只允许一个请求打远端，避免页面重试时并发轮询
            synchronized (flow) {
                try {
                    result = connect.poll(flow.deviceCode());
                } catch (VerificationException e) {
                    json(ex, 502, error(e.getMessage()));
                    return;
                }
            }
            switch (result.status()) {
                case PENDING, SLOW_DOWN -> {
                    final long now = System.currentTimeMillis();
                    if (now >= deadline) {
                        json(ex, 200, status("pending", "等待你在 LittleSkin 页面上完成授权"));
                        return;
                    }
                    try {
                        Thread.sleep(Math.min(Math.max(1, flow.intervalSeconds()) * 1000L, deadline - now));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        json(ex, 200, status("pending", "等待你在 LittleSkin 页面上完成授权"));
                        return;
                    }
                }
                case DENIED -> {
                    pending.fail(token);
                    deviceFlows.remove(token);
                    json(ex, 200, status("denied", "你取消了授权，请回游戏重新执行命令"));
                    return;
                }
                case EXPIRED -> {
                    deviceFlows.remove(token);
                    json(ex, 200, status("expired", "设备码已过期，请刷新页面重新获取"));
                    return;
                }
                case DONE -> {
                    if (!result.uuid().equals(p.uuid())) {
                        pending.fail(token);
                        deviceFlows.remove(token);
                        json(ex, 403, error("授权的 LittleSkin 角色与游戏角色不匹配，已拒绝"));
                        return;
                    }
                    final Completion done = complete(p);
                    deviceFlows.remove(token);
                    if (!done.ok()) {
                        json(ex, 409, error(done.message()));
                        return;
                    }
                    json(ex, 200, status("done", done.message()));
                    return;
                }
                default -> {
                    json(ex, 500, error("未知的授权状态"));
                    return;
                }
            }
        }
    }

    private JsonObject status(String state, String message) {
        final JsonObject out = ok();
        out.addProperty("status", state);
        out.addProperty("message", message);
        return out;
    }

    /** 浏览器跳转式登录（微软 / LittleSkin 授权码流共用）。 */
    private boolean deviceFlow() {
        return provider instanceof YggdrasilConnectProvider connect && connect.deviceFlow();
    }

    /** 浏览器流的回调地址：LittleSkin 用自己的，其余按微软的配置。 */
    private String browserRedirectUri() {
        return provider instanceof YggdrasilConnectProvider ? config.connectRedirectUri()
                : config.microsoftRedirectUri();
    }

    private void microsoftStart(HttpExchange ex) throws IOException {
        if (!(provider instanceof BrowserVerificationProvider browser) || !provider.available()) {
            redirect(ex, "/verify?error=" + enc("服务器还没有配置" + provider.title() + "登录"));
            return;
        }
        final String token = query(ex, "token");
        final PendingStore.Pending p = pending.get(token);
        if (p == null) {
            redirect(ex, "/verify?error=" + enc("链接无效或已过期，请回游戏重新执行命令"));
            return;
        }
        final String redirectUri = browserRedirectUri();
        final MicrosoftFlowStore.Flow flow = microsoftFlows.create(token, redirectUri);
        redirect(ex, browser.authorizationUrl(flow.state(), flow.challenge(), redirectUri));
    }

    private void microsoftCallback(HttpExchange ex) throws IOException {
        final String state = query(ex, "state");
        final String code = query(ex, "code");
        final String error = query(ex, "error");
        final MicrosoftFlowStore.Flow flow = microsoftFlows.consume(state);
        if (flow == null) {
            redirect(ex, "/verify?error=" + enc("登录请求已过期或不是本站发起的，请重新验证"));
            return;
        }
        final String token = flow.pendingToken();
        if (error != null) {
            pending.fail(token);
            redirect(ex, "/verify?token=" + enc(token) + "&error="
                    + enc("你取消了" + provider.title() + "登录，或" + provider.title() + "拒绝了授权"));
            return;
        }
        if (code == null || code.isBlank()) {
            pending.fail(token);
            redirect(ex, "/verify?token=" + enc(token) + "&error="
                    + enc(provider.title() + "没有返回授权码，请重试"));
            return;
        }
        if (!(provider instanceof BrowserVerificationProvider browser) || !provider.available()) {
            redirect(ex, "/verify?token=" + enc(token) + "&error=" + enc("服务器还没有配置" + provider.title() + "登录"));
            return;
        }
        final PendingStore.Pending p = pending.get(token);
        if (p == null) {
            redirect(ex, "/verify?token=" + enc(token) + "&error=" + enc("链接已失效，请回游戏重新执行命令"));
            return;
        }
        final UUID verified;
        try {
            verified = browser.verifyAuthorizationCode(code, flow.verifier(), flow.redirectUri());
        } catch (VerificationException e) {
            pending.fail(token);
            redirect(ex, "/verify?token=" + enc(token) + "&error=" + enc(e.getMessage()));
            return;
        }
        if (!verified.equals(p.uuid())) {
            pending.fail(token);
            redirect(ex, "/verify?token=" + enc(token) + "&error="
                    + enc("验证的" + provider.title() + "账号与游戏角色不匹配，已拒绝"));
            return;
        }
        final Completion done = complete(p);
        if (!done.ok()) {
            redirect(ex, "/verify?token=" + enc(token) + "&error=" + enc(done.message()));
            return;
        }
        redirect(ex, "/verify?token=" + enc(token) + "&done=1");
    }

    private record Completion(boolean ok, String message) {
    }

    /** 把已验证的待验证记录落库；并发请求只允许一个成功。 */
    private synchronized Completion complete(PendingStore.Pending p) {
        if (pending.get(p.token()) == null) {
            return new Completion(false, "链接已失效，请回游戏重新执行命令");
        }
        if (p.kind() == PendingStore.Kind.CREATE) {
            if (!accounts.create(p.uuid(), p.name(), p.password(), provider.id())) {
                pending.complete(p.token());
                return new Completion(false, "该角色或账号名已经注册过，请直接登录或改密");
            }
        } else {
            if (!accounts.changePassword(p.uuid(), p.password())) {
                pending.complete(p.token());
                return new Completion(false, "账号不存在，请先注册");
            }
            sessions.revokeAll(p.uuid());
        }
        pending.complete(p.token());
        return new Completion(true, p.kind() == PendingStore.Kind.CREATE
                ? "网页账号创建成功，请用账号名和密码登录"
                : "密码已修改，请重新登录");
    }

    // ---------------- 大厅与登录页 ----------------

    private void lobby(HttpExchange ex) throws IOException {
        page(ex, renderPage(config.lobbyPageFile(), "lobby.html", Portal.session(ex), "lobby"));
    }

    private void loginPage(HttpExchange ex) throws IOException {
        page(ex, renderPage(config.loginPageFile(), "login.html", Portal.session(ex), "login"));
    }

    /**
     * 取页面：{@code config/caihongcity-portal/pages/} 下能读到就用它（每次请求重读，改完刷新即生效），
     * 否则用 jar 内置的默认页。返回前把门户状态塞进 {@code <head>}，页面不必再请求一次；
     * 同时挂上自定义样式 {@code /custom.css}，并给 {@code <body>} 打上 {@code cc-page-<页面>} 标识。
     */
    private byte[] renderPage(java.nio.file.Path custom, String bundled, SessionStore.Session session,
                             String pageId) {
        String html = null;
        if (custom != null && java.nio.file.Files.isRegularFile(custom)) {
            try {
                html = java.nio.file.Files.readString(custom, StandardCharsets.UTF_8);
            } catch (Exception e) {
                CaihongPortal.LOGGER.warn("读取自定义页面 {} 失败，改用内置页面：{}", custom, e.toString());
            }
        }
        if (html == null) {
            html = readBundled(bundled);
        }
        final String data = "<script id=\"cc-portal-data\" type=\"application/json\">"
                + escapeForScript(dataJson(session)) + "</script>"
                // 自定义页面也能直接用 CaihongPortal.addLink(...) 加按钮
                + "\n<script src=\"/portal-api.js\" defer></script>";
        if (!html.contains("portal-api.js")) {
            html = HtmlInject.addToHead(html, data);
        }
        // 自定义样式排在内置样式之后：同权重下服主写的那份说了算
        html = HtmlInject.addToHead(html, HtmlInject.styleTag(HtmlInject.CUSTOM_CSS));
        html = HtmlInject.addBodyClass(html, "cc-page cc-page-" + pageId);
        return html.getBytes(StandardCharsets.UTF_8);
    }

    /** 页面可直接用的门户状态；字段与 /api/state 对齐，另加 next 与两个地址。 */
    private String dataJson(SessionStore.Session me) {
        final JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("loggedIn", me != null);
        out.addProperty("name", me != null ? me.name() : "");
        out.addProperty("lobbyUrl", Portal.LOBBY_PATH);
        out.addProperty("loginUrl", Portal.LOGIN_PATH);
        out.addProperty("verifyUrl", "/verify");
        final JsonObject p = new JsonObject();
        p.addProperty("id", provider.id());
        p.addProperty("title", provider.title());
        p.addProperty("available", provider.available());
        p.addProperty("browserFlow", provider.browserFlow());
        out.add("provider", p);
        out.addProperty("registrationEnabled", provider.available());
        final JsonArray modules = new JsonArray();
        for (Portal.Module m : Portal.modules()) {
            final JsonObject o = new JsonObject();
            o.addProperty("id", m.id());
            o.addProperty("title", m.title());
            o.addProperty("path", m.path());
            o.addProperty("requiresLogin", m.requiresLogin());
            modules.add(o);
        }
        out.add("modules", modules);
        out.add("links", linksJson());
        final JsonArray maps = new JsonArray();
        for (ProxyTargets.Target t : ProxyTargets.all()) {
            final JsonObject o = new JsonObject();
            o.addProperty("id", t.id());
            o.addProperty("title", t.title());
            o.addProperty("path", t.prefix());
            maps.add(o);
        }
        out.add("maps", maps);
        return gson.toJson(out);
    }

    private static String escapeForScript(String json) {
        return json.replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026");
    }

    // ---------------- helpers ----------------

    private void redirect(HttpExchange ex, String location) throws IOException {
        ex.getResponseHeaders().set("Location", location);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(302, -1);
    }

    private static String enc(String value) {
        return java.net.URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private boolean tooManyFails(String key) {
        final Fail f = loginFails.get(key);
        if (f == null) {
            return false;
        }
        if (System.currentTimeMillis() - f.windowStart() > config.loginWindowSeconds() * 1_000L) {
            loginFails.remove(key);
            return false;
        }
        return f.count() >= config.loginMaxAttempts();
    }

    private String retryHint() {
        final int seconds = config.loginWindowSeconds();
        return seconds % 60 == 0 ? (seconds / 60) + " 分钟" : seconds + " 秒";
    }

    private void recordFail(String key) {
        loginFails.compute(key, (k, old) -> {
            final long now = System.currentTimeMillis();
            if (old == null || now - old.windowStart() > config.loginWindowSeconds() * 1_000L) {
                return new Fail(1, now);
            }
            return new Fail(old.count() + 1, old.windowStart());
        });
    }

    private String cookie(String token, int maxAge) {
        final boolean secure = config.baseUrl().startsWith("https://");
        return Portal.COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" + maxAge + (secure ? "; Secure" : "");
    }

    private boolean post(HttpExchange ex) {
        return "POST".equals(ex.getRequestMethod());
    }

    private boolean sameOrigin(HttpExchange ex) {
        final String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin == null) {
            return true;
        }
        try {
            final URI uri = URI.create(origin);
            final String host = ex.getRequestHeaders().getFirst("Host");
            return host != null && host.equalsIgnoreCase(uri.getAuthority());
        } catch (Exception e) {
            return false;
        }
    }

    private JsonObject body(HttpExchange ex) throws IOException {
        final String raw;
        try (InputStream in = ex.getRequestBody()) {
            raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        return JsonParser.parseString(raw.isEmpty() ? "{}" : raw).getAsJsonObject();
    }

    private String query(HttpExchange ex, String key) {
        final String q = ex.getRequestURI().getQuery();
        if (q == null) {
            return null;
        }
        for (String part : q.split("&")) {
            if (part.startsWith(key + "=")) {
                return java.net.URLDecoder.decode(part.substring(key.length() + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    /** 页面 API 脚本（自定义页也能用），来自 jar 内置资源。 */
    private void script(HttpExchange ex) throws IOException {
        final String js = readBundled("portal-api.js");
        final Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "application/javascript; charset=utf-8");
        h.set("Cache-Control", "no-cache");
        security(h);
        final byte[] bytes = js.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    /**
     * 自定义样式：{@code /custom.css} 管门户自己的页面，{@code /maps.css} 管反代来的地图页。
     * 两者都是 {@code pages/} 下的同名文件，每次请求重读（改完刷新就生效），没有文件就发内置模板。
     */
    private void customCss(HttpExchange ex, String name) throws IOException {
        byte[] bytes = null;
        final java.nio.file.Path file = PortalConfig.pagesDir().resolve(name.substring(1));
        if (java.nio.file.Files.isRegularFile(file)) {
            try {
                bytes = java.nio.file.Files.readAllBytes(file);
            } catch (Exception e) {
                CaihongPortal.LOGGER.warn("读取自定义样式 {} 失败，改用内置模板：{}", file, e.toString());
            }
        }
        if (bytes == null) {
            bytes = readBundled(name.substring(1)).getBytes(StandardCharsets.UTF_8);
        }
        final Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "text/css; charset=utf-8");
        h.set("Cache-Control", "no-cache");
        security(h);
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    /** 大厅/登录页顶部的头图：优先用 {@code pages/hero.*}，没放就用内置占位图。 */
    private void hero(HttpExchange ex) throws IOException {
        for (String name : new String[]{"hero.jpg", "hero.jpeg", "hero.png", "hero.webp"}) {
            final java.nio.file.Path custom = PortalConfig.pagesDir().resolve(name);
            if (java.nio.file.Files.isRegularFile(custom)) {
                try {
                    final byte[] bytes = java.nio.file.Files.readAllBytes(custom);
                    image(ex, bytes, name);
                    return;
                } catch (Exception e) {
                    CaihongPortal.LOGGER.warn("读取自定义头图 {} 失败，改用内置图：{}", custom, e.toString());
                }
            }
        }
        final String resource = "caihongcity_portal/web/hero.jpg";
        try (java.io.InputStream in = PortalServer.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                text(ex, 404, "hero image missing");
                return;
            }
            image(ex, in.readAllBytes(), "hero.jpg");
        }
    }

    private void image(HttpExchange ex, byte[] bytes, String name) throws IOException {
        final String type = name.endsWith(".png") ? "image/png"
                : name.endsWith(".webp") ? "image/webp" : "image/jpeg";
        final Headers h = ex.getResponseHeaders();
        h.set("Content-Type", type);
        h.set("Cache-Control", "public, max-age=300");
        security(h);
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    /** 「其他入口」列表：第三方模组注册的 + 配置里写的，自定义页可自行渲染。 */
    private void linksApi(HttpExchange ex) throws IOException {
        final JsonObject out = ok();
        out.add("links", linksJson());
        json(ex, 200, out);
    }

    private void page(HttpExchange ex, byte[] bytes) throws IOException {
        final Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "text/html; charset=utf-8");
        h.set("Cache-Control", "no-store");
        security(h);
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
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
        h.set("X-Frame-Options", "SAMEORIGIN");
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

    /** jar 内置的默认页面。 */
    private static String readBundled(String name) {
        try (InputStream in = PortalServer.class.getResourceAsStream("/caihongcity_portal/web/" + name)) {
            return in == null
                    ? "<!doctype html><meta charset=\"utf-8\"><h1>页面缺失：" + name + "</h1>"
                    : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "<!doctype html><meta charset=\"utf-8\"><h1>页面读取失败：" + name + "</h1>";
        }
    }
}
