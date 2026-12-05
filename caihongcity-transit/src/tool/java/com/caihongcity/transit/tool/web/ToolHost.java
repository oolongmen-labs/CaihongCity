package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Json;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 扩展宿主与核心之间的唯一门面。
 *
 * <p>OPanel 扩展通过反射拿 {@link #instance()}，再调 {@link #handle(String, Object)} 把 Javalin
 * 的 {@code Context} 递进来。这里用反射读 {@code Context}，所以主模组不需要依赖 Javalin。</p>
 */
public final class ToolHost {

    private static volatile ToolHost instance;

    private final ToolService service;
    private final ToolRouter router;

    private ToolHost(ToolService service) {
        this.service = service;
        this.router = new ToolRouter(service);
    }

    public static ToolHost instance() {
        if (instance == null) {
            synchronized (ToolHost.class) {
                if (instance == null) {
                    instance = new ToolHost(ToolService.fromEnvironment());
                }
            }
        }
        return instance;
    }

    public ToolService service() {
        return service;
    }

    /**
     * @param route 扩展里注册的路由名，仅用于日志；真正的分发看 {@code ctx.path()}
     * @param ctx   Javalin 的 {@code Context}，按 Object 收，避免编译期依赖
     */
    public void handle(String route, Object ctx) {
        try {
            final String path = stripPrefix(string(ctx, "path"));
            final HttpRequest request = new HttpRequest(
                    method(ctx), path, query(ctx), Map.of(), body(ctx));
            final HttpResponse response = router.handle(request);
            write(ctx, response);
        } catch (RuntimeException e) {
            final HttpResponse response = HttpResponse.json(500,
                    Json.write(Map.of("ok", false, "error", String.valueOf(e.getMessage()))));
            write(ctx, response);
        }
    }

    private static String stripPrefix(String path) {
        if (path == null) {
            return "/";
        }
        int index = path.indexOf("/api/extension/");
        if (index >= 0) {
            final int next = path.indexOf('/', index + "/api/extension/".length());
            if (next >= 0) {
                return path.substring(next);
            }
            return "/";
        }
        if (path.startsWith("/api/tool")) {
            return path.substring("/api/tool".length());
        }
        return path;
    }

    private static String method(Object ctx) {
        final Object value = invoke(ctx, "method");
        return value == null ? "GET" : value.toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> query(Object ctx) {
        final Object value = invoke(ctx, "queryParamMap");
        final Map<String, String> result = new LinkedHashMap<>();
        if (value instanceof Map<?, ?> map) {
            map.forEach((key, val) -> result.put(String.valueOf(key), String.valueOf(val)));
        }
        return result;
    }

    private static byte[] body(Object ctx) {
        final Object value = invoke(ctx, "bodyAsBytes");
        return value instanceof byte[] bytes ? bytes : new byte[0];
    }

    private static void write(Object ctx, HttpResponse response) {
        try {
            ctx.getClass().getMethod("status", int.class).invoke(ctx, response.status());
            ctx.getClass().getMethod("contentType", String.class).invoke(ctx, response.contentType());
            response.headers().forEach((name, value) -> {
                try {
                    ctx.getClass().getMethod("header", String.class, String.class)
                            .invoke(ctx, name, value);
                } catch (ReflectiveOperationException ignored) {
                    // 响应头写不进去不影响主体
                }
            });
            ctx.getClass().getMethod("result", String.class)
                    .invoke(ctx, new String(response.body(), java.nio.charset.StandardCharsets.UTF_8));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("无法写回响应：" + e, e);
        }
    }

    private static Object invoke(Object target, String name) {
        try {
            final Method method = target.getClass().getMethod(name);
            return method.invoke(target);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static String string(Object target, String name) {
        final Object value = invoke(target, name);
        return value == null ? null : value.toString();
    }
}
