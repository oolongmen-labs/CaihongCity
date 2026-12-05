package com.caihongcity.transit.tool;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code import-rmp}：把 RMP 存档（graphology JSON）归一化成 {@code map/rmp/network.json}。
 *
 * <p>只做"读得准、归一化、能校验"，不做渲染。判车站的唯一依据是
 * {@code attributes[type].names} 是数组 —— RMP 里 45 种样式没有统一前缀，
 * 靠前缀判断会把 facilities / badge / text 节点误当成车站。</p>
 */
public final class ImportRmp {

    /** 一条边的颜色信息。 */
    private record LineColor(String city, String code, String fill, String text) {
    }

    private final ToolPaths paths;

    public ImportRmp(ToolPaths paths) {
        this.paths = paths;
    }

    /**
     * @return 进程退出码：0 成功，2 参数/文件问题
     */
    public int run(String fileArg, String id, boolean force, java.io.PrintStream out) {
        if (fileArg == null || fileArg.isBlank()) {
            out.println("用法：import-rmp <RMP 的 JSON 文件> [--id <名字>] [--force]");
            return 2;
        }
        final Path filePath = Path.of(fileArg).toAbsolutePath().normalize();
        if (!Io.exists(filePath)) {
            out.println("找不到文件：" + filePath);
            return 2;
        }
        final String networkId = normalizeId(id == null ? stripExtension(filePath.getFileName().toString()) : id);
        if (networkId == null) {
            out.println("--id 只允许小写字母、数字、下划线、连字符，且不超过 32 个字符");
            return 2;
        }

        final Map<String, Object> root;
        try {
            root = Json.parseObject(Io.read(filePath));
        } catch (RuntimeException e) {
            out.println("不是合法的 RMP 存档：" + e.getMessage());
            return 2;
        }
        final Map<String, Object> graph = Json.map(root, "graph");
        if (graph == null) {
            out.println("缺少 graph 节点，看起来不是 RMP 存档");
            return 2;
        }

        paths.ensureDirectories();
        if (Io.exists(paths.networkFile()) && !force) {
            out.println("已存在 " + paths.networkFile());
            out.println("如要覆盖请加 --force（覆盖前会自动备份）");
            return 2;
        }

        final List<Object> nodes = Json.list(graph, "nodes") == null ? List.of() : Json.list(graph, "nodes");
        final List<Object> edges = Json.list(graph, "edges") == null ? List.of() : Json.list(graph, "edges");

        final List<Object> stations = new ArrayList<>();
        final List<Object> lines = new ArrayList<>();
        final Set<String> stationKeys = new LinkedHashSet<>();
        final Map<String, Integer> unsupportedTypes = new LinkedHashMap<>();
        final Map<String, Integer> skippedNodeTypes = new LinkedHashMap<>();
        // 全部节点（车站 + 装饰 + 虚拟点 + 文本）：渲染器要照着 RMP 原样画，不能只画车站
        final List<Object> allNodes = new ArrayList<>();
        int unknownPathTypes = 0;

        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;

        for (Object raw : nodes) {
            if (!(raw instanceof Map<?, ?>)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            final Map<String, Object> node = (Map<String, Object>) raw;
            final Object attrRaw = node.get("attributes");
            if (!(attrRaw instanceof Map)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            final Map<String, Object> attributes = (Map<String, Object>) attrRaw;
            final double x = Json.number(attributes, "x", Double.NaN);
            final double y = Json.number(attributes, "y", Double.NaN);
            if (!Double.isNaN(x) && !Double.isNaN(y)) {
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }

            final String type = Json.string(attributes, "type", null);
            if (type == null) {
                continue;
            }
            final Map<String, Object> style = Json.map(attributes, type);
            final List<String> names = style == null ? null : Json.stringList(style, "names");
            final String key = Json.string(node, "key", null);

            final Map<String, Object> nodeEntry = new LinkedHashMap<>();
            nodeEntry.put("key", key != null ? key : "auto-" + allNodes.size());
            nodeEntry.put("x", x);
            nodeEntry.put("y", y);
            nodeEntry.put("type", type);
            nodeEntry.put("visible", Json.bool(attributes, "visible", true));
            nodeEntry.put("zIndex", Json.number(attributes, "zIndex", 0));
            nodeEntry.put("style", style == null ? new LinkedHashMap<>() : style);
            if (names != null && !names.isEmpty()) {
                nodeEntry.put("names", names);
            }

            if (names == null || names.isEmpty() || isDecorationType(type)) {
                // 装饰节点（线名号牌、虚拟点、文本、图片、填充块）不是车站，但**必须画出来**：
                // 图例、线名、方向标注全靠这些，而且虚拟点还可能是折线的拐点（画不出来区间就断了）
                skippedNodeTypes.merge(type, 1, Integer::sum);
                nodeEntry.put("station", false);
                allNodes.add(nodeEntry);
                continue;
            }

            final String stationKey = key != null ? key : "auto-" + stations.size();
            stationKeys.add(stationKey);

            if (!Styles.isSupported(type)) {
                unsupportedTypes.merge(type, 1, Integer::sum);
            }

            final Map<String, Object> station = new LinkedHashMap<>();
            station.put("key", stationKey);
            station.put("x", x);
            station.put("y", y);
            station.put("type", type);
            station.put("names", names);
            station.put("style", style);
            stations.add(station);

            nodeEntry.put("key", stationKey);
            nodeEntry.put("station", true);
            allNodes.add(nodeEntry);
        }

        for (Object raw : edges) {
            if (!(raw instanceof Map<?, ?>)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            final Map<String, Object> edge = (Map<String, Object>) raw;
            final Object attrRaw = edge.get("attributes");
            @SuppressWarnings("unchecked")
            final Map<String, Object> attributes = attrRaw instanceof Map ? (Map<String, Object>) attrRaw : new LinkedHashMap<>();
            final String from = Json.string(edge, "source", null);
            final String to = Json.string(edge, "target", null);
            if (from == null || to == null) {
                continue;
            }

            final String pathType = Json.string(attributes, "type", "simple");
            final String styleKey = Json.string(attributes, "style", "single-color");
            final Map<String, Object> styleAttr = Json.map(attributes, styleKey);
            final List<String> color = styleAttr == null ? null : Json.stringList(styleAttr, "color");
            final LineColor lineColor = color == null || color.size() < 3
                    ? null
                    : new LineColor(color.get(0), color.get(1), color.get(2), color.size() > 3 ? color.get(3) : "#fff");
            if (lineColor == null || lineColor.code() == null || lineColor.code().isBlank()) {
                // 没有线路代号的边（虚拟换乘、装饰线）不参与"经过线路"统计，但仍要画出来
                unknownPathTypes += 0;
            }

            final Map<String, Object> line = new LinkedHashMap<>();
            line.put("key", Json.string(edge, "key", "e-" + lines.size()));
            line.put("from", from);
            line.put("to", to);
            line.put("path", pathType);
            line.put("strokeStyle", styleKey);
            if (lineColor != null) {
                line.put("color", lineColor.fill());
                line.put("lineCode", lineColor.code());
                line.put("city", lineColor.city());
                line.put("textColor", lineColor.text());
            }
            line.put("geometry", attributes);
            line.put("type", pathType);
            final Map<String, Object> params = Json.map(attributes, pathType);
            line.put("params", params == null ? new LinkedHashMap<>() : params);
            line.put("visible", Json.bool(attributes, "visible", true));
            line.put("zIndex", Json.number(attributes, "zIndex", 0));
            line.put("parallelIndex", Json.number(attributes, "parallelIndex", -1));
            lines.add(line);
        }

        // 只有两端都是车站的边才算"线路图上的线"；带 virtual 的单独标出来，不参与 transfer 推导
        int danglingEdges = 0;
        for (Object item : lines) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> line = (Map<String, Object>) item;
            final boolean fromOk = stationKeys.contains(line.get("from"));
            final boolean toOk = stationKeys.contains(line.get("to"));
            final String stroke = String.valueOf(line.get("strokeStyle"));
            line.put("virtual", stroke.contains("virtual"));
            if (!fromOk || !toOk) {
                danglingEdges++;
            }
        }

        // RMP 画布底部常见「图例」：一个样例站点图标 + 样例站名，只与装饰/虚拟端点相连。
        // 它们带 names，会被当成车站，但既不在线网里也没有站间边 —— 在这里剔除，否则页面下方会飘一排孤点。
        final Map<String, Integer> degree = new HashMap<>();
        for (String k : stationKeys) {
            degree.put(k, 0);
        }
        for (Object item : lines) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> line = (Map<String, Object>) item;
            final Object from = line.get("from");
            final Object to = line.get("to");
            if (stationKeys.contains(from) && stationKeys.contains(to)) {
                degree.merge(String.valueOf(from), 1, Integer::sum);
                degree.merge(String.valueOf(to), 1, Integer::sum);
            }
        }
        final List<Object> warnings = new ArrayList<>();

        // 图例样例不做删除：它们是作品里画出来的图例图形，删掉会让图缺一块。
        // 只打上 legend 标记 —— 渲染器照原样式画，但不绑定、不响应点击、不计入站数。
        final List<String> legendNames = new ArrayList<>();
        for (Object item : stations) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> station = (Map<String, Object>) item;
            final String stationKey = String.valueOf(station.get("key"));
            if (degree.getOrDefault(stationKey, 0) > 0) {
                continue;
            }
            station.put("legend", true);
            for (Object nodeItem : allNodes) {
                if (nodeItem instanceof Map<?, ?> nm && stationKey.equals(nm.get("key"))) {
                    ((Map<String, Object>) nm).put("legend", true);
                }
            }
            final List<String> names = Json.stringList(station, "names");
            legendNames.add(names == null || names.isEmpty() ? stationKey : names.get(0));
        }
        if (!legendNames.isEmpty()) {
            warnings.add("有 " + legendNames.size() + " 个节点不与任何车站相连，已自动标为图例（不可绑定、不可点击）：" + legendNames
                    + "；如其中确实有真车站，用 legend remove 取消并用 RMP 补一条站间边");
        }

        // 画布按「车站 + 图例」算：图例是作品的一部分，不能裁到画面外；装饰节点（文字/色块）仍不参与
        boolean anyStation = false;
        minX = Double.MAX_VALUE;
        minY = Double.MAX_VALUE;
        maxX = -Double.MAX_VALUE;
        maxY = -Double.MAX_VALUE;
        for (Object item : stations) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> station = (Map<String, Object>) item;
            final double x = Json.number(station, "x", Double.NaN);
            final double y = Json.number(station, "y", Double.NaN);
            if (Double.isNaN(x) || Double.isNaN(y)) {
                continue;
            }
            anyStation = true;
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
        if (!anyStation) {
            minX = 0;
            minY = 0;
            maxX = 0;
            maxY = 0;
        }
        minX -= 60;
        minY -= 60;
        maxX += 60;
        maxY += 60;

        final Map<String, Object> bounds = new LinkedHashMap<>();
        bounds.put("minX", round(minX));
        bounds.put("minY", round(minY));
        bounds.put("maxX", round(maxX));
        bounds.put("maxY", round(maxY));
        bounds.put("width", round(maxX - minX));
        bounds.put("height", round(maxY - minY));

        if (!unsupportedTypes.isEmpty()) {
            warnings.add("有 " + unsupportedTypes.size() + " 种车站样式不在支持列表内，将按「同体系近似 → 副方案」渲染：" + unsupportedTypes);
        }
        if (danglingEdges > 0) {
            warnings.add("有 " + danglingEdges + " 条边的端点不是车站（虚拟换乘或装饰线），不参与换乘计算");
        }

        final Map<String, Object> network = new LinkedHashMap<>();
        network.put("schema", 1);
        network.put("id", networkId);
        network.put("importedAt", Io.now());
        final Map<String, Object> sourceInfo = new LinkedHashMap<>();
        sourceInfo.put("app", "rmp");
        sourceInfo.put("version", Json.number(root, "version", 0));
        sourceInfo.put("file", filePath.getFileName() == null ? "" : filePath.getFileName().toString());
        sourceInfo.put("bytes", Io.size(filePath));
        network.put("source", sourceInfo);
        network.put("bounds", bounds);
        network.put("nodes", allNodes);
        network.put("stations", stations);
        network.put("edges", lines);
        final Map<String, Object> stats = new LinkedHashMap<>();
        int legendCount = 0;
        for (Object item : stations) {
            if (item instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("legend"))) {
                legendCount++;
            }
        }
        stats.put("stations", stations.size() - legendCount);
        stats.put("legend", legendCount);
        stats.put("edges", lines.size());
        stats.put("unsupportedStyles", unsupportedTypes);
        network.put("stats", stats);
        network.put("warnings", warnings);

        final Path backup = Io.backup(paths.networkFile());
        Io.write(paths.networkFile(), Json.writePretty(network));
        writeRegistry(networkId, stations.size() - legendCount, lines.size(), Json.number(root, "version", 0));
        if (!Io.exists(paths.stylesIndex())) {
            Io.write(paths.stylesIndex(), Json.writePretty(Styles.defaultIndex()));
        }

        out.println("已导入：" + filePath.getFileName());
        out.println("  车站 " + (stations.size() - legendCount) + " 个"
                + (legendCount > 0 ? "（另有 " + legendCount + " 个图例元素，不绑定、不可点）" : "")
                + "，线 " + lines.size() + " 条，画布 "
                + round(maxX - minX) + " × " + round(maxY - minY));
        out.println("  输出 " + paths.networkFile());
        out.println("  注册表 " + paths.networkIndex());
        if (backup != null) {
            out.println("  旧文件已备份 " + backup);
        }
        for (Object warning : warnings) {
            out.println("  注意：" + warning);
        }
        out.println("下一步：/caihongtransit tool  起绑定工作台，或直接编辑 " + paths.bindingsFile());
        return 0;
    }

    private void writeRegistry(String id, int stationCount, int edgeCount, double sourceVersion) {
        final Map<String, Object> registry;
        if (Io.exists(paths.networkIndex())) {
            try {
                registry = Json.parseObject(Io.read(paths.networkIndex()));
            } catch (RuntimeException e) {
                // 注册表坏了就重建，别让它挡住导入
                return;
            }
        } else {
            registry = new LinkedHashMap<>();
            registry.put("schema", 1);
        }
        registry.put("current", id);
        final List<Object> networks = Json.list(registry, "networks") == null ? new ArrayList<>() : new ArrayList<>(Json.list(registry, "networks"));
        networks.removeIf(item -> item instanceof Map<?, ?> map && id.equals(map.get("id")));
        final Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", id);
        entry.put("file", "network.json");
        entry.put("stations", stationCount);
        entry.put("edges", edgeCount);
        entry.put("sourceVersion", sourceVersion);
        entry.put("importedAt", Io.now());
        networks.add(0, entry);
        registry.put("networks", networks);
        Io.write(paths.networkIndex(), Json.writePretty(registry));
    }

    /** RMP 里不是车站的节点类型：线名/号牌、纯文本、图片、设施、填充块、虚拟换乘点。 */
    private static boolean isDecorationType(String type) {
        if (type == null) {
            return true;
        }
        return type.endsWith("badge")
                || type.equals("text")
                || type.equals("i18n-text")
                || type.equals("facilities")
                || type.equals("image")
                || type.equals("fill")
                || type.equals("master")
                || type.equals("virtual")
                || type.endsWith("-text");
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static String stripExtension(String name) {
        final int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** 只留小写字母数字下划线连字符，长度 1–32；非法返回 {@code null}。 */
    static String normalizeId(String raw) {
        if (raw == null) {
            return null;
        }
        final String lower = raw.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
        final String trimmed = lower.replaceAll("^-+|-+$", "");
        if (trimmed.isEmpty() || trimmed.length() > 32) {
            return null;
        }
        return trimmed;
    }
}
