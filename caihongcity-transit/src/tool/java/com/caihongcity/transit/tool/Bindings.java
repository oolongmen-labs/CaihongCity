package com.caihongcity.transit.tool;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * {@code map/rmp/bindings.json}：唯一权威是「车站级」绑定 —— 线路图节点 → 游戏车站 id。
 *
 * <p>线不存绑定。整线批量绑定只是批量写站，所以不会出现「线绑定和站绑定打架」。</p>
 */
public final class Bindings {

    /** 一条绑定。 */
    public record Entry(String rmpKey, String mtrId, String name, String source, boolean locked, String updatedAt) {
    }

    /** 校验发现的问题。severity：error 会阻止写盘，warn/info 只提示。 */
    public record Issue(String severity, String code, String message) {
    }

    private final Map<String, Entry> entries = new TreeMap<>();

    public static Bindings empty() {
        return new Bindings();
    }

    public static Bindings load(Path file) {
        final Bindings bindings = new Bindings();
        if (!Io.exists(file)) {
            return bindings;
        }
        final Map<String, Object> root = Json.parseObject(Io.read(file));
        final Map<String, Object> stations = Json.map(root, "stations");
        if (stations == null) {
            return bindings;
        }
        for (Map.Entry<String, Object> item : stations.entrySet()) {
            if (!(item.getValue() instanceof Map<?, ?> raw)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            final Map<String, Object> value = (Map<String, Object>) raw;
            bindings.put(new Entry(
                    item.getKey(),
                    Json.string(value, "mtr", ""),
                    Json.string(value, "name", ""),
                    Json.string(value, "source", "manual"),
                    Json.bool(value, "locked", false),
                    Json.string(value, "updatedAt", "")));
        }
        return bindings;
    }

    public void put(Entry entry) {
        entries.put(entry.rmpKey(), entry);
    }

    public Entry get(String rmpKey) {
        return entries.get(rmpKey);
    }

    public Collection<Entry> all() {
        return entries.values();
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public void save(Path file) {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", 1);
        root.put("_readme", "rmpKey 是线路图节点 key；mtr 是游戏车站 id。source = manual | batch。locked = true 时批量绑定不会覆盖。");
        root.put("network", "network.json");
        root.put("updatedAt", Io.now());
        final Map<String, Object> stations = new LinkedHashMap<>();
        for (Entry entry : entries.values()) {
            final Map<String, Object> value = new LinkedHashMap<>();
            value.put("mtr", entry.mtrId());
            if (!entry.name().isEmpty()) {
                value.put("name", entry.name());
            }
            value.put("source", entry.source());
            if (entry.locked()) {
                value.put("locked", true);
            }
            value.put("updatedAt", entry.updatedAt().isEmpty() ? Io.now() : entry.updatedAt());
            stations.put(entry.rmpKey(), value);
        }
        root.put("stations", stations);
        Io.backup(file);
        Io.write(file, Json.writePretty(root));
    }

    /** 与线路图对账：指向不存在的节点、多对一、空 id。 */
    public List<Issue> validate(Set<String> networkStationKeys) {
        final List<Issue> issues = new ArrayList<>();
        final Map<String, List<String>> byMtrId = new TreeMap<>();
        for (Entry entry : entries.values()) {
            if (entry.mtrId() == null || entry.mtrId().isBlank()) {
                issues.add(new Issue("error", "empty-mtr", "线路图节点 " + entry.rmpKey() + " 的绑定是空的"));
                continue;
            }
            if (networkStationKeys != null && !networkStationKeys.contains(entry.rmpKey())) {
                issues.add(new Issue("error", "stale-key",
                        "绑定指向图上不存在的车站：" + entry.rmpKey() + "（换过线路图后旧绑定会变成这样）"));
            }
            byMtrId.computeIfAbsent(entry.mtrId(), key -> new ArrayList<>()).add(entry.rmpKey());
        }
        for (Map.Entry<String, List<String>> item : byMtrId.entrySet()) {
            if (item.getValue().size() > 1) {
                issues.add(new Issue("warn", "many-to-one",
                        "多对一：车站 " + item.getKey() + " 同时被 " + item.getValue().size()
                                + " 个线路图节点绑定（" + String.join(", ", item.getValue()) + "）"));
            }
        }
        return issues;
    }

    /** 名称归一化：小写、去空白、去结尾的「站」/ station。 */
    public static String normalizeName(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.toLowerCase(Locale.ROOT).replaceAll("\\s+", "").trim();
        while (value.endsWith("站")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.endsWith("station")) {
            value = value.substring(0, value.length() - "station".length());
        }
        return value;
    }

    /** 中英双比：任意一组归一化后相同即视作同名（决定折叠小字）。 */
    public static boolean sameName(String rmpName, String gameName) {
        if (rmpName == null || gameName == null) {
            return false;
        }
        final String[] rmpParts = rmpName.split("\\|");
        final String[] gameParts = gameName.split("\\|");
        for (String left : rmpParts) {
            for (String right : gameParts) {
                if (!left.isBlank() && normalizeName(left).equals(normalizeName(right))) {
                    return true;
                }
            }
        }
        return false;
    }
}
