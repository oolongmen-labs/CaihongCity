package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.Json;
import com.caihongcity.transit.tool.ToolPaths;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 交路清单：两侧都整理成「有方向的有序站序」。
 *
 * <ul>
 *   <li><b>RMP 侧</b>：线路图文件里没有交路对象，只有 {@code edges}。这里按 {@code lineCode + color}
 *       归并成线，再连线成站链（项目里叫「检测线路」）。每条链拆成正向 / 反向两条交路，
 *       于是「往返」这个信息就有了；区间车、回库这种分不出来的，靠选起点截断来近似。</li>
 *   <li><b>MTR 侧</b>：直接用 {@code routes}，本身有序且带方向（{@code shang}/{@code xia}）。</li>
 * </ul>
 *
 * <p>两边的站序<b>不按站名匹配</b>，整条交路绑定只按下标对位。</p>
 */
public final class RouteCatalog {

    /** 一个停靠站。 */
    public record Stop(String key, String name) {
    }

    /** 一条有方向的交路。 */
    public record Line(String id, String side, String label, String code, String city, String color,
                       String direction, List<Stop> stops) {
    }

    private RouteCatalog() {
    }

    // ---------------- RMP 侧 ----------------

    public static List<Line> rmpLines(ToolPaths paths) {
        final List<Line> result = new ArrayList<>();
        if (!Io.exists(paths.networkFile())) {
            return result;
        }
        final Map<String, Object> root;
        try {
            root = Json.parseObject(Io.read(paths.networkFile()));
        } catch (RuntimeException e) {
            return result;
        }
        final Map<String, String> names = new LinkedHashMap<>();
        final List<Object> rawStations = Json.list(root, "stations");
        if (rawStations != null) {
            for (Object item : rawStations) {
                if (!(item instanceof Map<?, ?> map)) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                final Map<String, Object> station = (Map<String, Object>) map;
                final String key = Json.string(station, "key", "");
                if (key.isBlank()) {
                    continue;
                }
                final List<Object> stationNames = Json.list(station, "names");
                final String name = stationNames == null || stationNames.isEmpty()
                        ? key : String.valueOf(stationNames.get(0));
                names.put(key, name);
            }
        }

        // (lineCode, color) → 边
        final Map<String, List<String[]>> groups = new TreeMap<>();
        final Map<String, String> groupCode = new LinkedHashMap<>();
        final Map<String, String> groupCity = new LinkedHashMap<>();
        final Map<String, String> groupColor = new LinkedHashMap<>();
        final List<Object> rawEdges = Json.list(root, "edges");
        if (rawEdges != null) {
            for (Object item : rawEdges) {
                if (!(item instanceof Map<?, ?> map)) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                final Map<String, Object> edge = (Map<String, Object>) map;
                final String from = Json.string(edge, "from", "");
                final String to = Json.string(edge, "to", "");
                if (!names.containsKey(from) || !names.containsKey(to) || from.equals(to)) {
                    continue;
                }
                final String code = Json.string(edge, "lineCode", "").trim();
                final String color = Json.string(edge, "color", "").toLowerCase(Locale.ROOT);
                final String key = code + "\u0000" + color;
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(new String[]{from, to});
                groupCode.put(key, code);
                groupColor.put(key, color);
                groupCity.put(key, Json.string(edge, "city", ""));
            }
        }

        int lineIndex = 0;
        for (Map.Entry<String, List<String[]>> entry : groups.entrySet()) {
            final String key = entry.getKey();
            final Map<String, TreeSet<String>> adjacency = new LinkedHashMap<>();
            for (String[] edge : entry.getValue()) {
                adjacency.computeIfAbsent(edge[0], k -> new TreeSet<>()).add(edge[1]);
                adjacency.computeIfAbsent(edge[1], k -> new TreeSet<>()).add(edge[0]);
            }
            if (adjacency.isEmpty()) {
                continue;
            }
            final String code = groupCode.getOrDefault(key, "");
            final String color = groupColor.getOrDefault(key, "");
            final String city = groupCity.getOrDefault(key, "");
            for (List<String> chain : chains(adjacency)) {
                if (chain.size() < 2) {
                    continue;
                }
                final List<Stop> stops = new ArrayList<>();
                for (String stationKey : chain) {
                    stops.add(new Stop(stationKey, names.getOrDefault(stationKey, stationKey)));
                }
                final String lineName = displayLine(code, city, color);
                final List<Stop> reversed = new ArrayList<>(stops);
                Collections.reverse(reversed);
                result.add(new Line("rmp:" + lineIndex + ":f", "rmp",
                        lineName + " 正向 · " + stops.size() + " 站", code, city, color, "正向", stops));
                result.add(new Line("rmp:" + lineIndex + ":r", "rmp",
                        lineName + " 反向 · " + stops.size() + " 站", code, city, color, "反向", reversed));
                lineIndex++;
            }
        }
        return result;
    }

    /** MTR 的站名是「中文|English」两段，界面只留中文。 */
    private static String shortName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        final int bar = raw.indexOf('|');
        return bar > 0 ? raw.substring(0, bar) : raw;
    }

    private static String displayLine(String code, String city, String color) {
        final String base = code == null ? "" : code.trim();
        if (!base.isBlank() && !"other".equalsIgnoreCase(base)) {
            return base;
        }
        if (!code.isBlank()) {
            return "线路" + (color.isBlank() ? "" : " " + color);
        }
        return "未知线";
    }

    /**
     * 把一张（可能不连通、可能带环的）站网拆成若干条链。
     *
     * <p>优先从只连一个邻居的端点起步走到底；没有端点（整条环）时从字典序最小的站起走一圈。
     * 遇到分叉（度数 &gt; 2）只沿字典序最小的一条继续，其余分支会作为独立链另行输出，
     * 这样至少不会丢站。</p>
     */
    private static List<List<String>> chains(Map<String, TreeSet<String>> adjacency) {
        final List<List<String>> chains = new ArrayList<>();
        final Set<String> visited = new LinkedHashSet<>();
        for (String seed : adjacency.keySet()) {
            if (visited.contains(seed)) {
                continue;
            }
            // 先取出整个连通块，再挑一个端点起步，避免从中间站起步把链截成两半
            final List<String> component = new ArrayList<>();
            final List<String> queue = new ArrayList<>();
            queue.add(seed);
            visited.add(seed);
            while (!queue.isEmpty()) {
                final String node = queue.remove(queue.size() - 1);
                component.add(node);
                for (String neighbour : adjacency.getOrDefault(node, new TreeSet<>())) {
                    if (!visited.contains(neighbour)) {
                        visited.add(neighbour);
                        queue.add(neighbour);
                    }
                }
            }
            Collections.sort(component);
            String start = component.get(0);
            for (String node : component) {
                if (adjacency.getOrDefault(node, new TreeSet<>()).size() == 1) {
                    start = node;
                    break;
                }
            }
            final Set<String> inComponent = new LinkedHashSet<>(component);
            final List<String> chain = new ArrayList<>();
            final Set<String> walked = new LinkedHashSet<>();
            String previous = null;
            String current = start;
            while (current != null && inComponent.contains(current) && !walked.contains(current)) {
                chain.add(current);
                walked.add(current);
                String next = null;
                for (String candidate : adjacency.getOrDefault(current, new TreeSet<>())) {
                    if (candidate.equals(previous) || walked.contains(candidate)) {
                        continue;
                    }
                    next = candidate;
                    break;
                }
                previous = current;
                current = next;
            }
            // 环线走回起点时会被 walked 拦住，长度已经够了；分叉剩下的站补成独立链
            chains.add(chain);
            for (String node : component) {
                if (!walked.contains(node)) {
                    chains.add(new ArrayList<>(List.of(node)));
                }
            }
        }
        return chains;
    }

    // ---------------- MTR 侧 ----------------

    public static List<Line> mtrLines(List<Map<String, Object>> routes) {
        final List<Line> result = new ArrayList<>();
        for (Map<String, Object> route : routes) {
            final String id = Json.string(route, "id", "");
            if (id.isBlank()) {
                continue;
            }
            final List<Stop> stops = new ArrayList<>();
            final List<Object> rawStops = Json.list(route, "stations");
            if (rawStops != null) {
                for (Object item : rawStops) {
                    if (!(item instanceof Map<?, ?> map)) {
                        continue;
                    }
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> stop = (Map<String, Object>) map;
                    final String stopId = Json.string(stop, "id", "");
                    if (stopId.isBlank()) {
                        continue;
                    }
                    stops.add(new Stop(stopId, shortName(Json.string(stop, "name", stopId))));
                }
            }
            if (stops.isEmpty()) {
                continue;
            }
            final String rawName = Json.string(route, "name", id);
            final String[] parts = rawName.split("\\|");
            final String base = parts.length == 0 || parts[0].isBlank() ? rawName : parts[0].trim();
            final String tail = parts.length == 0 ? "" : parts[parts.length - 1].trim().toLowerCase(Locale.ROOT);
            final String direction = switch (tail) {
                case "shang", "up", "上行" -> "上行";
                case "xia", "down", "下行" -> "下行";
                case "loop", "环线" -> "环线";
                default -> "";
            };
            result.add(new Line("mtr:" + id, "mtr",
                    base + (direction.isBlank() ? "" : " " + direction) + " · " + stops.size() + " 站",
                    base, "", String.valueOf(route.getOrDefault("color", "")), direction, stops));
        }
        return result;
    }
}
