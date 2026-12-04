package com.caihongcity.transit.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 支持的 RMP 车站样式与降级规则。
 *
 * <p>只覆盖 7 个体系（北上广深、香港、重庆、JR）共 16 个 style id。
 * RMP 原生的其它样式一律走「同体系近似 → 副方案 → 通用」。</p>
 */
public final class Styles {

    /** 一个样式的能力声明。{@code needsTransfer} 为真时，缺 transfer 要先尝试推导，再降级。 */
    public record Style(String id, String family, String label, boolean interchange, boolean needsSecondaryNames) {
    }

    /** 副方案：元素需求最少的三种，只需要 names（胶囊额外要一个可推导的 transfer）。 */
    public static final List<String> FALLBACKS = List.of("generic-dot", "generic-capsule", "generic-ring");

    public static final String DEFAULT_FALLBACK = "generic-capsule";

    /** family 顺序即网页下拉的顺序。 */
    public static final Map<String, String> FAMILY_LABELS = new LinkedHashMap<>();

    private static final Map<String, Style> ALL = new LinkedHashMap<>();

    static {
        FAMILY_LABELS.put("auto", "自动（按 style id 原样）");
        FAMILY_LABELS.put("shanghai", "上海");
        FAMILY_LABELS.put("beijing", "北京");
        FAMILY_LABELS.put("guangzhou", "广州");
        FAMILY_LABELS.put("hongkong", "香港");
        FAMILY_LABELS.put("chongqing", "重庆");
        FAMILY_LABELS.put("jr", "JR");
        FAMILY_LABELS.put("shenzhen", "深圳（自建）");

        add("shmetro-basic", "shanghai", "上海 · 普通", false, false);
        add("shmetro-basic-2020", "shanghai", "上海 · 普通 2020", false, false);
        add("shmetro-int", "shanghai", "上海 · 换乘", true, false);
        add("shmetro-osysi", "shanghai", "上海 · 老式", false, false);
        add("shanghai-sub-rwy", "shanghai", "上海 · 市域铁路", false, false);

        add("bjsubway-basic", "beijing", "北京 · 普通", false, false);
        add("bjsubway-int", "beijing", "北京 · 换乘", true, false);

        add("gzmtr-basic", "guangzhou", "广州 · 普通", false, false);
        add("gzmtr-int", "guangzhou", "广州 · 换乘", true, false);
        add("gzmtr-int-2024", "guangzhou", "广州 · 换乘 2024", true, true);

        add("mtr", "hongkong", "香港 · 港铁", true, false);

        add("chongqingrt-basic", "chongqing", "重庆 · 普通", false, false);
        add("chongqingrt-int", "chongqing", "重庆 · 换乘", true, false);
        add("chongqingrt-basic-2021", "chongqing", "重庆 · 普通 2021", false, false);
        add("chongqingrt-int-2021", "chongqing", "重庆 · 换乘 2021", true, false);

        add("jr-east-basic", "jr", "JR · 普通", false, false);
        add("jr-east-imp", "jr", "JR · 重要站", true, false);

        add("shenzhen-basic", "shenzhen", "深圳 · 普通（自建）", false, false);
        add("shenzhen-int", "shenzhen", "深圳 · 换乘（自建）", true, false);
    }

    private Styles() {
    }

    private static void add(String id, String family, String label, boolean interchange, boolean secondary) {
        ALL.put(id, new Style(id, family, label, interchange, secondary));
    }

    public static Style get(String id) {
        return id == null ? null : ALL.get(id);
    }

    public static boolean isSupported(String id) {
        return ALL.containsKey(id);
    }

    public static boolean isFallback(String id) {
        return FALLBACKS.contains(id);
    }

    public static List<Style> all() {
        return new ArrayList<>(ALL.values());
    }

    public static List<String> idsOf(String family) {
        final List<String> out = new ArrayList<>();
        for (Style style : ALL.values()) {
            if (style.family().equals(family)) {
                out.add(style.id());
            }
        }
        return out;
    }

    /** 样式注册表 {@code map/rmp/styles/index.json} 的默认内容。 */
    public static Map<String, Object> defaultIndex() {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", 1);
        root.put("_readme", "每一项都可增删。file 指向同目录下的样式文件（可省略，省略时用内置实现）；glyph 指向 glyphs/ 下的 SVG（可选）。");
        final List<Object> items = new ArrayList<>();
        for (Style style : ALL.values()) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", style.id());
            item.put("family", style.family());
            item.put("label", style.label());
            item.put("interchange", style.interchange());
            item.put("needsSecondaryNames", style.needsSecondaryNames());
            item.put("builtin", true);
            items.add(item);
        }
        root.put("styles", items);
        return root;
    }
}
