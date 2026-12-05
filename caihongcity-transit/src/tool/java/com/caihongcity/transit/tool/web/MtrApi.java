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
 * 从 MTR 的网页接口取「游戏车站」，供绑定下拉框使用。
 *
 * <p>工具和 MTR 在同一个进程/机器上，直接访问 {@code 127.0.0.1:<mtrPort>}。
 * 取到后缓存到 {@code map/stations.json}，MTR 没起来时用缓存，不至于下拉框空着。</p>
 */
public final class MtrApi {

    private static final long TTL_MILLIS = 5L * 60L * 1000L;

    private final ToolPaths paths;
    private final int port;

    public MtrApi(ToolPaths paths, int port) {
        this.paths = paths;
        this.port = port;
    }

    /** 读车站列表；失败时回落到缓存，缓存也没有就返回空表。 */
    public List<Map<String, Object>> stations() {
        final Path cache = cacheFile();
        if (Io.exists(cache)) {
            try {
                final Map<String, Object> root = Json.parseObject(Io.read(cache));
                final long fetchedAt = (long) Json.number(root, "fetchedAt", 0);
                final List<Map<String, Object>> cached = listOf(root);
                if (!cached.isEmpty() && System.currentTimeMillis() - fetchedAt < TTL_MILLIS) {
                    return cached;
                }
            } catch (RuntimeException ignored) {
                // 缓存坏了就重取
            }
        }
        final List<Map<String, Object>> fresh = fetch();
        if (!fresh.isEmpty()) {
            save(cache, fresh);
            return fresh;
        }
        if (Io.exists(cache)) {
            try {
                return listOf(Json.parseObject(Io.read(cache)));
            } catch (RuntimeException ignored) {
                // 只能空表
            }
        }
        return List.of();
    }

    private List<Map<String, Object>> fetch() {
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
                final List<Object> raw = Json.list(root, "stations");
                final List<Map<String, Object>> result = new ArrayList<>();
                if (raw != null) {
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
                }
                return result;
            } finally {
                connection.disconnect();
            }
        } catch (Exception e) {
            return List.of();
        }
    }

    private void save(Path cache, List<Map<String, Object>> stations) {
        try {
            final Map<String, Object> root = new LinkedHashMap<>();
            root.put("fetchedAt", System.currentTimeMillis());
            root.put("port", port);
            root.put("stations", stations);
            Io.write(cache, Json.write(root));
        } catch (RuntimeException ignored) {
            // 缓存写不进去不影响本次使用
        }
    }

    private static List<Map<String, Object>> listOf(Map<String, Object> root) {
        final List<Object> raw = Json.list(root, "stations");
        final List<Map<String, Object>> result = new ArrayList<>();
        if (raw != null) {
            for (Object item : raw) {
                if (item instanceof Map<?, ?> map) {
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> station = (Map<String, Object>) map;
                    result.add(station);
                }
            }
        }
        return result;
    }

    private Path cacheFile() {
        return paths.mapDir().resolve("stations.json");
    }
}
