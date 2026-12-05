package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Bindings;
import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.Json;
import com.caihongcity.transit.tool.ToolPaths;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 网页端的绑定读写。约束仍然是「一对一」：一个线路图节点只能绑一个游戏车站，反之亦然。
 */
public final class BindingStore {

    private final ToolPaths paths;
    private final Revision revision;
    private final MtrApi mtr;

    public BindingStore(ToolPaths paths, Revision revision, MtrApi mtr) {
        this.paths = paths;
        this.revision = revision;
        this.mtr = mtr;
    }

    public synchronized Bindings load() {
        return Bindings.load(paths.bindingsFile());
    }

    public synchronized Map<String, Object> snapshot() {
        final Bindings bindings = load();
        final Set<String> networkKeys = networkStationKeys();
        final Map<String, String> names = networkStationNames();

        final List<Map<String, Object>> items = new ArrayList<>();
        for (Bindings.Entry entry : bindings.all()) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("rmpKey", entry.rmpKey());
            item.put("rmpName", names.getOrDefault(entry.rmpKey(), ""));
            item.put("mtrId", entry.mtrId());
            item.put("name", entry.name());
            item.put("source", entry.source());
            item.put("locked", entry.locked());
            items.add(item);
        }

        final List<Map<String, Object>> issues = new ArrayList<>();
        for (Bindings.Issue issue : bindings.validate(networkKeys)) {
            issues.add(Map.of("severity", issue.severity(), "code", issue.code(), "message", issue.message()));
        }

        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("count", bindings.size());
        root.put("items", items);
        root.put("issues", issues);
        root.put("networkStations", networkKeys.size());
        return root;
    }

    /** 绑定（自动解除两侧旧绑定）。 */
    public synchronized void bind(String rmpKey, String mtrId, String name) {
        if (rmpKey == null || rmpKey.isBlank() || mtrId == null || mtrId.isBlank()) {
            throw new IllegalArgumentException("rmpKey 与 mtrId 都不能为空");
        }
        final Bindings bindings = load();
        bindings.put(new Bindings.Entry(rmpKey, mtrId, name == null ? "" : name, "manual", false, Io.now()));
        bindings.save(paths.bindingsFile());
        revision.bump();
    }

    public synchronized Bindings.Entry unbind(String rmpKey) {
        final Bindings bindings = load();
        final Bindings.Entry removed = bindings.remove(rmpKey);
        if (removed != null) {
            bindings.save(paths.bindingsFile());
            revision.bump();
        }
        return removed;
    }

    public synchronized int dedupe() {
        final Bindings bindings = load();
        final List<String> dropped = bindings.dedupeByMtr();
        if (!dropped.isEmpty()) {
            bindings.save(paths.bindingsFile());
            revision.bump();
        }
        return dropped.size();
    }

    /** 按站名重建：同名多站视为歧义跳过；一条都没对上时不动现有绑定。 */
    public synchronized int rebuildByName() {
        final Bindings bindings = load();
        final Map<String, List<String>> gameByKey = gameStationsByName();
        final Map<String, List<String>> rmpByKey = rmpStationsByName();
        int matched = 0;
        final List<Bindings.Entry> planned = new ArrayList<>();
        for (Map.Entry<String, List<String>> item : gameByKey.entrySet()) {
            final String normalized = item.getKey();
            final List<String> gameIds = item.getValue();
            final List<String> rmpKeys = rmpByKey.get(normalized);
            if (gameIds.size() != 1 || rmpKeys == null || rmpKeys.size() != 1) {
                continue;
            }
            planned.add(new Bindings.Entry(rmpKeys.get(0), gameIds.get(0),
                    rmpKeys.get(0), "batch", false, Io.now()));
            matched++;
        }
        if (matched == 0) {
            return 0;
        }
        bindings.clear();
        for (Bindings.Entry entry : planned) {
            bindings.put(entry);
        }
        bindings.save(paths.bindingsFile());
        revision.bump();
        return matched;
    }

    /** 只读：给前端做「选择游戏车站」下拉用。 */
    public synchronized List<Map<String, Object>> gameStations() {
        final Paths2 sources = readSources();
        final List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> station : sources.gameStations()) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", Json.string(station, "id", ""));
            item.put("name", Json.string(station, "name", ""));
            item.put("color", Json.string(station, "color", ""));
            list.add(item);
        }
        return list;
    }

    public synchronized List<Map<String, Object>> rmpStations() {
        final Paths2 sources = readSources();
        final List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> station : sources.rmpStations()) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", Json.string(station, "key", ""));
            final List<Object> names = Json.list(station, "names");
            item.put("names", names == null ? List.of() : names);
            list.add(item);
        }
        return list;
    }

    // ---- 以下为数据源读取 ----

    private record Paths2(List<Map<String, Object>> gameStations, List<Map<String, Object>> rmpStations) {
    }

    private Paths2 readSources() {
        final List<Map<String, Object>> game = new ArrayList<>(mtr.stations());
        final List<Map<String, Object>> rmp = new ArrayList<>();
        if (Io.exists(paths.networkFile())) {
            try {
                final List<Object> list = Json.list(Json.parseObject(Io.read(paths.networkFile())), "stations");
                if (list != null) {
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> raw) {
                            @SuppressWarnings("unchecked")
                            final Map<String, Object> map = (Map<String, Object>) raw;
                            rmp.add(map);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // 网络文件坏了就返回空
            }
        }
        return new Paths2(game, rmp);
    }

    private Set<String> networkStationKeys() {
        final Set<String> keys = new LinkedHashSet<>();
        for (Map<String, Object> station : readSources().rmpStations()) {
            final String key = Json.string(station, "key", "");
            if (!key.isBlank()) {
                keys.add(key);
            }
        }
        return keys;
    }

    private Map<String, String> networkStationNames() {
        final Map<String, String> names = new LinkedHashMap<>();
        for (Map<String, Object> station : readSources().rmpStations()) {
            final List<Object> list = Json.list(station, "names");
            if (list != null && !list.isEmpty()) {
                names.put(Json.string(station, "key", ""), String.valueOf(list.get(0)));
            }
        }
        return names;
    }

    private Map<String, List<String>> gameStationsByName() {
        final Map<String, List<String>> map = new LinkedHashMap<>();
        for (Map<String, Object> station : readSources().gameStations()) {
            final String id = Json.string(station, "id", "");
            final String name = Json.string(station, "name", "");
            if (id.isBlank() || name.isBlank()) {
                continue;
            }
            map.computeIfAbsent(Bindings.normalizeName(name), key -> new ArrayList<>()).add(id);
        }
        return map;
    }

    private Map<String, List<String>> rmpStationsByName() {
        final Map<String, List<String>> map = new LinkedHashMap<>();
        for (Map<String, Object> station : readSources().rmpStations()) {
            final String key = Json.string(station, "key", "");
            final List<Object> names = Json.list(station, "names");
            if (key.isBlank() || names == null) {
                continue;
            }
            final Set<String> normalized = new LinkedHashSet<>();
            for (Object name : names) {
                final String value = Bindings.normalizeName(String.valueOf(name));
                if (!value.isBlank()) {
                    normalized.add(value);
                }
            }
            for (String value : normalized) {
                map.computeIfAbsent(value, k -> new ArrayList<>()).add(key);
            }
        }
        return map;
    }
}
