package com.caihongcity.portal.web;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 往页面里插东西的小工具：加 {@code <link>}、给 {@code <body>} 打页面标识。
 *
 * <p>门户自己的页面和反代过来的地图页都要用，所以抽出来避免两份实现走偏。</p>
 */
public final class HtmlInject {

    /** 门户自己那几张页面（大厅 / 登录 / 验证）的样式文件。 */
    public static final String CUSTOM_CSS = "/custom.css";
    /** 反代过来的地图页（dynmap / squaremap / MTR）单独一份，免得门户换肤把别人的页面也带跑。 */
    public static final String MAP_CSS = "/maps.css";

    private static final Pattern BODY = Pattern.compile("(?i)<body\\b([^>]*)>");
    private static final Pattern CLASS_ATTR = Pattern.compile("(?i)class\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern HEAD_END = Pattern.compile("(?i)</head\\s*>");

    private HtmlInject() {
    }

    /** 自定义样式标签；放在 {@code </head>} 前，排在页面自带样式之后，同权重下自然覆盖。 */
    public static String styleTag(String href) {
        return "<link rel=\"stylesheet\" href=\"" + href + "\">";
    }

    /** 把一段标签插到 {@code </head>} 前；没有 head 就放到最前面。 */
    public static String addToHead(String html, String html2) {
        final Matcher m = HEAD_END.matcher(html);
        if (m.find()) {
            return html.substring(0, m.start()) + html2 + "\n" + html.substring(m.start());
        }
        return html2 + "\n" + html;
    }

    /** 给 {@code <body>} 追加 class，例如 {@code cc-page cc-page-lobby}。 */
    public static String addBodyClass(String html, String classes) {
        final Matcher body = BODY.matcher(html);
        if (!body.find()) {
            return html;
        }
        final String attrs = body.group(1);
        final Matcher cls = CLASS_ATTR.matcher(attrs);
        final String newAttrs;
        if (cls.find()) {
            final String old = cls.group(1).trim();
            newAttrs = attrs.substring(0, cls.start(1)) + (old.isEmpty() ? classes : old + " " + classes)
                    + attrs.substring(cls.end(1));
        } else {
            newAttrs = attrs + " class=\"" + classes + "\"";
        }
        return html.substring(0, body.start()) + "<body" + newAttrs + ">" + html.substring(body.end());
    }
}