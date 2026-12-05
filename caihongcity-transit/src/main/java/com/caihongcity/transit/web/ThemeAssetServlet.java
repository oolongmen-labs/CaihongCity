package com.caihongcity.transit.web;

import org.mtr.libraries.javax.servlet.http.HttpServlet;
import org.mtr.libraries.javax.servlet.http.HttpServletRequest;
import org.mtr.libraries.javax.servlet.http.HttpServletResponse;

import java.io.OutputStream;

/** {@code /caihong/*}：主题目录的静态文件服务。 */
public final class ThemeAssetServlet extends HttpServlet {

    private static final String PREFIX = "/caihong/";

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) {
        final String uri = request.getRequestURI() == null ? "" : request.getRequestURI();
        String relative = uri.startsWith(PREFIX) ? uri.substring(PREFIX.length()) : "";
        if (relative.endsWith("/")) {
            relative = relative.substring(0, relative.length() - 1);
        }

        try {
            if (relative.isEmpty() || "index.html".equals(relative)) {
                ThemedMapServlet.writeDocument(response);
                return;
            }
            if (!isAllowed(relative)) {
                notFound(response);
                return;
            }
            final byte[] bytes = ThemeFiles.read(relative);
            if (bytes == null) {
                notFound(response);
                return;
            }
            response.setStatus(200);
            response.setContentType(ThemeFiles.contentType(relative));
            response.setHeader("Cache-Control", "no-cache");
            try (OutputStream out = response.getOutputStream()) {
                out.write(bytes);
            }
        } catch (Exception e) {
            notFound(response);
        }
    }

    /** 白名单：只放行主题相关内容，其余一律 404。 */
    private static boolean isAllowed(String relative) {
        // assets = 页面自己的资源；rmp = 标准线路图数据/渲染器/绑定（只读）；theme = 令牌与钩子
        if (relative.startsWith("assets/") || relative.startsWith("examples/")
                || relative.startsWith("rmp/") || relative.startsWith("theme/")) {
            return true;
        }
        return "theme.css".equals(relative) || "theme.js".equals(relative) || "priority.json".equals(relative);
    }

    private static void notFound(HttpServletResponse response) {
        try {
            response.setStatus(404);
            response.setContentType("text/plain; charset=utf-8");
            try (OutputStream out = response.getOutputStream()) {
                out.write("404".getBytes());
            }
        } catch (Exception ignored) {
        }
    }
}
