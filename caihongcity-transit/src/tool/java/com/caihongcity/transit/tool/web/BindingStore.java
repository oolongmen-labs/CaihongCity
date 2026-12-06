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
    private final BindHistory history;

    public BindingStore(ToolPaths paths, Revision revision, MtrApi mtr) {
        this.paths = paths;
        this.revision = revision;
        this.mtr = mtr;
        this.history = new BindHistory(paths, revision);
    }

    public BindHistory history() {
        return history;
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
        history.push("绑定车站", rmpKey + " ↔ " + mtrId);
        bindings.put(new Bindings.Entry(rmpKey, mtrId, name == null ? "" : name, "manual", false, Io.now()));
        bindings.save(paths.bindingsFile());
        revision.bump();
    }

    public synchronized Bindings.Entry unbind(String rmpKey) {
        final Bindings bindings = load();
        final Bindings.Entry removed = bindings.remove(rmpKey);
        if (removed != null) {
            history.push("解绑车站", rmpKey + " ↔ " + removed.mtrId());
            bindings.save(paths.bindingsFile());
            revision.bump();
        }
        return removed;
    }

    public synchronized int dedupe() {
        final Bindings bindings = load();
        final List<String> dropped = bindings.dedupeByMtr();
        if (!dropped.isEmpty()) {
            history.push("清理多对一", "丢弃 " + dropped.size() + " 条");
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
        history.push("按站名重建", "匹配 " + matched + " 条");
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

    /** 图例元素（导入时自动标定 + legend.json 手工补标 − 被取消的），不参与任何绑定。 */
    private Set<String> legendKeys() {
        final Set<String> keys = new LinkedHashSet<>();
        final com.caihongcity.transit.tool.Legend legend =
                com.caihongcity.transit.tool.Legend.load(paths.legendFile());
        for (Map<String, Object> station : readSources().rmpStations()) {
            final String key = Json.string(station, "key", "");
            if (key.isBlank()) {
                continue;
            }
            final boolean auto = Boolean.TRUE.equals(station.get("legend"));
            if ((auto && !legend.disabled().contains(key)) || legend.contains(key)) {
                keys.add(key);
            }
        }
        return keys;
    }

    public synchronized List<Map<String, Object>> rmpStations() {
        final Paths2 sources = readSources();
        final Set<String> legends = legendKeys();
        final List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> station : sources.rmpStations()) {
            if (legends.contains(Json.string(station, "key", ""))) {
                continue;   // 图例元素：不进「线路图车站」下拉
            }
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", Json.string(station, "key", ""));
            final List<Object> names = Json.list(station, "names");
            item.put("names", names == null ? List.of() : names);
            list.add(item);
        }
        return list;
    }

    // ---- 整条交路绑定 ----

    /** 交路清单，供弹框选择。 */
    public synchronized Map<String, Object> routes() {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("rmp", describe(RouteCatalog.rmpLines(paths)));
        root.put("mtr", describe(RouteCatalog.mtrLines(mtr.routes())));
        return root;
    }

    private static List<Map<String, Object>> describe(List<RouteCatalog.Line> lines) {
        final List<Map<String, Object>> result = new ArrayList<>();
        for (RouteCatalog.Line line : lines) {
            final List<Map<String, Object>> stops = new ArrayList<>();
            for (RouteCatalog.Stop stop : line.stops()) {
                final Map<String, Object> item = new LinkedHashMap<>();
                item.put("key", stop.key());
                item.put("name", stop.name());
                stops.add(item);
            }
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", line.id());
            item.put("side", line.side());
            item.put("label", line.label());
            item.put("code", line.code());
            item.put("city", line.city());
            item.put("color", line.color());
            item.put("direction", line.direction());
            item.put("stations", stops);
            result.add(item);
        }
        return result;
    }

    /** 一条对位。status：new 新绑 / same 已一致 / rebind 该线路图站原绑了别的站 / take 该游戏站被别的站占着。 */
    public record RoutePair(int index, String rmpKey, String rmpName, String mtrId, String mtrName, String status) {
    }

    /** 对位结果。 */
    public record RoutePlan(RouteCatalog.Line rmpLine, RouteCatalog.Line mtrLine,
                            int rmpStart, int rmpEnd, int mtrStart, int mtrEnd,
                            List<RoutePair> pairs, List<String> warnings, boolean directionConflict) {
        int rmpLength() {
            return rmpEnd - rmpStart + 1;
        }

        int mtrLength() {
            return mtrEnd - mtrStart + 1;
        }

        String detail() {
            return rmpLine.label() + "[" + (rmpStart + 1) + "-" + (rmpEnd + 1) + "] → "
                    + mtrLine.label() + "[" + (mtrStart + 1) + "-" + (mtrEnd + 1) + "] · " + pairs.size() + " 站";
        }
    }

    /** 只算不写。起点/终点都是「该交路里第几站」，留空即首站 / 末站。 */
    public synchronized RoutePlan planRoute(String rmpRouteId, String rmpStart, String rmpEnd,
                                            String mtrRouteId, String mtrStart, String mtrEnd) {
        final RouteCatalog.Line rmpLine = findLine(RouteCatalog.rmpLines(paths), rmpRouteId, "RMP");
        final RouteCatalog.Line mtrLine = findLine(RouteCatalog.mtrLines(mtr.routes()), mtrRouteId, "MTR");
        final int rmpFrom = indexOf(rmpLine, rmpStart, 0, "RMP 起点");
        final int rmpTo = indexOf(rmpLine, rmpEnd, rmpLine.stops().size() - 1, "RMP 终点");
        final int mtrFrom = indexOf(mtrLine, mtrStart, 0, "MTR 起点");
        final int mtrTo = indexOf(mtrLine, mtrEnd, mtrLine.stops().size() - 1, "MTR 终点");
        if (rmpTo < rmpFrom) {
            throw new IllegalArgumentException("RMP 终点在起点之前；要反向请换「反向」那条交路");
        }
        if (mtrTo < mtrFrom) {
            throw new IllegalArgumentException("MTR 终点在起点之前；换一个方向或端点");
        }

        final List<RouteCatalog.Stop> rmpSeg = rmpLine.stops().subList(rmpFrom, rmpTo + 1);
        final List<RouteCatalog.Stop> mtrSeg = mtrLine.stops().subList(mtrFrom, mtrTo + 1);
        // 两侧长度不等不再拒绝：按较短的一段对位绑完，剩下的不绑并给出提示。
        final int count = Math.min(rmpSeg.size(), mtrSeg.size());
        if (count == 0) {
            throw new IllegalArgumentException("这段交路里没有可对位的车站");
        }
        final Bindings bindings = load();
        final List<RoutePair> pairs = new ArrayList<>();
        int same = 0;
        int directHits = 0;
        int reverseHits = 0;
        for (int i = 0; i < count; i++) {
            final RouteCatalog.Stop rmp = rmpSeg.get(i);
            final RouteCatalog.Stop mtrStop = mtrSeg.get(i);
            final Bindings.Entry current = bindings.get(rmp.key());
            final String owner = bindings.rmpOf(mtrStop.key());
            String status = "new";
            if (current != null && mtrStop.key().equals(current.mtrId())) {
                status = "same";
                same++;
            } else if (current != null) {
                status = "rebind";
            }
            if (owner != null && !owner.equals(rmp.key())) {
                status = "rebind".equals(status) ? "conflict" : "take";
            }
            pairs.add(new RoutePair(i + 1, rmp.key(), rmp.name(), mtrStop.key(), mtrStop.name(), status));
            if (Bindings.sameName(rmp.name(), mtrStop.name())) {
                directHits++;
            }
            final RouteCatalog.Stop mirrored = mtrSeg.get(count - 1 - i);
            if (Bindings.sameName(rmp.name(), mirrored.name())) {
                reverseHits++;
            }
        }

        final List<String> warnings = new ArrayList<>();
        if (rmpSeg.size() > count) {
            final StringBuilder extra = new StringBuilder();
            for (int i = count; i < rmpSeg.size(); i++) {
                if (extra.length() > 0) {
                    extra.append('、');
                }
                extra.append(rmpSeg.get(i).name());
            }
            warnings.add("RMP 段比 MTR 段长 " + (rmpSeg.size() - count) + " 站，以下线路图车站不绑定：" + extra);
        }
        if (mtrSeg.size() > count) {
            final StringBuilder extra = new StringBuilder();
            for (int i = count; i < mtrSeg.size(); i++) {
                if (extra.length() > 0) {
                    extra.append('、');
                }
                extra.append(mtrSeg.get(i).name());
            }
            warnings.add("MTR 段比 RMP 段长 " + (mtrSeg.size() - count) + " 站，以下车站不绑：" + extra);
        }
        final boolean conflict = reverseHits > directHits && reverseHits > 0;
        if (conflict) {
            warnings.add("两侧方向相反：按逆序对位才对得上站名，需要正向请切换另一条交路");
        }
        if (same == count && count > 0) {
            warnings.add("这 " + count + " 站已经全部绑好，本次不会有变化");
        }
        return new RoutePlan(rmpLine, mtrLine, rmpFrom, rmpTo, mtrFrom, mtrTo, pairs, warnings, conflict);
    }

    /** 落盘：按下标逐站写绑定，一次操作一条撤回记录。 */
    public synchronized int applyRoute(String rmpRouteId, String rmpStart, String rmpEnd,
                                       String mtrRouteId, String mtrStart, String mtrEnd) {
        final RoutePlan plan = planRoute(rmpRouteId, rmpStart, rmpEnd, mtrRouteId, mtrStart, mtrEnd);
        if (plan.pairs().isEmpty()) {
            throw new IllegalArgumentException("对位结果是空的，没有可绑定的站");
        }
        final Bindings bindings = load();
        history.push("按交路绑定", plan.detail());
        for (RoutePair pair : plan.pairs()) {
            bindings.put(new Bindings.Entry(pair.rmpKey(), pair.mtrId(), pair.mtrName(), "route", false, Io.now()));
        }
        bindings.save(paths.bindingsFile());
        revision.bump();
        return plan.pairs().size();
    }

    public synchronized Map<String, Object> undo() {
        return history.undo();
    }

    public synchronized Map<String, Object> redo() {
        return history.redo();
    }

    public synchronized Map<String, Object> jump(long seq) {
        return history.jump(seq);
    }

    private static RouteCatalog.Line findLine(List<RouteCatalog.Line> lines, String id, String side) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("先选 " + side + " 交路");
        }
        for (RouteCatalog.Line line : lines) {
            if (line.id().equals(id)) {
                return line;
            }
        }
        throw new IllegalArgumentException("找不到 " + side + " 交路：" + id);
    }

    private static int indexOf(RouteCatalog.Line line, String key, int fallback, String what) {
        if (key == null || key.isBlank()) {
            return fallback;
        }
        for (int i = 0; i < line.stops().size(); i++) {
            if (line.stops().get(i).key().equals(key)) {
                return i;
            }
        }
        throw new IllegalArgumentException(what + " 不在该交路里：" + key);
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
        final Set<String> legends = legendKeys();
        for (Map<String, Object> station : readSources().rmpStations()) {
            final String key = Json.string(station, "key", "");
            if (legends.contains(key)) {
                continue;   // 图例元素不参与「按站名重建」
            }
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
