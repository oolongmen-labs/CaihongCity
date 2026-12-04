package com.caihongcity.transit.web;

import com.caihongcity.transit.config.TransitConfig;
import org.mtr.core.generated.WebserverResources;
import org.mtr.core.servlet.HttpResponseStatus;
import org.mtr.core.servlet.ServletBase;
import org.mtr.libraries.javax.servlet.AsyncContext;
import org.mtr.libraries.javax.servlet.http.HttpServlet;
import org.mtr.libraries.javax.servlet.http.HttpServletRequest;
import org.mtr.libraries.javax.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;

/**
 * 接管 MTR 线路图首页（{@code /}）。
 *
 * <p>行为与 MTR 的 {@code Main$MainWebServlet} 同构：URI 去掉所有 "/" 得到资源名，空名换成
 * {@code index.html}，再从 {@code WebserverResources} 取内容。区别是首页文档按以下顺序决定：</p>
 * <ol>
 *   <li>主题目录里有 {@code index.html} → 整页替换；</li>
 *   <li>否则看 {@code config.json} 的 {@code default_page}：
 *       {@code builtin}（默认）用 jar 内置的彩虹市页面，{@code official} 用 MTR 原版页并注入 theme.css / theme.js；</li>
 *   <li>内置页面缺失时兜底回原版页。</li>
 * </ol>
 */
public final class ThemedMapServlet extends HttpServlet {

    private static final Logger LOGGER = LoggerFactory.getLogger("CaihongTransit");
    private static final String END_HEAD = "</head>";
    private static final String DEFAULT_DOCUMENT = "index.html";

    /** 上一次记录的页面来源，只在切换时打日志，避免每个请求刷屏。 */
    private static volatile String lastSource;

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) {
        AsyncContext context = null;
        try {
            context = request.startAsync();
            context.setTimeout(0);

            String relative = relativePath(request.getRequestURI());
            if (relative.isEmpty()) {
                relative = DEFAULT_DOCUMENT;
            }

            if (isDocument(relative)) {
                sendDocument(response, context);
                return;
            }

            final String content = WebserverResources.get(relative);
            if (content == null) {
                ServletBase.sendResponse(response, context, "..", "", HttpResponseStatus.REDIRECT);
            } else {
                ServletBase.sendResponse(response, context, content, ServletBase.getMimeType(relative), HttpResponseStatus.OK);
            }
        } catch (Throwable t) {
            LOGGER.error("处理线路图请求失败：{}", request.getRequestURI(), t);
            try {
                response.setStatus(500);
            } catch (Exception ignored) {
            }
            if (context != null) {
                try {
                    context.complete();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** 与 MTR 的 {@code WebServlet} 一致：URI 里所有 "/" 去掉，再去掉结尾的 "/"。 */
    private static String relativePath(String uri) {
        final String raw = uri == null ? "" : uri.replace("/", "");
        return raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
    }

    private static boolean isDocument(String relative) {
        return DEFAULT_DOCUMENT.equals(relative) || "a".equals(relative) || "aindex.html".equals(relative);
    }

    private void sendDocument(HttpServletResponse response, AsyncContext context) throws Exception {
        final byte[] body = buildDocument();
        response.setStatus(200);
        response.setContentType("text/html; charset=utf-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body);
        context.complete();
    }

    private static byte[] buildDocument() {
        final byte[] custom = ThemeFiles.read(DEFAULT_DOCUMENT);
        if (custom != null) {
            logSource("custom");
            return custom;
        }
        if (TransitConfig.get().defaultPage() == TransitConfig.DefaultPage.OFFICIAL) {
            logSource("official");
            return buildOfficialDocumentWithInjections();
        }
        final byte[] builtin = ThemeFiles.bundledPage();
        if (builtin != null) {
            logSource("builtin");
            return builtin;
        }
        LOGGER.warn("jar 内缺少内置页面，回落到 MTR 原版页面");
        logSource("official");
        return buildOfficialDocumentWithInjections();
    }

    private static void logSource(String source) {
        if (source.equals(lastSource)) {
            return;
        }
        lastSource = source;
        switch (source) {
            case "custom" -> LOGGER.info("线路图首页来源：自定义页面 {}", ThemeFiles.directory().resolve(DEFAULT_DOCUMENT));
            case "builtin" -> LOGGER.info("线路图首页来源：彩虹市交通内置页面（未检测到 map/index.html）");
            default -> LOGGER.info("线路图首页来源：MTR 原版页面（default_page = official）");
        }
    }

    /** 官方页面 + 自动追加的主题标签；没有任何主题文件时就是原样官方页面。 */
    static byte[] buildOfficialDocumentWithInjections() {
        final String html = WebserverResources.get(DEFAULT_DOCUMENT);
        if (html == null) {
            return new byte[0];
        }
        final StringBuilder extra = new StringBuilder();
        if (ThemeFiles.exists("theme.css")) {
            extra.append("<link rel=\"stylesheet\" href=\"/caihong/theme.css\">");
        }
        if (ThemeFiles.exists("theme.js")) {
            extra.append("<script src=\"/caihong/theme.js\" defer></script>");
        }
        if (extra.isEmpty()) {
            return html.getBytes(StandardCharsets.UTF_8);
        }
        final int head = html.indexOf(END_HEAD);
        final String injected = head < 0 ? html + extra : html.substring(0, head) + extra + html.substring(head);
        return injected.getBytes(StandardCharsets.UTF_8);
    }

    /** 供 {@link ThemeAssetServlet} 输出首页。 */
    static void writeDocument(HttpServletResponse response) throws Exception {
        response.setStatus(200);
        response.setContentType("text/html; charset=utf-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(buildDocument());
    }
}
