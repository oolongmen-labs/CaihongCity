package com.caihongcity.transit.tool;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code map/rmp/legend.json}：被标为「图例」的线路图元素。
 *
 * <p>图例元素照原样式画在图上，但<b>不参与绑定、不响应点击、不计入站数</b>。
 * 典型来源是 RMP 作品里自己画的图例（样例站标＋说明文字），导入时只与装饰端点相连的节点会自动标上；
 * 这里提供事后补标/取消，支持按 id 精确标和按矩形批量框选。</p>
 */
public final class Legend {

    private final ToolPaths paths;
    private final Set<String> keys = new LinkedHashSet<>();
    /** 被取消的自动图例（导入时标上的 legend 字段），取消记录单独存，避免重新导入又被标回来。 */
    private final Set<String> disable = new LinkedHashSet<>();

    public Legend(ToolPaths paths) {
        this.paths = paths;
    }

    public static Legend load(Path file) {
        final Legend legend = new Legend(null);
        if (!Io.exists(file)) {
            return legend;
        }
        final Map<String, Object> root = Json.parseObject(Io.read(file));
        final List<String> keys = Json.stringList(root, "keys");
        if (keys != null) {
            legend.keys.addAll(keys);
        }
        final List<String> disable = Json.stringList(root, "disable");
        if (disable != null) {
            legend.disable.addAll(disable);
        }
        return legend;
    }

    public boolean contains(String key) {
        return keys.contains(key);
    }

    public int size() {
        return keys.size();
    }

    public Set<String> keys() {
        return keys;
    }

    public Set<String> disabled() {
        return disable;
    }

    /** 自动标记是否被取消。 */
    public boolean isDisabled(String key) {
        return disable.contains(key);
    }

    public void write(Path file, String networkId) {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", 1);
        root.put("network", networkId == null ? "" : networkId);
        root.put("updatedAt", Io.now());
        root.put("keys", new ArrayList<>(keys));
        if (!disable.isEmpty()) {
            root.put("disable", new ArrayList<>(disable));
        }
        Io.write(file, Json.writePretty(root));
    }

    /* ================= 命令 ================= */

    public int run(String[] rest, PrintStream out) {
        final String sub = rest.length == 0 ? "list" : rest[0].toLowerCase();
        final Map<String, Object> network = readNetwork();
        if (network == null && !"clear".equals(sub) && !"list".equals(sub)) {
            out.println("还没有导入线路图：" + paths.networkFile());
            out.println("先 /caihongtransit import-rmp <存档.json>");
            return 2;
        }
        final List<Object> stations = network == null ? List.of() : list(network, "stations");
        final Legend stored = load(paths.legendFile());
        this.keys.clear();
        this.keys.addAll(stored.keys);
        this.disable.clear();
        this.disable.addAll(stored.disable);

        switch (sub) {
            case "list" -> {
                return list(out, stations);
            }
            case "add" -> {
                if (rest.length < 2) {
                    out.println("用法：legend add <节点id> [更多id…]");
                    return 2;
                }
                final List<String> ok = new ArrayList<>();
                final List<String> unknown = new ArrayList<>();
                for (int i = 1; i < rest.length; i++) {
                    final String key = rest[i].trim();
                    if (key.isEmpty()) {
                        continue;
                    }
                    if (byKey(stations, key) == null) {
                        unknown.add(key);
                        continue;
                    }
                    keys.add(key);
                    disable.remove(key);
                    ok.add(key);
                }
                save(network);
                out.println("已标为图例：" + ok.size() + " 个" + (ok.isEmpty() ? "" : " " + ok));
                if (!unknown.isEmpty()) {
                    out.println("找不到这些节点（未写入）：" + unknown);
                }
                out.println("当前图例共 " + keys.size() + " 个");
                return unknown.isEmpty() ? 0 : 1;
            }
            case "remove", "del", "unset" -> {
                if (rest.length < 2) {
                    out.println("用法：legend remove <节点id> [更多id…]");
                    return 2;
                }
                int removed = 0;
                int autoDisabled = 0;
                for (int i = 1; i < rest.length; i++) {
                    final String key = rest[i].trim();
                    if (keys.remove(key)) {
                        removed++;
                    }
                    final Map<String, Object> station = byKey(stations, key);
                    if (station != null && Boolean.TRUE.equals(station.get("legend"))) {
                        disable.add(key);
                        autoDisabled++;
                    }
                }
                save(network);
                out.println("已取消图例：" + removed + " 个手动标记，解除 " + autoDisabled + " 个自动标记");
                out.println("当前手动图例 " + keys.size() + " 个");
                return 0;
            }
            case "rect", "box" -> {
                if (rest.length < 5) {
                    out.println("用法：legend rect <x1> <y1> <x2> <y2>   框选范围内的图例节点");
                    return 2;
                }
                final double x1 = parse(rest[1]);
                final double y1 = parse(rest[2]);
                final double x2 = parse(rest[3]);
                final double y2 = parse(rest[4]);
                if (Double.isNaN(x1) || Double.isNaN(y1) || Double.isNaN(x2) || Double.isNaN(y2)) {
                    out.println("四个坐标都要是数字");
                    return 2;
                }
                final double minX = Math.min(x1, x2);
                final double maxX = Math.max(x1, x2);
                final double minY = Math.min(y1, y2);
                final double maxY = Math.max(y1, y2);

                final List<String> hit = new ArrayList<>();
                for (Object item : stations) {
                    if (!(item instanceof Map<?, ?> raw)) {
                        continue;
                    }
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> station = (Map<String, Object>) raw;
                    final String key = Json.string(station, "key", "");
                    if (key.isEmpty()) {
                        continue;
                    }
                    final double x = Json.number(station, "x", Double.NaN);
                    final double y = Json.number(station, "y", Double.NaN);
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }
                    if (x < minX || x > maxX || y < minY || y > maxY) {
                        continue;
                    }
                    keys.add(key);
                    disable.remove(key);
                    hit.add(display(station));
                }
                save(network);
                out.println("框选 " + round(minX) + "," + round(minY) + " → " + round(maxX) + "," + round(maxY)
                        + "：命中并标为图例 " + hit.size() + " 个");
                for (String name : hit) {
                    out.println("  + " + name);
                }
                if (hit.isEmpty()) {
                    out.println("（范围内没有节点；坐标是 RMP 画布坐标，可用 legend list 看现有节点位置）");
                }
                out.println("当前手动图例 " + keys.size() + " 个（导入时自动标记的另计，见 legend list）");
                return 0;
            }
            case "clear" -> {
                final int before = keys.size();
                keys.clear();
                disable.clear();
                save(network);
                out.println("已清空手动图例标记（原有 " + before + " 个），并恢复所有自动标记。");
                return 0;
            }
            default -> {
                out.println("未知子命令：" + sub);
                out.println("用法：legend list | add <id…> | remove <id…> | rect <x1> <y1> <x2> <y2> | clear");
                return 2;
            }
        }
    }

    private int list(PrintStream out, List<Object> stations) {
        final Set<String> auto = new LinkedHashSet<>();
        int disabledCount = 0;
        for (Object item : stations) {
            if (item instanceof Map<?, ?> raw && Boolean.TRUE.equals(raw.get("legend"))) {
                final String key = String.valueOf(raw.get("key"));
                if (disable.contains(key)) {
                    disabledCount++;
                } else {
                    auto.add(key);
                }
            }
        }
        final Set<String> all = new LinkedHashSet<>(auto);
        all.addAll(keys);
        out.println("图例元素：" + all.size() + " 个（自动 " + auto.size() + " + 手动 " + keys.size()
                + (disabledCount > 0 ? "，已解除 " + disabledCount : "") + "）");
        for (String key : all) {
            final String tag = auto.contains(key) && keys.contains(key) ? "[自动+手动]"
                    : auto.contains(key) ? "[自动]" : "[手动]";
            final Map<String, Object> station = byKey(stations, key);
            if (station == null) {
                out.println("  " + tag + " " + key + "  （network.json 里没有这个节点）");
                continue;
            }
            final List<String> names = Json.stringList(station, "names");
            out.println("  " + tag + " " + key + "  " + (names == null || names.isEmpty() ? "(无名)" : names.get(0))
                    + "  @ " + round(Json.number(station, "x", 0)) + "," + round(Json.number(station, "y", 0)));
        }
        out.println("提示：rect <x1> <y1> <x2> <y2> 可以按矩形批量框选。");
        return 0;
    }

    private void save(Map<String, Object> network) {
        paths.ensureDirectories();
        final String id = network == null ? "" : Json.string(network, "id", "");
        write(paths.legendFile(), id);
    }

    private Map<String, Object> readNetwork() {
        if (!Io.exists(paths.networkFile())) {
            return null;
        }
        try {
            return Json.parseObject(Io.read(paths.networkFile()));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static List<Object> list(Map<String, Object> map, String key) {
        final List<Object> value = Json.list(map, key);
        return value == null ? List.of() : value;
    }

    private static Map<String, Object> byKey(List<Object> stations, String key) {
        for (Object item : stations) {
            if (!(item instanceof Map<?, ?> raw)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            final Map<String, Object> station = (Map<String, Object>) raw;
            if (key.equals(Json.string(station, "key", ""))) {
                return station;
            }
        }
        return null;
    }

    private static String display(Map<String, Object> station) {
        final List<String> names = Json.stringList(station, "names");
        return Json.string(station, "key", "?") + " " + (names == null || names.isEmpty() ? "" : names.get(0));
    }

    private static double parse(String raw) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    private static String round(double value) {
        return String.valueOf(Math.round(value * 10.0) / 10.0);
    }
}
