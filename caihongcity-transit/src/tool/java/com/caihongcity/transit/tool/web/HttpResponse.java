package com.caihongcity.transit.tool.web;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** 宿主无关的 HTTP 响应。 */
public final class HttpResponse {

    private final int status;
    private final String contentType;
    private final byte[] body;
    private final Map<String, String> headers = new LinkedHashMap<>();

    private HttpResponse(int status, String contentType, byte[] body) {
        this.status = status;
        this.contentType = contentType;
        this.body = body == null ? new byte[0] : body;
    }

    public static HttpResponse json(int status, String json) {
        return new HttpResponse(status, "application/json; charset=utf-8",
                json.getBytes(StandardCharsets.UTF_8));
    }

    public static HttpResponse text(int status, String contentType, String text) {
        return new HttpResponse(status, contentType, text.getBytes(StandardCharsets.UTF_8));
    }

    public static HttpResponse html(String html) {
        return text(200, "text/html; charset=utf-8", html);
    }

    public static HttpResponse redirect(String location) {
        final HttpResponse response = new HttpResponse(302, "text/plain; charset=utf-8",
                ("-> " + location).getBytes(StandardCharsets.UTF_8));
        response.header("Location", location);
        return response;
    }

    public static HttpResponse empty(int status) {
        return new HttpResponse(status, "text/plain; charset=utf-8", new byte[0]);
    }

    public HttpResponse header(String name, String value) {
        headers.put(name, value);
        return this;
    }

    public int status() {
        return status;
    }

    public String contentType() {
        return contentType;
    }

    public byte[] body() {
        return body;
    }

    public Map<String, String> headers() {
        return headers;
    }
}
