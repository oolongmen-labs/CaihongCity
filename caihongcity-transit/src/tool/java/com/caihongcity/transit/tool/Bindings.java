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

    /** 反向索引：游戏车站 id → 线路图节点 key。绑定是双射，两边各自唯一。 */
    private final Map<String, String> byMtrId = new TreeMap<>();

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
            bindings.putRaw(new Entry(
                    item.getKey(),
                    Json.string(value, "mtr", ""),
                    Json.string(value, "name", ""),
                    Json.string(value, "source", "manual"),
                    Json.bool(value, "locked", false),
                    Json.string(value, "updatedAt", "")));
        }
        bindings.reindex();
        return bindings;
    }

    /**
     * 写一条绑定。绑定是<b>一对一</b>的：同一个游戏车站已经被别的节点绑走时，
     * 先把旧的解掉（同一个节点改绑也走这里）。
     */
    /** 读盘时原样放入（不去重），多对一的老数据留给 {@link #validate} 报错、{@link #dedupeByMtr()} 修。 */
    private void putRaw(Entry entry) {
        entries.put(entry.rmpKey(), entry);
    }

    public void put(Entry entry) {
        final String previous = byMtrId.get(entry.mtrId());
        if (previous != null && !previous.equals(entry.rmpKey())) {
            entries.remove(previous);
        }
        final Entry old = entries.get(entry.rmpKey());
        if (old != null && old.mtrId() != null && !old.mtrId().equals(entry.mtrId())) {
            byMtrId.remove(old.mtrId());
        }
        entries.put(entry.rmpKey(), entry);
        if (entry.mtrId() != null && !entry.mtrId().isBlank()) {
            byMtrId.put(entry.mtrId(), entry.rmpKey());
        }
    }

    /** 解绑一个线路图节点。 */
    public Entry remove(String rmpKey) {
        final Entry old = entries.remove(rmpKey);
        if (old != null && old.mtrId() != null) {
            byMtrId.remove(old.mtrId());
        }
        return old;
    }

    /** 反向查：这个游戏车站绑到了哪个线路图节点。 */
    public String rmpOf(String mtrId) {
        return mtrId == null ? null : byMtrId.get(mtrId);
    }

    /** 按游戏车站解绑。 */
    public Entry removeByMtr(String mtrId) {
        final String key = rmpOf(mtrId);
        return key == null ? null : remove(key);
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

    /** 清空全部绑定（按站名重建前使用）。 */
    public void clear() {
        entries.clear();
        byMtrId.clear();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** 重建反向索引（文件里可能有多对一的老数据，按 key 顺序保留第一个）。 */
    private void reindex() {
        byMtrId.clear();
        for (Map.Entry<String, Entry> item : entries.entrySet()) {
            final Entry entry = item.getValue();
            if (entry.mtrId() == null || entry.mtrId().isBlank()) {
                continue;
            }
            final String kept = byMtrId.get(entry.mtrId());
            if (kept != null) {
                continue;
            }
            byMtrId.put(entry.mtrId(), entry.rmpKey());
        }
    }

    /** 修掉多对一：同一游戏车站只保留 key 序最前的一条，返回被解绑的节点。 */
    public List<String> dedupeByMtr() {
        final Map<String, String> seen = new TreeMap<>();
        final List<String> dropped = new ArrayList<>();
        final List<String> keys = new ArrayList<>(entries.keySet());
        for (String key : keys) {
            final Entry entry = entries.get(key);
            if (entry == null || entry.mtrId() == null || entry.mtrId().isBlank()) {
                continue;
            }
            final String kept = seen.get(entry.mtrId());
            if (kept != null) {
                entries.remove(key);
                dropped.add(key);
                continue;
            }
            seen.put(entry.mtrId(), key);
        }
        reindex();
        return dropped;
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
                issues.add(new Issue("error", "many-to-one",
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
