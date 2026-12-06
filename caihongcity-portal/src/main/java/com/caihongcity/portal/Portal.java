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
 * <p><b>不强制登录</b>：门户只提供会话与登录页，子模块自己决定页面是否要求登录。
 * 需要登录时调用 {@link #session(HttpExchange)}，为空就跳 {@link #loginUrl(String)}。</p>
 */
public final class Portal {

    /** 门户里展示的一个子模块。 */
    public record Module(String id, String title, String path) {
    }

    /** 子模块的请求处理器；session 可能为 null（匿名访问）。 */
    @FunctionalInterface
    public interface Handler {
        void handle(HttpExchange exchange, SessionStore.Session session) throws IOException;
    }

    public record Registration(String id, String title, String path, Handler handler) {
    }

    private static final List<Registration> MODULES = new CopyOnWriteArrayList<>();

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

    /** 注册一个子页面。{@code path} 建议以 / 开头、结尾也带 /，例如 {@code /map/}。 */
    public static void registerModule(String id, String title, String path, Handler handler) {
        MODULES.add(new Registration(id, title, path, handler));
        CaihongPortal.LOGGER.info("门户已注册子模块 {} → {}", id, path);
    }

    public static List<Module> modules() {
        return MODULES.stream().map(m -> new Module(m.id(), m.title(), m.path())).toList();
    }

    /** 当前请求的登录会话，未登录返回 null。 */
    public static SessionStore.Session session(HttpExchange exchange) {
        return sessions == null ? null : sessions.get(cookie(exchange));
    }

    /** 登录页地址，可带 next 回跳。 */
    public static String loginUrl(String next) {
        if (next == null || next.isBlank()) {
            return "/";
        }
        return "/?next=" + java.net.URLEncoder.encode(next, java.nio.charset.StandardCharsets.UTF_8);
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
