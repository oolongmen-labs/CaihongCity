package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.Json;
import com.caihongcity.transit.tool.ToolPaths;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工具核心：路径、各存储、MTR 端口发现。两个宿主共用一个实例。
 */
public final class ToolService {

    private static volatile ToolService instance;

    private final ToolPaths paths;
    private final Revision revision;
    private final PageStore pages;
    private final BindingStore bindings;
    private final MtrApi mtrApi;
    private final int mtrPort;

    private ToolService(ToolPaths paths) {
        this.paths = paths;
        this.revision = new Revision(paths);
        this.pages = new PageStore(paths, revision);
        this.mtrPort = resolveMtrPort(paths);
        this.mtrApi = new MtrApi(paths, mtrPort);
        this.bindings = new BindingStore(paths, revision, mtrApi);
    }

    public static synchronized ToolService of(ToolPaths paths) {
        if (instance == null) {
            instance = new ToolService(paths);
        }
        return instance;
    }

    public static ToolService current() {
        return instance;
    }

    /** 供扩展宿主使用：游戏目录取系统属性 / 环境变量 / 当前目录。 */
    public static synchronized ToolService fromEnvironment() {
        if (instance == null) {
            String dir = System.getProperty("caihong.gameDir");
            if (dir == null || dir.isBlank()) {
                dir = System.getenv("CAIHONG_GAME_DIR");
            }
            instance = new ToolService(ToolPaths.resolve(dir));
        }
        return instance;
    }

    public ToolPaths paths() {
        return paths;
    }

    public Revision revision() {
        return revision;
    }

    public PageStore pages() {
        return pages;
    }

    public BindingStore bindings() {
        return bindings;
    }

    /** MTR 交路（供 CLI 与扩展复用）。 */
    public java.util.List<Map<String, Object>> mtrRoutes() {
        return mtrApi.routes();
    }

    /** MTR 的网页端口：读 {@code config/mtr.json} 的 webserverPort，缺失回落到 8888。 */
    public int mtrPort() {
        return mtrPort;
    }

    /** 启动时解析一次；MTR 改端口需要重启工具。 */
    private static int resolveMtrPort(ToolPaths paths) {
        final Path file = paths.gameDir().resolve("config").resolve("mtr.json");
        if (Io.exists(file)) {
            try {
                final double value = Json.number(Json.parseObject(Io.read(file)), "webserverPort", 8888);
                return (int) Math.round(value);
            } catch (RuntimeException ignored) {
                // 落到默认
            }
        }
        return 8888;
    }

    /** {@code /state} 的内容。预览地址只给相对路径 + 端口，由浏览器补当前主机名。 */
    public Map<String, Object> state() {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("ok", true);
        root.put("gameDir", paths.gameDir().toString());
        root.put("mapDir", paths.mapDir().toString());
        root.put("mtrPort", mtrPort());
        root.put("previewPath", "/caihong/index.html");
        root.put("revision", revision.current());
        root.put("pageSource", pageSource());
        root.put("files", pages.list());
        final Map<String, Object> bindingSummary = new LinkedHashMap<>();
        final Map<String, Object> snapshot = bindings.snapshot();
        bindingSummary.put("count", snapshot.get("count"));
        bindingSummary.put("networkStations", snapshot.get("networkStations"));
        bindingSummary.put("issues", snapshot.get("issues"));
        root.put("bindings", bindingSummary);
        return root;
    }

    /** 与 ThemedMapServlet 的优先级一致：map/index.html 存在就是 custom，否则看 config.json。 */
    private String pageSource() {
        if (pages.read("index.html") != null) {
            return "custom";
        }
        final Path config = paths.configFile();
        if (Io.exists(config)) {
            try {
                final String value = Json.string(Json.parseObject(Io.read(config)), "default_page", "builtin");
                return "official".equalsIgnoreCase(value) ? "official" : "builtin";
            } catch (RuntimeException ignored) {
                return "builtin";
            }
        }
        return "builtin";
    }
}
