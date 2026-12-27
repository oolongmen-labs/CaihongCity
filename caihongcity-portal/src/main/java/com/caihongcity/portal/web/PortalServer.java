package com.caihongcity.portal.web;

import com.caihongcity.portal.CaihongPortal;
import com.caihongcity.portal.Portal;
import com.caihongcity.portal.PortalConfig;
import com.caihongcity.portal.account.AccountStore;
import com.caihongcity.portal.account.CodeStore;
import com.caihongcity.portal.account.PendingStore;
import com.caihongcity.portal.account.PasswordHash;
import com.caihongcity.portal.account.RecoveryCodes;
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
    /** 游戏内登录码；null 表示这条注册路径被关掉（pairing.enabled=false 或密钥缺失）。 */
    private final CodeStore codes;
    private final MicrosoftFlowStore microsoftFlows = new MicrosoftFlowStore();
    private final DeviceFlowStore deviceFlows = new DeviceFlowStore();
    /** 长轮询在服务端最多等多久：等于 LittleSkin 设备码最短有效期的一半，够久又不占线程太久。 */
    private static final long DEVICE_WAIT_MS = 20_000L;
    private final Gson gson = new GsonBuilder().disableHtmlEscaping().create();
    private final Map<String, Fail> loginFails = new ConcurrentHashMap<>();
    /** 登录码试错：按来源 IP 计，不用码做 key（不存在的码没有条目可计）。 */
    private final Map<String, Fail> pairFails = new ConcurrentHashMap<>();
    /** 恢复码试错：按「IP + 账号名」计，避免一个人试错拖累整站，也避免同一 IP 反复试不同账号。 */
    private final Map<String, Fail> recoverFails = new ConcurrentHashMap<>();
    /** 重置码试错：按来源 IP 计。 */
    private final Map<String, Fail> resetFails = new ConcurrentHashMap<>();
    private HttpServer server;
    private ExecutorService pool;
    private volatile boolean running;

    public PortalServer(PortalConfig config, AccountStore accounts, PendingStore pending,
                        SessionStore sessions, VerificationProvider provider, CodeStore codes) {
        this.config = config;
        this.accounts = accounts;
        this.pending = pending;
        this.sessions = sessions;
        this.provider = provider;
        this.codes = codes;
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
        CaihongPortal.LOGGER.info("网页接口已启动（只出数据，页面归网页端）：{}（端口 {}）",
                config.baseUrl(), config.port());
        if (config.publicUrl().isEmpty()) {
            CaihongPortal.LOGGER.info("未配置 public_url：部署 CaihongCity-Website 后请填它的对外地址，"
                    + "验证链接与 /caihong chat url 会用这个地址");
        }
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
            if (path.equals("/api/pair")) {
                pair(ex);
                return;
            }
            if (path.equals("/api/recover")) {
                recover(ex);
                return;
            }
            if (path.equals("/api/reset")) {
                reset(ex);
                return;
            }
            if (path.equals("/api/sessions")) {
                sessionsApi(ex);
                return;
            }
            if (path.equals("/api/sessions/revoke")) {
                sessionRevoke(ex, false);
                return;
            }
            if (path.equals("/api/sessions/revoke-others")) {
                sessionRevoke(ex, true);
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
        final JsonObject pairing = new JsonObject();
        pairing.addProperty("enabled", codes != null);
        pairing.addProperty("codeTtlSeconds", config.pairingCodeTtlSeconds());
        out.add("pairing", pairing);
        out.addProperty("registrationEnabled", provider.available() || codes != null);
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
        final String token = sessions.create(UUID.fromString(account.get().uuid()), account.get().name(),
                ip, header(ex, "User-Agent")).token();
        ex.getResponseHeaders().set("Set-Cookie", cookie(token, config.sessionDays() * 86_400));
        final JsonObject out = ok();
        out.addProperty("name", account.get().name());
        json(ex, 200, out);
    }

    /**
     * {@code POST /api/pair {code, password}}：用游戏内登录码建号或重设密码，并当场发会话。
     *
     * <p>码由 {@code /account code} 发、绑定 UUID，所以网页侧无法指定「我要注册成谁」；
     * 码一次性、按 IP 限错。已有账号时按「重设密码」处理：吊销旧会话 + 换新密码。</p>
     */
    private void pair(HttpExchange ex) throws IOException {
        if (!post(ex)) {
            json(ex, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(ex)) {
            json(ex, 403, error("请求来源不合法"));
            return;
        }
        if (codes == null) {
            json(ex, 503, error("服务器没有开启游戏内登录码（pairing.enabled=false）"));
            return;
        }
        final String ip = ex.getRemoteAddress().getAddress().getHostAddress();
        final String key = ip + "|pair";
        if (tooMany(pairFails, key, config.pairingMaxAttempts(), config.pairingWindowSeconds())) {
            json(ex, 429, error("登录码试错次数太多，请 " + retryHint(config.pairingWindowSeconds()) + "后再试"));
            return;
        }
        final JsonObject body = body(ex);
        final String raw = body.has("code") ? body.get("code").getAsString().trim() : "";
        final String password = body.has("password") ? body.get("password").getAsString() : "";
        if (password.length() < config.minPasswordLength() || password.length() > 64) {
            json(ex, 400, error("密码长度需要在 " + config.minPasswordLength() + "–64 个字符之间"));
            return;
        }
        final CodeStore.Redeemed redeemed = codes.redeem(raw);
        if (redeemed.result() != CodeStore.Result.OK) {
            recordFail(pairFails, key, config.pairingWindowSeconds());
            json(ex, 401, error(redeemed.result() == CodeStore.Result.EXPIRED
                    ? "登录码已过期，请回游戏重新输入 /account code"
                    : "登录码无效或已经用过，请回游戏重新输入 /account code"));
            return;
        }
        pairFails.remove(key);
        final UUID uuid = redeemed.uuid();
        if (password.equalsIgnoreCase(redeemed.name())) {
            json(ex, 400, error("密码不能和角色名相同，请回游戏重新输入 /account code 再来一次"));
            return;
        }
        final PasswordHash.Record hash = PasswordHash.create(password);
        final boolean existing = accounts.exists(uuid);
        if (existing) {
            if (!accounts.changePassword(uuid, hash)) {
                json(ex, 500, error("重设密码失败，请稍后再试"));
                return;
            }
            sessions.revokeAll(uuid);
        } else if (!accounts.create(uuid, redeemed.name(), hash, "pairing")) {
            json(ex, 409, error("该角色或名字已经被占用，请联系管理员"));
            return;
        }
        final String recovery = issueRecovery(uuid);
        final String token = sessions.create(uuid, redeemed.name(), ip, header(ex, "User-Agent")).token();
        ex.getResponseHeaders().set("Set-Cookie", cookie(token, config.sessionDays() * 86_400));
        CaihongPortal.LOGGER.info("网页登录码已使用：{}（{}）{}", redeemed.name(), uuid,
                existing ? "，重设了密码" : "，新建账号");
        final JsonObject out = ok();
        out.addProperty("name", redeemed.name());
        out.addProperty("uuid", uuid.toString());
        out.addProperty("mode", existing ? "reset" : "create");
        out.addProperty("recoveryCode", recovery);
        json(ex, 200, out);
    }

    private void logout(HttpExchange ex) throws IOException {
        sessions.revoke(Portal.cookie(ex));
        ex.getResponseHeaders().set("Set-Cookie", Portal.COOKIE + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0");
        json(ex, 200, ok());
    }

    /** 换发恢复码：生成明文、只把摘要写进账号文件，明文交给调用方显示一次。 */
    private String issueRecovery(UUID uuid) {
        final String code = RecoveryCodes.generate();
        accounts.setRecovery(uuid, RecoveryCodes.hash(code, config.pairingSecret()));
        return code;
    }

    private static String header(HttpExchange ex, String name) {
        final String value = ex.getRequestHeaders().getFirst(name);
        return value == null ? "" : value;
    }

    /**
     * {@code POST /api/recover {name, code, password}}：用恢复码找回账号（忘了口令、又进不了游戏）。
     *
     * <p>恢复码是长期凭据，所以这里做三件事：校验用常数时间比较、失败按「IP + 账号名」限次、
     * 成功后**吊销全部会话**并**换发新恢复码**（旧码立即失效，防止被人偷偷留着）。</p>
     */
    private void recover(HttpExchange ex) throws IOException {
        if (!post(ex)) {
            json(ex, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(ex)) {
            json(ex, 403, error("请求来源不合法"));
            return;
        }
        final String ip = ex.getRemoteAddress().getAddress().getHostAddress();
        final JsonObject body = body(ex);
        final String name = body.has("name") ? body.get("name").getAsString().trim() : "";
        final String code = body.has("code") ? body.get("code").getAsString().trim() : "";
        final String password = body.has("password") ? body.get("password").getAsString() : "";
        if (name.isEmpty() || code.isEmpty()) {
            json(ex, 400, error("请填写游戏名和恢复码"));
            return;
        }
        if (password.length() < config.minPasswordLength() || password.length() > 64) {
            json(ex, 400, error("密码长度需要在 " + config.minPasswordLength() + "–64 个字符之间"));
            return;
        }
        final String key = ip + "|recover|" + name.toLowerCase(java.util.Locale.ROOT);
        if (tooMany(recoverFails, key, config.pairingMaxAttempts(), config.pairingWindowSeconds())) {
            json(ex, 429, error("恢复码试错次数太多，请 " + retryHint(config.pairingWindowSeconds()) + "后再试"));
            return;
        }
        final var found = accounts.byName(name);
        // 找不到账号也报同一句话：不要让人靠提示语区分「有没有这个账号」
        if (found.isEmpty()) {
            recordFail(recoverFails, key, config.pairingWindowSeconds());
            json(ex, 401, error("游戏名或恢复码不正确"));
            return;
        }
        final AccountStore.Account account = found.get();
        if (account.recovery() == null || account.recovery().isEmpty()) {
            json(ex, 400, error("这个账号还没有恢复码：请在游戏内输入 /account recover 领取一个"));
            return;
        }
        if (!RecoveryCodes.matches(code, account.recovery(), config.pairingSecret())) {
            recordFail(recoverFails, key, config.pairingWindowSeconds());
            json(ex, 401, error("游戏名或恢复码不正确"));
            return;
        }
        if (password.equalsIgnoreCase(account.name())) {
            json(ex, 400, error("密码不能和角色名相同，请换一个"));
            return;
        }
        recoverFails.remove(key);
        final UUID uuid = UUID.fromString(account.uuid());
        if (!accounts.changePassword(uuid, PasswordHash.create(password))) {
            json(ex, 500, error("重设密码失败，请稍后再试"));
            return;
        }
        sessions.revokeAll(uuid);
        final String recovery = issueRecovery(uuid);
        final String token = sessions.create(uuid, account.name(), ip, header(ex, "User-Agent")).token();
        ex.getResponseHeaders().set("Set-Cookie", cookie(token, config.sessionDays() * 86_400));
        CaihongPortal.LOGGER.info("用恢复码重设了网页密码：{}（{}）", account.name(), uuid);
        final JsonObject out = ok();
        out.addProperty("name", account.name());
        out.addProperty("uuid", uuid.toString());
        out.addProperty("recoveryCode", recovery);
        json(ex, 200, out);
    }

    /**
     * {@code POST /api/reset {code, password}}：用管理员发的重置码改密。
     *
     * <p>重置码只是**一次性的密码修改权**，不建号、不发会话以外的任何权限；
     * 玩家改完会拿到一份新的恢复码，管理员手里的码当场作废。</p>
     */
    private void reset(HttpExchange ex) throws IOException {
        if (!post(ex)) {
            json(ex, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(ex)) {
            json(ex, 403, error("请求来源不合法"));
            return;
        }
        if (codes == null) {
            json(ex, 503, error("服务器关闭了游戏内登录码，管理员重置码也不可用"));
            return;
        }
        final String ip = ex.getRemoteAddress().getAddress().getHostAddress();
        final String key = ip + "|reset";
        if (tooMany(resetFails, key, config.pairingMaxAttempts(), config.pairingWindowSeconds())) {
            json(ex, 429, error("重置码试错次数太多，请 " + retryHint(config.pairingWindowSeconds()) + "后再试"));
            return;
        }
        final JsonObject body = body(ex);
        final String raw = body.has("code") ? body.get("code").getAsString().trim() : "";
        final String password = body.has("password") ? body.get("password").getAsString() : "";
        if (password.length() < config.minPasswordLength() || password.length() > 64) {
            json(ex, 400, error("密码长度需要在 " + config.minPasswordLength() + "–64 个字符之间"));
            return;
        }
        final CodeStore.Redeemed redeemed = codes.redeem(raw);
        if (redeemed.result() != CodeStore.Result.OK || redeemed.purpose() != CodeStore.Purpose.RESET) {
            recordFail(resetFails, key, config.pairingWindowSeconds());
            json(ex, 401, error(redeemed.result() == CodeStore.Result.EXPIRED
                    ? "重置码已过期，请让管理员重新执行 /account reset"
                    : "重置码无效或已经用过，请让管理员重新执行 /account reset"));
            return;
        }
        resetFails.remove(key);
        final UUID uuid = redeemed.uuid();
        final var target = accounts.byUuid(uuid);
        if (target.isEmpty()) {
            json(ex, 409, error("这个重置码对应的账号还不存在，请让管理员确认一下"));
            return;
        }
        final String name = target.get().name();
        if (password.equalsIgnoreCase(name)) {
            json(ex, 400, error("密码不能和角色名相同，请换一个"));
            return;
        }
        if (!accounts.changePassword(uuid, PasswordHash.create(password))) {
            json(ex, 500, error("重设密码失败，请稍后再试"));
            return;
        }
        sessions.revokeAll(uuid);
        final String recovery = issueRecovery(uuid);
        final String token = sessions.create(uuid, name, ip, header(ex, "User-Agent")).token();
        ex.getResponseHeaders().set("Set-Cookie", cookie(token, config.sessionDays() * 86_400));
        CaihongPortal.LOGGER.info("管理员重置码已使用：{}（{}）", name, uuid);
        final JsonObject out = ok();
        out.addProperty("name", name);
        out.addProperty("uuid", uuid.toString());
        out.addProperty("recoveryCode", recovery);
        json(ex, 200, out);
    }

    /** {@code GET /api/sessions}：当前账号的登录设备列表（最近的在前，标出当前这台）。 */
    private void sessionsApi(HttpExchange ex) throws IOException {
        final SessionStore.Session me = Portal.session(ex);
        if (me == null) {
            json(ex, 401, error("请先登录"));
            return;
        }
        final JsonArray items = new JsonArray();
        for (SessionStore.View v : sessions.list(me.uuid(), Portal.cookie(ex))) {
            final JsonObject o = new JsonObject();
            o.addProperty("id", v.id());
            o.addProperty("created", v.created());
            o.addProperty("seen", v.seen());
            o.addProperty("expiresAt", v.expiresAt());
            o.addProperty("ip", v.ip());
            o.addProperty("ua", v.ua());
            o.addProperty("current", v.current());
            items.add(o);
        }
        final JsonObject out = ok();
        out.addProperty("count", items.size());
        out.add("items", items);
        json(ex, 200, out);
    }

    /**
     * 退出某台设备（{@code revoke=true} 时退出除当前以外的全部）。
     *
     * <p>拿不到别人的会话：所有操作都限定在「当前登录账号自己的」会话里，
     * 而且只能按对外短 id 操作，短 id 无法反推 token。</p>
     */
    private void sessionRevoke(HttpExchange ex, boolean others) throws IOException {
        if (!post(ex)) {
            json(ex, 405, error("只接受 POST"));
            return;
        }
        if (!sameOrigin(ex)) {
            json(ex, 403, error("请求来源不合法"));
            return;
        }
        final SessionStore.Session me = Portal.session(ex);
        if (me == null) {
            json(ex, 401, error("请先登录"));
            return;
        }
        final String token = Portal.cookie(ex);
        if (others) {
            final int n = sessions.revokeOthers(me.uuid(), token);
            final JsonObject out = ok();
            out.addProperty("revoked", n);
            json(ex, 200, out);
            return;
        }
        final JsonObject body = body(ex);
        final String id = body.has("id") ? body.get("id").getAsString().trim() : "";
        if (id.isEmpty()) {
            json(ex, 400, error("缺少设备 id"));
            return;
        }
        if (id.equalsIgnoreCase(sessions.idOf(token))) {
            json(ex, 400, error("要退出当前这台设备，请点「退出登录」"));
            return;
        }
        if (!sessions.revokeId(me.uuid(), id)) {
            json(ex, 404, error("没有这台设备（可能已经退出或已过期）"));
            return;
        }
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
        return tooMany(loginFails, key, config.loginMaxAttempts(), config.loginWindowSeconds());
    }

    private static boolean tooMany(Map<String, Fail> fails, String key, int max, int windowSeconds) {
        final Fail f = fails.get(key);
        if (f == null) {
            return false;
        }
        if (System.currentTimeMillis() - f.windowStart() > windowSeconds * 1_000L) {
            fails.remove(key);
            return false;
        }
        return f.count() >= max;
    }

    private String retryHint() {
        return retryHint(config.loginWindowSeconds());
    }

    private static String retryHint(int windowSeconds) {
        return windowSeconds % 60 == 0 ? (windowSeconds / 60) + " 分钟" : windowSeconds + " 秒";
    }

    private void recordFail(String key) {
        recordFail(loginFails, key, config.loginWindowSeconds());
    }

    private static void recordFail(Map<String, Fail> fails, String key, int windowSeconds) {
        fails.compute(key, (k, old) -> {
            final long now = System.currentTimeMillis();
            if (old == null || now - old.windowStart() > windowSeconds * 1_000L) {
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

    /**
     * CSRF 检查：带 Origin 的写请求必须来自本站。
     *
     * <p>同源判定接受三个候选：请求的 {@code Host}、代理传来的 {@code X-Forwarded-Host}、
     * 配置里 {@code public_url} 的主机名。第三个是给「网页端 Node 宿主反代」用的：
     * 那时浏览器看到的是网页端端口（或域名），而后端收到的 {@code Host} 已经是 127.0.0.1:8890。</p>
     */
    private boolean sameOrigin(HttpExchange ex) {
        final String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin == null) {
            return true;
        }
        try {
            final String authority = URI.create(origin).getAuthority();
            if (authority == null) {
                return false;
            }
            for (String candidate : new String[]{
                    ex.getRequestHeaders().getFirst("Host"),
                    ex.getRequestHeaders().getFirst("X-Forwarded-Host"),
                    config.publicUrl().isEmpty() ? null : URI.create(config.publicUrl()).getAuthority()}) {
                if (candidate != null && !candidate.isBlank() && candidate.equalsIgnoreCase(authority)) {
                    return true;
                }
            }
            return false;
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

    /** 「其他入口」列表：第三方模组注册的 + 配置里写的，自定义页可自行渲染。 */
    private void linksApi(HttpExchange ex) throws IOException {
        final JsonObject out = ok();
        out.add("links", linksJson());
        json(ex, 200, out);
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
}
