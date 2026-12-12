package com.caihongcity.portal;

import com.caihongcity.portal.account.AccountStore;
import com.caihongcity.portal.account.PendingStore;
import com.caihongcity.portal.account.SessionStore;
import com.caihongcity.portal.auth.VerificationProvider;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 给依赖模组用的门面：注册子页面、取当前登录会话。
 *
 * <p>登录页固定为 {@code /login}，大厅为 {@code /lobby}（{@code /} 也指向大厅）。
 * 门户<strong>不会</strong>替子页面拦截访客；需要登录的模块自己在处理器开头调用
 * {@link #ensureLogin(HttpExchange)}：未登录就 302 到 {@code /login?next=...}，登录成功后自动回到原地址。
 * 所有页面共用同一个会话 Cookie。</p>
 */
public final class Portal {

    /** 大厅地址。 */
    public static final String LOBBY_PATH = "/lobby";
    /** 登录地址。 */
    public static final String LOGIN_PATH = "/login";

    /** 门户里展示的一个子模块。{@code requiresLogin} 只用于页面上的「需登录」标记，不影响访问。 */
    public record Module(String id, String title, String path, boolean requiresLogin) {
    }

    /**
     * 门户首页上的一个外部入口：给「不挂在门户前缀下」的页面用，比如另一个模组自己监听的端口、
     * 或者完全外部的站点。
     *
     * @param url      {@code https://…} 绝对地址，或以 {@code /} 开头的站内路径
     * @param external 绝对地址为 true，页面会新标签打开
     */
    public record Link(String id, String title, String url, String description, boolean external) {
    }

    /** 子模块的请求处理器；session 可能为 null（匿名访问）。 */
    @FunctionalInterface
    public interface Handler {
        void handle(HttpExchange exchange, SessionStore.Session session) throws IOException;
    }

    /** {@code requiresLogin} 只是大厅角标；门户不拦截，想拦截请模块自己调 {@link #ensureLogin}。 */
    public record Registration(String id, String title, String path, boolean requiresLogin, Handler handler) {
    }

    private static final List<Registration> MODULES = new CopyOnWriteArrayList<>();
    private static final List<Link> LINKS = new CopyOnWriteArrayList<>();

    static PortalConfig config;
    static AccountStore accounts;
    static PendingStore pending;
    static SessionStore sessions;
    static VerificationProvider provider;

    public static final String COOKIE = "cc_portal";

    private Portal() {
    }

    static synchronized void init(PortalConfig config, AccountStore accounts, PendingStore pending,
                                  SessionStore sessions, VerificationProvider provider) {
        Portal.config = config;
        Portal.accounts = accounts;
        Portal.pending = pending;
        Portal.sessions = sessions;
        Portal.provider = provider;
    }

    /** 注册一个子页面，匿名可访问。{@code path} 建议以 / 开头、结尾也带 /，例如 {@code /map/}。 */
    public static void registerModule(String id, String title, String path, Handler handler) {
        registerModule(id, title, path, false, handler);
    }

    /**
     * 注册一个子页面。
     *
     * @param requiresLogin 仅为页面上的「需登录」角标，<strong>不会</strong>让门户拦截访客；
     *                      需要拦截的模块在处理器开头调用 {@link #ensureLogin(HttpExchange)} 自行判断
     */
    public static void registerModule(String id, String title, String path, boolean requiresLogin, Handler handler) {
        MODULES.add(new Registration(id, title, path, requiresLogin, handler));
        CaihongPortal.LOGGER.info("门户已注册子模块 {} → {}{}", id, path, requiresLogin ? "（需登录）" : "");
    }

    public static List<Module> modules() {
        return MODULES.stream().map(m -> new Module(m.id(), m.title(), m.path(), m.requiresLogin())).toList();
    }

    /**
     * 在门户首页加一个按钮，指向本模组自己的网址。适用于页面不在门户前缀下的情况
     * （例如模组自己监听的 {@code http://host:8888/}）。
     *
     * <p>只接受 {@code http://} / {@code https://} 绝对地址或站内 {@code /} 开头路径；
     * 其它形式（{@code javascript:}、{@code //host}、相对路径）一律拒绝并记 WARN，
     * 避免把门户首页变成跳板。同一个 {@code id} 重复注册时后注册的生效。</p>
     */
    public static void registerLink(String id, String title, String url) {
        registerLink(id, title, url, "");
    }

    public static void registerLink(String id, String title, String url, String description) {
        if (id == null || id.isBlank() || title == null || title.isBlank()) {
            CaihongPortal.LOGGER.warn("门户入口注册失败：id/title 不能为空");
            return;
        }
        final String target = url == null ? "" : url.trim();
        final boolean external;
        if (target.startsWith("https://") || target.startsWith("http://")) {
            external = true;
        } else if (target.startsWith("/") && !target.startsWith("//")) {
            external = false;
        } else {
            CaihongPortal.LOGGER.warn("门户入口 {} 的地址不合法，已忽略：{}", id, target);
            return;
        }
        LINKS.removeIf(l -> l.id().equals(id));
        LINKS.add(new Link(id, title, target, description == null ? "" : description, external));
        CaihongPortal.LOGGER.info("门户已注册入口 {} → {}{}", id, target, external ? "（外部）" : "");
    }

    public static List<Link> links() {
        return List.copyOf(LINKS);
    }

    /** 当前请求的登录会话，未登录返回 null。 */
    public static SessionStore.Session session(HttpExchange exchange) {
        return sessions == null ? null : sessions.get(cookie(exchange));
    }

    /** 登录页地址，带 next 回跳。next 只接受站内绝对路径。 */
    public static String loginUrl(String next) {
        if (!safeNext(next)) {
            return LOGIN_PATH;
        }
        return LOGIN_PATH + "?next=" + java.net.URLEncoder.encode(next, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** 站内相对路径校验：必须是 {@code /} 开头，且不是 {@code //host} 这种协议相对地址。 */
    public static boolean safeNext(String next) {
        return next != null && next.startsWith("/") && !next.startsWith("//") && !next.contains("\r") && !next.contains("\n");
    }

    /**
     * 需要登录的页面在入口调用一次（门户不会自动调用）：已登录返回 {@code true}；
     * 未登录时已写好 302 到登录页并回跳原地址，返回 {@code false}，调用方直接返回即可。
     */
    public static boolean ensureLogin(HttpExchange exchange) throws IOException {
        if (session(exchange) != null) {
            return true;
        }
        final String rawPath = exchange.getRequestURI().getRawPath();
        final String rawQuery = exchange.getRequestURI().getRawQuery();
        final String next = rawQuery == null || rawQuery.isEmpty() ? rawPath : rawPath + "?" + rawQuery;
        exchange.getResponseHeaders().set("Location", loginUrl(next));
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(302, -1);
        return false;
    }

    public static String cookie(HttpExchange exchange) {
        final String raw = exchange.getRequestHeaders().getFirst("Cookie");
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

    public static Registration match(String path) {
        Registration best = null;
        for (Registration m : MODULES) {
            if (path.startsWith(m.path()) && (best == null || m.path().length() > best.path().length())) {
                best = m;
            }
        }
        return best;
    }
}
