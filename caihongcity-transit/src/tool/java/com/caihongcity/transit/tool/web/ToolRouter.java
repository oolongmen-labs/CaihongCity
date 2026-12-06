package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 路由表：与宿主无关。独立端口与 OPanel 扩展都把请求收敛到 {@link #handle(HttpRequest)}。
 *
 * <p>文件用查询参数传逻辑名（{@code ?name=rmp/render.js}），不用路径参数，
 * 这样两边宿主都不需要处理带 “/” 的路由变量。</p>
 */
public final class ToolRouter {

    private final ToolService service;

    public ToolRouter(ToolService service) {
        this.service = service;
    }

    public HttpResponse handle(HttpRequest request) {
        final String path = normalize(request.path());
        try {
            return switch (request.method() + " " + path) {
                case "GET /state" -> HttpResponse.json(200, Json.write(service.state()));
                case "GET /revision" -> HttpResponse.json(200,
                        "{\"revision\":" + service.revision().current() + "}");
                case "GET /files" -> files(request);
                case "PUT /files" -> putFile(request);
                case "POST /files/restore" -> restoreFile(request);
                case "GET /bindings" -> HttpResponse.json(200, Json.write(service.bindings().snapshot()));
                case "GET /bindings/stations" -> stations();
                case "POST /bindings" -> bind(request);
                case "DELETE /bindings" -> unbind(request);
                case "POST /bindings/dedupe" -> dedupe();
                case "POST /bindings/rebuild-by-name" -> rebuild();
                case "GET /bindings/routes" -> HttpResponse.json(200, Json.write(service.bindings().routes()));
                case "POST /bindings/plan" -> routePlan(request);
                case "POST /bindings/route" -> routeBind(request);
                case "GET /bindings/history" -> HttpResponse.json(200,
                        Json.write(service.bindings().history().list()));
                case "POST /bindings/undo" -> undo(request);
                case "POST /bindings/redo" -> redo();
                default -> HttpResponse.json(404, error("未知接口 " + request.method() + " " + path));
            };
        } catch (IllegalArgumentException e) {
            return HttpResponse.json(400, error(e.getMessage()));
        } catch (RuntimeException e) {
            return HttpResponse.json(500, error(String.valueOf(e.getMessage())));
        }
    }

    private HttpResponse files(HttpRequest request) {
        final String name = request.query("name");
        if (name == null || name.isBlank()) {
            final Map<String, Object> root = new LinkedHashMap<>();
            root.put("files", service.pages().list());
            root.put("revision", service.revision().current());
            return HttpResponse.json(200, Json.write(root));
        }
        if (!PageStore.isAllowed(name)) {
            return HttpResponse.json(404, error("不支持的文件：" + name));
        }
        final String content = service.pages().read(name);
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("name", name);
        root.put("present", content != null);
        root.put("content", content == null ? "" : content);
        return HttpResponse.json(200, Json.write(root));
    }

    private HttpResponse putFile(HttpRequest request) {
        final String name = request.query("name");
        if (!PageStore.isAllowed(name)) {
            return HttpResponse.json(404, error("不支持的文件：" + name));
        }
        final var backup = service.pages().write(name, request.body());
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("ok", true);
        root.put("name", name);
        root.put("bytes", request.body().length);
        root.put("backup", backup == null ? "" : backup.getFileName().toString());
        root.put("revision", service.revision().current());
        return HttpResponse.json(200, Json.write(root));
    }

    private HttpResponse restoreFile(HttpRequest request) {
        final String name = request.query("name");
        if (!PageStore.isAllowed(name)) {
            return HttpResponse.json(404, error("不支持的文件：" + name));
        }
        final var restored = service.pages().restore(name);
        return HttpResponse.json(200, Json.write(Map.of(
                "ok", true,
                "restoredFrom", restored.getFileName().toString(),
                "revision", service.revision().current())));
    }

    private HttpResponse stations() {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("game", service.bindings().gameStations());
        root.put("rmp", service.bindings().rmpStations());
        return HttpResponse.json(200, Json.write(root));
    }

    private HttpResponse bind(HttpRequest request) {
        final Map<String, Object> body = Json.parseObject(request.bodyText());
        final String rmpKey = Json.string(body, "rmpKey", "");
        final String mtrId = Json.string(body, "mtrId", "");
        final String name = Json.string(body, "name", "");
        service.bindings().bind(rmpKey, mtrId, name);
        return HttpResponse.json(200, Json.write(Map.of(
                "ok", true,
                "revision", service.revision().current())));
    }

    private HttpResponse unbind(HttpRequest request) {
        final String rmpKey = request.query("rmpKey");
        if (rmpKey == null || rmpKey.isBlank()) {
            return HttpResponse.json(400, error("缺少 rmpKey"));
        }
        final var removed = service.bindings().unbind(rmpKey);
        return HttpResponse.json(removed == null ? 404 : 200, Json.write(Map.of(
                "ok", removed != null,
                "removed", removed == null ? "" : removed.rmpKey(),
                "revision", service.revision().current())));
    }

    private HttpResponse dedupe() {
        final int dropped = service.bindings().dedupe();
        return HttpResponse.json(200, Json.write(Map.of(
                "ok", true,
                "dropped", dropped,
                "revision", service.revision().current())));
    }

    private HttpResponse rebuild() {
        final int matched = service.bindings().rebuildByName();
        return HttpResponse.json(200, Json.write(Map.of(
                "ok", true,
                "matched", matched,
                "revision", service.revision().current())));
    }

    private HttpResponse routePlan(HttpRequest request) {
        final Map<String, Object> body = Json.parseObject(request.bodyText());
        final var plan = service.bindings().planRoute(
                Json.string(body, "rmpRouteId", ""), Json.string(body, "rmpStart", ""), Json.string(body, "rmpEnd", ""),
                Json.string(body, "mtrRouteId", ""), Json.string(body, "mtrStart", ""), Json.string(body, "mtrEnd", ""));
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("ok", true);
        root.put("rmpLabel", plan.rmpLine().label());
        root.put("mtrLabel", plan.mtrLine().label());
        root.put("rmpStart", plan.rmpStart());
        root.put("rmpEnd", plan.rmpEnd());
        root.put("mtrStart", plan.mtrStart());
        root.put("mtrEnd", plan.mtrEnd());
        root.put("rmpLength", plan.rmpLength());
        root.put("mtrLength", plan.mtrLength());
        root.put("directionConflict", plan.directionConflict());
        root.put("warnings", plan.warnings());
        final var pairs = new java.util.ArrayList<Map<String, Object>>();
        for (var pair : plan.pairs()) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put("index", pair.index());
            item.put("rmpKey", pair.rmpKey());
            item.put("rmpName", pair.rmpName());
            item.put("mtrId", pair.mtrId());
            item.put("mtrName", pair.mtrName());
            item.put("status", pair.status());
            item.put("existing", pair.status().equals("same"));
            pairs.add(item);
        }
        root.put("pairs", pairs);
        root.put("count", pairs.size());
        return HttpResponse.json(200, Json.write(root));
    }

    private HttpResponse routeBind(HttpRequest request) {
        final Map<String, Object> body = Json.parseObject(request.bodyText());
        final int count = service.bindings().applyRoute(
                Json.string(body, "rmpRouteId", ""), Json.string(body, "rmpStart", ""), Json.string(body, "rmpEnd", ""),
                Json.string(body, "mtrRouteId", ""), Json.string(body, "mtrStart", ""), Json.string(body, "mtrEnd", ""));
        return HttpResponse.json(200, Json.write(Map.of(
                "ok", true,
                "bound", count,
                "revision", service.revision().current())));
    }

    private HttpResponse undo(HttpRequest request) {
        final Map<String, Object> body = Json.parseObject(request.bodyText());
        final Object seqValue = body.get("seq");
        final Map<String, Object> result = seqValue == null
                ? service.bindings().undo()
                : service.bindings().jump((long) Json.number(body, "seq", 0));
        return historyResult(result);
    }

    private HttpResponse redo() {
        return historyResult(service.bindings().redo());
    }

    private HttpResponse historyResult(Map<String, Object> result) {
        if (!Boolean.TRUE.equals(result.get("ok"))) {
            return HttpResponse.json(400, error(String.valueOf(result.get("error"))));
        }
        final Map<String, Object> root = new LinkedHashMap<>(result);
        root.put("revision", service.revision().current());
        return HttpResponse.json(200, Json.write(root));
    }

    private static String normalize(String path) {
        if (path == null || path.isEmpty()) {
            return "/";
        }
        String value = path;
        final int query = value.indexOf('?');
        if (query >= 0) {
            value = value.substring(0, query);
        }
        while (value.length() > 1 && value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static String error(String message) {
        return Json.write(Map.of("ok", false, "error", message == null ? "" : message));
    }
}
