package com.caihongcity.assets.manifest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 远端资源清单。
 *
 * <pre>
 * {
 *   "version": "2026-12-12",
 *   "files": [
 *     {"path": "resourcepacks/caihong.zip", "sha1": "…", "size": 123456,
 *      "url": "https://…/caihong.zip"}
 *   ]
 * }
 * </pre>
 *
 * <p>{@code url} 可省略，省略时按「清单地址所在目录 + path」拼接；{@code size} 可省略，省略就不做长度校验。
 * 解析失败抛出 {@link IllegalArgumentException}，由调用方转成界面提示。</p>
 */
public record Manifest(String version, List<Entry> files, String baseUrl) {

    /** 清单里的一项。{@code sha1} 是十六进制小写，缺省的清单会被整份拒绝（无法比对等于无法增量）。 */
    public record Entry(String path, String sha1, long size, String url) {
    }

    public static Manifest parse(String json, String manifestUrl) {
        final JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        final String version = root.has("version") ? root.get("version").getAsString() : "";
        final String base = baseOf(manifestUrl);
        final JsonArray arr = root.has("files") ? root.getAsJsonArray("files") : new JsonArray();
        final List<Entry> entries = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            final JsonObject o = el.getAsJsonObject();
            final String path = normalize(o.get("path").getAsString());
            final String sha1 = o.has("sha1") ? o.get("sha1").getAsString().toLowerCase(java.util.Locale.ROOT) : "";
            if (sha1.length() != 40) {
                throw new IllegalArgumentException("清单条目缺少合法 sha1：" + path);
            }
            final long size = o.has("size") ? o.get("size").getAsLong() : -1L;
            final String url = o.has("url") ? resolve(base, o.get("url").getAsString()) : resolve(base, path);
            entries.add(new Entry(path, sha1, size, url));
        }
        return new Manifest(version, Collections.unmodifiableList(entries), base);
    }

    /** 统一成 {@code /} 分隔、去掉前导 {@code ./} 与 {@code /}，并挡掉 {@code ..}。 */
    public static String normalize(String raw) {
        String p = raw.replace('\\', '/').trim();
        while (p.startsWith("./")) {
            p = p.substring(2);
        }
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        if (p.isEmpty() || p.contains("../") || p.equals("..")) {
            throw new IllegalArgumentException("非法路径：" + raw);
        }
        return p;
    }

    private static String baseOf(String url) {
        final int slash = url.lastIndexOf('/');
        return slash < 0 ? url : url.substring(0, slash + 1);
    }

    private static String resolve(String base, String value) {
        try {
            return URI.create(base).resolve(value).toString();
        } catch (Exception e) {
            return value;
        }
    }
}