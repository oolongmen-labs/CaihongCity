package com.caihongcity.transit.tool.web;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 宿主无关的 HTTP 请求。两个宿主（独立端口、OPanel 扩展）各自把原生请求翻成这个对象，
 * 核心层只认它，不碰 Javalin / com.sun 的任何类型。
 */
public final class HttpRequest {

    private final String method;
    private final String path;
    private final Map<String, String> query;
    private final Map<String, String> headers;
    private final byte[] body;

    public HttpRequest(String method, String path, Map<String, String> query,
                       Map<String, String> headers, byte[] body) {
        this.method = method == null ? "GET" : method.toUpperCase(java.util.Locale.ROOT);
        this.path = path == null ? "/" : path;
        this.query = query == null ? Map.of() : new LinkedHashMap<>(query);
        this.headers = headers == null ? Map.of() : new LinkedHashMap<>(headers);
        this.body = body == null ? new byte[0] : body;
    }

    public String method() {
        return method;
    }

    public String path() {
        return path;
    }

    public Map<String, String> query() {
        return query;
    }

    public String query(String name) {
        return query.get(name);
    }

    public String header(String name) {
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    public String bodyText() {
        return new String(body, java.nio.charset.StandardCharsets.UTF_8);
    }

    public byte[] body() {
        return body;
    }
}
