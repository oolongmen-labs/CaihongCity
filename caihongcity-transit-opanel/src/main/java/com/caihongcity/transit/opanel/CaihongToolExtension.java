package com.caihongcity.transit.opanel;

import cn.opanel.api.Extension;
import cn.opanel.api.ExtensionLoad;
import cn.opanel.api.ExtensionUnload;
import cn.opanel.api.OPanelAPI;
import io.javalin.http.HandlerType;

import java.lang.reflect.Method;

/**
 * OPanel 扩展入口：把「线路图工具」挂进 OPanel 仪表板。
 *
 * <p>本类只做三件事：注册路由、把请求转给 {@code caihongcity-transit} 的 {@code ToolHost}、
 * 在模组缺失或版本过旧时给出可读的错误，而不是抛出 {@code NoClassDefFoundError} 白屏。</p>
 *
 * <p>为什么用反射：OPanel 的扩展类加载器以 {@code OPanelAPI.class.getClassLoader()} 为父，
 * Fabric 下通常能看到同一 Knot 加载器里的模组类；但这一假设随加载器实现变化，写死 import 会让
 * 整个扩展在类加载阶段就失败。反射只在一个地方，失败可降级。</p>
 */
@Extension
public final class CaihongToolExtension {

    private static final String HOST_CLASS = "com.caihongcity.transit.tool.web.ToolHost";
    private static final String EXT_ID = "caihongcity-tool";

    private OPanelAPI api;
    private Object host;

    @ExtensionLoad
    public void load(OPanelAPI api) {
        this.api = api;

        host = resolveHost();
        if (host == null) {
            api.logWarn("未找到 caihongcity-transit 的工具核心（" + HOST_CLASS + "）。"
                    + "请安装或升级 caihongcity-transit 模组；本页将只显示提示。");
        } else {
            api.logInfo("线路图工具已挂载到 OPanel：/panel/ext/" + EXT_ID + "/");
        }

        api.addHandler("state", HandlerType.GET, ctx -> forward("state", ctx));
        api.addHandler("revision", HandlerType.GET, ctx -> forward("revision", ctx));
        api.addHandler("files", HandlerType.GET, ctx -> forward("files", ctx));
        api.addHandler("files", HandlerType.PUT, ctx -> forward("files", ctx));
        api.addHandler("files/restore", HandlerType.POST, ctx -> forward("files/restore", ctx));
        api.addHandler("bindings", HandlerType.GET, ctx -> forward("bindings", ctx));
        api.addHandler("bindings", HandlerType.POST, ctx -> forward("bindings", ctx));
        api.addHandler("bindings", HandlerType.DELETE, ctx -> forward("bindings", ctx));
        api.addHandler("bindings/stations", HandlerType.GET, ctx -> forward("bindings/stations", ctx));
        api.addHandler("bindings/dedupe", HandlerType.POST, ctx -> forward("bindings/dedupe", ctx));
        api.addHandler("bindings/rebuild-by-name", HandlerType.POST, ctx -> forward("bindings/rebuild-by-name", ctx));
        api.addHandler("bindings/routes", HandlerType.GET, ctx -> forward("bindings/routes", ctx));
        api.addHandler("bindings/plan", HandlerType.POST, ctx -> forward("bindings/plan", ctx));
        api.addHandler("bindings/route", HandlerType.POST, ctx -> forward("bindings/route", ctx));
        api.addHandler("bindings/history", HandlerType.GET, ctx -> forward("bindings/history", ctx));
        api.addHandler("bindings/undo", HandlerType.POST, ctx -> forward("bindings/undo", ctx));
        api.addHandler("bindings/redo", HandlerType.POST, ctx -> forward("bindings/redo", ctx));
        api.addHandler("status", HandlerType.GET, ctx -> {
            ctx.status(200);
            ctx.contentType("application/json; charset=utf-8");
            ctx.result("{\"extension\":\"" + EXT_ID + "\",\"host\":\"" + (host == null ? "missing" : "ready")
                    + "\",\"opanel\":\"" + api.getOPanelVersion() + "\"}");
        });
    }

    @ExtensionUnload
    public void unload() {
        host = null;
        api = null;
    }

    /** 统一转发；按路由名分发到 ToolHost.handle(String, Object)。 */
    private void forward(String route, Object ctx) {
        if (host == null) {
            host = resolveHost();
        }
        if (host == null) {
            // 用原始字符串回应，避免依赖 Javalin 的 json 序列化配置
            invokeStatus(ctx, 503);
            invokeResult(ctx, "{\"error\":\"caihongcity-transit 未安装或版本过旧\"}");
            return;
        }
        try {
            Method handle = host.getClass().getMethod("handle", String.class, Object.class);
            handle.invoke(host, route, ctx);
        } catch (ReflectiveOperationException e) {
            api.logError("转发路由 " + route + " 失败：" + e);
            invokeStatus(ctx, 500);
            invokeResult(ctx, "{\"error\":\"internal\"}");
        }
    }

    /**
     * 找主模组里的 ToolHost。OPanel 的扩展类加载器只放行 {@code cn.opanel.api.*} 与 Javalin，
     * 对模组类不可见，所以要沿类加载器链（含 OPanel 自己的 coreClassLoader / apiClassLoader 字段）
     * 逐个试，最后再按 Fabric 的模组路径自建一个 URLClassLoader 兜底。
     */
    private static Object resolveHost() {
        for (ClassLoader loader : hostClassLoaders()) {
            try {
                Class<?> clazz = Class.forName(HOST_CLASS, true, loader);
                Method instance = clazz.getMethod("instance");
                Object host = instance.invoke(null);
                if (host != null) {
                    return host;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
                // 换下一个加载器
            }
        }
        return null;
    }

    private static java.util.List<ClassLoader> hostClassLoaders() {
        java.util.LinkedHashSet<ClassLoader> set = new java.util.LinkedHashSet<>();
        ClassLoader ctx = Thread.currentThread().getContextClassLoader();
        if (ctx != null) {
            set.add(ctx);
        }
        for (ClassLoader cl = CaihongToolExtension.class.getClassLoader(); cl != null; cl = cl.getParent()) {
            set.add(cl);
            set.addAll(loaderFields(cl));
        }
        ClassLoader apiLoader = OPanelAPI.class.getClassLoader();
        if (apiLoader != null) {
            set.add(apiLoader);
            set.addAll(loaderFields(apiLoader));
            for (ClassLoader cl = apiLoader.getParent(); cl != null; cl = cl.getParent()) {
                set.add(cl);
            }
        }
        ClassLoader base = apiLoader != null ? apiLoader : CaihongToolExtension.class.getClassLoader();
        set.addAll(fabricModLoader(base));
        return new java.util.ArrayList<>(set);
    }

    /** OPanel 的 ExtensionClassLoader 里藏着 apiClassLoader / coreClassLoader 两个字段，读出来一起试。 */
    private static java.util.List<ClassLoader> loaderFields(ClassLoader loader) {
        java.util.List<ClassLoader> out = new java.util.ArrayList<>();
        for (String name : new String[]{"coreClassLoader", "apiClassLoader", "parent"}) {
            try {
                java.lang.reflect.Field f = loader.getClass().getDeclaredField(name);
                f.setAccessible(true);
                Object v = f.get(loader);
                if (v instanceof ClassLoader) {
                    out.add((ClassLoader) v);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 字段不存在或无权限
            }
        }
        return out;
    }

    /** 兜底：用 FabricLoader 取本模组的 jar，建一个以 OPanel 核心加载器为父的 URLClassLoader。 */
    private static java.util.List<ClassLoader> fabricModLoader(ClassLoader parent) {
        java.util.List<ClassLoader> out = new java.util.ArrayList<>();
        try {
            Class<?> fl = Class.forName("net.fabricmc.loader.api.FabricLoader", true,
                    parent != null ? parent : CaihongToolExtension.class.getClassLoader());
            Object inst = fl.getMethod("getInstance").invoke(null);
            Object opt = fl.getMethod("getModContainer", String.class).invoke(inst, "caihongcity_transit");
            Object container = opt.getClass().getMethod("get").invoke(opt);
            Object origin = container.getClass().getMethod("getOrigin").invoke(container);
            @SuppressWarnings("unchecked")
            java.util.List<java.nio.file.Path> paths =
                    (java.util.List<java.nio.file.Path>) origin.getClass().getMethod("getPaths").invoke(origin);
            java.util.List<java.net.URL> urls = new java.util.ArrayList<>();
            for (java.nio.file.Path p : paths) {
                urls.add(p.toUri().toURL());
            }
            if (!urls.isEmpty()) {
                out.add(new java.net.URLClassLoader(urls.toArray(new java.net.URL[0]), parent));
            }
        } catch (ReflectiveOperationException | java.net.MalformedURLException | RuntimeException ignored) {
            // Fabric 不可用时（例如单元测试）直接跳过
        }
        return out;
    }

    /** 通过反射调 ctx.status(int) / ctx.result(String)，避免 import Javalin 具体类。 */
    private static void invokeStatus(Object ctx, int code) {
        try {
            ctx.getClass().getMethod("status", int.class).invoke(ctx, code);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private static void invokeResult(Object ctx, String body) {
        try {
            ctx.getClass().getMethod("result", String.class).invoke(ctx, body);
        } catch (ReflectiveOperationException ignored) {
        }
    }
}
