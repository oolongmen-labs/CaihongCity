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
 * 远端资源清单（只接受 JSON）。
 *
 * <pre>
 * {
 *   "version": "2026-12-12.1",
 *   "base_url": "https://assets.example.com/files/",
 *   "files": [
 *     {"path": "resourcepacks/caihong-1.20.1.zip", "name": "caihong-1.20.1.zip",
 *      "url": "9f3c1a2b.zip", "sha1": "…40位…", "size": 48291734, "mc": ["1.20.1"]}
 *   ]
 * }
 * </pre>
 *
 * <p>字段约定：</p>
 * <ul>
 *   <li>{@code path}：目标位置，相对「当前游戏目录」（版本隔离开启时就是
 *       {@code versions/<版本>/} 这一层），必须落在 {@link com.caihongcity.assets.AssetsConfig#allowedDirs()}
 *       允许的目录里。</li>
 *   <li>{@code name}：可选。给了就用它替换 {@code path} 的最后一段作为落盘文件名——
 *       <b>清单里的名字优先于 URL 里的名字</b>，CDN 用哈希名、本地用可读名也就对得上了。</li>
 *   <li>{@code url}：可选，相对 {@code base_url} 或直接写绝对地址；省略时按 {@code path} 拼。</li>
 *   <li>{@code sha1}：必填，40 位十六进制，小写。缺了整份清单拒绝——没有哈希就没法比对。</li>
 *   <li>{@code size}：可选，给了就多校验一次长度。</li>
 *   <li>{@code mc}：可选，本条目适用的游戏版本列表；不匹配的条目客户端直接跳过。</li>
 * </ul>
 */
public record Manifest(String version, List<Entry> files, String baseUrl) {

    /** 清单里的一项。{@code target} 已按 {@code name} 规则算好，落盘直接用它。 */
    public record Entry(String path, String target, String name, String sha1, long size, String url, List<String> mc) {

        public boolean appliesTo(String gameVersion) {
            return mc.isEmpty() || mc.contains(gameVersion);
        }
    }

    public static Manifest parse(String json, String manifestUrl) {
        final JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        final String version = root.has("version") ? root.get("version").getAsString() : "";
        final String base = root.has("base_url")
                ? resolveDirectory(manifestUrl, root.get("base_url").getAsString())
                : baseOf(manifestUrl);
        final JsonArray arr = root.has("files") ? root.getAsJsonArray("files") : new JsonArray();
        final List<Entry> entries = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                throw new IllegalArgumentException("清单 files 里混进了非对象条目");
            }
            final JsonObject o = el.getAsJsonObject();
            if (!o.has("path") || o.get("path").isJsonNull()) {
                throw new IllegalArgumentException("清单条目缺少 path");
            }
            final String path = normalize(o.get("path").getAsString());
            final String name = o.has("name") && !o.get("name").isJsonNull()
                    ? normalize(o.get("name").getAsString()) : "";
            final String sha1 = o.has("sha1") && !o.get("sha1").isJsonNull()
                    ? o.get("sha1").getAsString().toLowerCase(java.util.Locale.ROOT) : "";
            if (sha1.length() != 40) {
                throw new IllegalArgumentException("清单条目缺少合法 sha1：" + path);
            }
            final long size = o.has("size") && !o.get("size").isJsonNull() ? o.get("size").getAsLong() : -1L;
            final String rawUrl = o.has("url") && !o.get("url").isJsonNull() ? o.get("url").getAsString() : path;
            final String url = resolve(base, rawUrl);
            final List<String> mc = new ArrayList<>();
            if (o.has("mc") && o.get("mc").isJsonArray()) {
                for (JsonElement v : o.getAsJsonArray("mc")) {
                    mc.add(v.getAsString());
                }
            }
            entries.add(new Entry(path, targetOf(path, name), name, sha1, size, url,
                    Collections.unmodifiableList(mc)));
        }
        return new Manifest(version, Collections.unmodifiableList(entries), base);
    }

    /**
     * 目标路径：{@code path} 以 {@code /} 结尾表示「这是个目录」，此时拼上 {@code name}；
     * 否则 {@code name} 非空就替换最后一段（清单名优先于 URL 名）。
     */
    public static String targetOf(String path, String name) {
        if (name.isEmpty()) {
            if (path.endsWith("/")) {
                throw new IllegalArgumentException("path 以 / 结尾但没有给 name：" + path);
            }
            return path;
        }
        if (path.endsWith("/")) {
            return path + name;
        }
        final int slash = path.lastIndexOf('/');
        return slash < 0 ? name : path.substring(0, slash + 1) + name;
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
        if (p.isBlank() || p.contains("../") || p.equals("..") || p.contains(":")) {
            throw new IllegalArgumentException("非法路径：" + raw);
        }
        return p;
    }

    private static String baseOf(String url) {
        final int slash = url.lastIndexOf('/');
        return slash < 0 ? url : url.substring(0, slash + 1);
    }

    private static String resolveDirectory(String manifestUrl, String value) {
        String v = value;
        if (!v.endsWith("/")) {
            v = v + "/";
        }
        return resolve(baseOf(manifestUrl), v);
    }

    private static String resolve(String base, String value) {
        try {
            return URI.create(base).resolve(value).toString();
        } catch (Exception e) {
            return value;
        }
    }
}