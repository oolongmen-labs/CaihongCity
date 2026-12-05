package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.Json;
import com.caihongcity.transit.tool.ToolPaths;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 从 MTR 的网页接口取「游戏车站」与「交路」，供绑定下拉框与整条交路绑定使用。
 *
 * <p>工具和 MTR 在同一个进程/机器上，直接访问 {@code 127.0.0.1:<mtrPort>}。
 * 取到后缓存到 {@code map/stations.json}，MTR 没起来时用缓存，不至于下拉框空着。</p>
 *
 * <p>缓存格式：{@code {fetchedAt, port, stations:[...], routes:[...]}}。老缓存没有 routes，
 * 读不到时会强制重取一次。</p>
 */
public final class MtrApi {

    private static final long TTL_MILLIS = 5L * 60L * 1000L;
    /** 缓存结构版本：老缓存（没有交路 / 站名是月台号）会被丢弃重取。 */
    private static final int CACHE_VERSION = 2;

    private final ToolPaths paths;
    private final int port;

    public MtrApi(ToolPaths paths, int port) {
        this.paths = paths;
        this.port = port;
    }

    /** 读车站列表；失败时回落到缓存，缓存也没有就返回空表。 */
    public List<Map<String, Object>> stations() {
        final Snapshot snapshot = snapshot(false);
        return snapshot.stations();
    }

    /** 读交路列表（每条带有序车站）。 */
    public List<Map<String, Object>> routes() {
        final Snapshot snapshot = snapshot(true);
        return snapshot.routes();
    }

    private record Snapshot(List<Map<String, Object>> stations, List<Map<String, Object>> routes) {
    }

    private Snapshot snapshot(boolean needRoutes) {
        final Path cache = cacheFile();
        CacheSnapshot cached = null;
        if (Io.exists(cache)) {
            try {
                cached = readCache(Json.parseObject(Io.read(cache)));
                final boolean fresh = System.currentTimeMillis() - cached.fetchedAt() < TTL_MILLIS;
                final boolean hasWhatWeNeed = !needRoutes || !cached.routes().isEmpty();
                if (fresh && !cached.stations().isEmpty() && hasWhatWeNeed) {
                    return new Snapshot(cached.stations(), cached.routes());
                }
            } catch (RuntimeException ignored) {
                cached = null;
            }
        }
        final Snapshot fresh = fetch();
        if (!fresh.stations().isEmpty()) {
            save(cache, fresh);
            return fresh;
        }
        return cached == null ? new Snapshot(List.of(), List.of()) : new Snapshot(cached.stations(), cached.routes());
    }

    /** 缓存附带的取数时间。 */
    private record CacheSnapshot(long fetchedAt, List<Map<String, Object>> stations,
                                 List<Map<String, Object>> routes) {
    }

    private CacheSnapshot readCache(Map<String, Object> root) {
        if ((long) Json.number(root, "v", 0) < CACHE_VERSION) {
            throw new IllegalStateException("缓存版本过旧");
        }
        return new CacheSnapshot((long) Json.number(root, "fetchedAt", 0),
                listOf(root, "stations"), listOf(root, "routes"));
    }

    private Snapshot fetch() {
        final String url = "http://127.0.0.1:" + port + "/mtr/api/map/stations-and-routes?dimension=0";
        try {
            final HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
            connection.setConnectTimeout(1500);
            connection.setReadTimeout(3000);
            connection.setRequestMethod("GET");
            try (InputStream in = connection.getInputStream()) {
                final String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                Map<String, Object> root = Json.parseObject(body);
                final Map<String, Object> data = Json.map(root, "data");
                if (data != null) {
                    root = data;
                }
                final List<Map<String, Object>> stations = slimStations(root);
                return new Snapshot(stations, slimRoutes(root, stations));
            } finally {
                connection.disconnect();
            }
        } catch (Exception e) {
            return new Snapshot(List.of(), List.of());
        }
    }

    private static List<Map<String, Object>> slimStations(Map<String, Object> root) {
        final List<Map<String, Object>> result = new ArrayList<>();
        final List<Object> raw = Json.list(root, "stations");
        if (raw == null) {
            return result;
        }
        for (Object item : raw) {
            if (item instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> station = (Map<String, Object>) map;
                final String id = Json.string(station, "id", "");
                if (id.isBlank()) {
                    continue;
                }
                final Map<String, Object> slim = new LinkedHashMap<>();
                slim.put("id", id);
                slim.put("name", Json.string(station, "name", ""));
                slim.put("color", String.valueOf(station.getOrDefault("color", "")));
                result.add(slim);
            }
        }
        return result;
    }

    private static List<Map<String, Object>> slimRoutes(Map<String, Object> root,
                                                        List<Map<String, Object>> stations) {
        // routes[].stations[].name 是月台号（"1"、"2"），站名要从车站表按 id 查
        final Map<String, String> stationNames = new LinkedHashMap<>();
        for (Map<String, Object> station : stations) {
            stationNames.put(Json.string(station, "id", ""), Json.string(station, "name", ""));
        }
        final List<Map<String, Object>> result = new ArrayList<>();
        final List<Object> raw = Json.list(root, "routes");
        if (raw == null) {
            return result;
        }
        for (Object item : raw) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            final Map<String, Object> route = (Map<String, Object>) map;
            final String id = Json.string(route, "id", "");
            if (id.isBlank()) {
                continue;
            }
            final List<Map<String, Object>> stops = new ArrayList<>();
            final List<Object> rawStops = Json.list(route, "stations");
            if (rawStops != null) {
                for (Object stop : rawStops) {
                    if (!(stop instanceof Map<?, ?> stopMap)) {
                        continue;
                    }
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> value = (Map<String, Object>) stopMap;
                    final String stopId = Json.string(value, "id", "");
                    if (stopId.isBlank()) {
                        continue;
                    }
                    final Map<String, Object> slim = new LinkedHashMap<>();
                    slim.put("id", stopId);
                    slim.put("name", stationNames.getOrDefault(stopId, stopId));
                    stops.add(slim);
                }
            }
            if (stops.isEmpty()) {
                continue;
            }
            final Map<String, Object> slim = new LinkedHashMap<>();
            slim.put("id", id);
            slim.put("name", Json.string(route, "name", ""));
            slim.put("color", String.valueOf(route.getOrDefault("color", "")));
            slim.put("stations", stops);
            result.add(slim);
        }
        return result;
    }

    private void save(Path cache, Snapshot snapshot) {
        try {
            final Map<String, Object> root = new LinkedHashMap<>();
            root.put("v", CACHE_VERSION);
            root.put("fetchedAt", System.currentTimeMillis());
            root.put("port", port);
            root.put("stations", snapshot.stations());
            root.put("routes", snapshot.routes());
            Io.write(cache, Json.write(root));
        } catch (RuntimeException ignored) {
            // 缓存写不进去不影响本次使用
        }
    }

    private static List<Map<String, Object>> listOf(Map<String, Object> root, String field) {
        final List<Map<String, Object>> result = new ArrayList<>();
        final List<Object> raw = Json.list(root, field);
        if (raw != null) {
            for (Object item : raw) {
                if (item instanceof Map<?, ?> map) {
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> value = (Map<String, Object>) map;
                    result.add(value);
                }
            }
        }
        return result;
    }

    private Path cacheFile() {
        return paths.mapDir().resolve("stations.json");
    }
}
