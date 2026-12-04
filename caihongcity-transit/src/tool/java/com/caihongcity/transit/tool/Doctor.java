package com.caihongcity.transit.tool;

import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code doctor}：一条命令把「哪里坏了」全列出来。
 *
 * <p>设计原则与模组一致：任何一项坏掉都只降级不崩页，所以这里只报告，不修改任何文件。</p>
 */
public final class Doctor {

    private final ToolPaths paths;
    private final PrintStream out;
    private final List<String> failures = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private int okCount;

    public Doctor(ToolPaths paths, PrintStream out) {
        this.paths = paths;
        this.out = out;
    }

    public int run() {
        final ToolConfig config = ToolConfig.load(paths.configFile());

        out.println("彩虹市：交通 · 自检");
        out.println("游戏目录  " + paths.gameDir());
        out.println("配置目录  " + paths.configDir());
        out.println();

        checkConfig(config);
        checkPage(config);
        final Set<String> stationKeys = checkNetwork(out);
        checkStyles();
        checkBindings(stationKeys);
        checkTool(config);
        checkToolsDir();

        out.println();
        out.println("通过 " + okCount + " 项，警告 " + warnings.size() + " 条，错误 " + failures.size() + " 条");
        for (String warning : warnings) {
            out.println("  [WARN] " + warning);
        }
        for (String failure : failures) {
            out.println("  [FAIL] " + failure);
        }
        if (failures.isEmpty()) {
            out.println("结论：可用" + (warnings.isEmpty() ? "（无警告）" : "（有警告，但不会崩页）"));
            return 0;
        }
        out.println("结论：有 " + failures.size() + " 个错误需要修");
        return 1;
    }

    private void checkConfig(ToolConfig config) {
        if (Io.exists(paths.configFile())) {
            try {
                Json.parseObject(Io.read(paths.configFile()));
                ok("config.json 可解析");
            } catch (RuntimeException e) {
                fail("config.json 解析失败（会用默认值）：" + e.getMessage());
            }
        } else {
            warn("config.json 不存在，将使用默认值（首次启动模组会自动生成）");
        }
        ok("default_page = " + config.defaultPage()
                + "，工具端口 = " + config.toolPort()
                + "，允许局域网 = " + config.toolAllowLan()
                + "，默认副方案 = " + config.rmpDefaultFallback());
    }

    private void checkPage(ToolConfig config) {
        if (Io.exists(paths.pageFile())) {
            ok("自定义首页 " + paths.pageFile() + "（" + Io.humanSize(Io.size(paths.pageFile())) + "）");
        } else if ("official".equals(config.defaultPage())) {
            ok("无自定义首页，按配置使用 MTR 原版页面");
        } else {
            ok("无自定义首页，使用内置页面");
        }
        if (Files.isDirectory(paths.assetsDir())) {
            okCount++;
        } else {
            warn("assets 目录不存在，首页里的 /caihong/assets/... 会 404");
        }
    }

    private Set<String> checkNetwork(PrintStream out) {
        final Set<String> keys = new LinkedHashSet<>();
        if (!Io.exists(paths.networkFile())) {
            warn("还没有导入标准线路图（" + paths.networkFile() + " 不存在），页面只会显示自动线网图");
            return keys;
        }
        try {
            final Map<String, Object> network = Json.parseObject(Io.read(paths.networkFile()));
            final List<Object> stations = Json.list(network, "stations");
            final List<Object> edges = Json.list(network, "edges");
            if (stations == null || stations.isEmpty()) {
                fail("network.json 里没有车站");
                return keys;
            }
            int legendInNetwork = 0;
            for (Object item : stations) {
                if (!(item instanceof Map<?, ?> station) || station.get("key") == null) {
                    continue;
                }
                if (Boolean.TRUE.equals(station.get("legend"))) {
                    legendInNetwork++;
                    continue;   // 图例元素不参与绑定校验，也不该算「没绑定」
                }
                keys.add(String.valueOf(station.get("key")));
            }
            ok("network.json：" + keys.size() + " 站 / " + (edges == null ? 0 : edges.size()) + " 线，"
                    + Io.humanSize(Io.size(paths.networkFile())));
            final Legend legendFile = Legend.load(paths.legendFile());
            int autoVisible = 0;
            for (Object item : stations) {
                if (item instanceof Map<?, ?> station && Boolean.TRUE.equals(station.get("legend"))
                        && !legendFile.isDisabled(String.valueOf(station.get("key")))) {
                    autoVisible++;
                }
            }
            final int legendTotal = autoVisible + legendFile.size();
            if (legendTotal > 0) {
                ok("图例元素：" + legendTotal + " 个（照原样画在图上，不绑定、不响应点击）");
            }
            if (legendFile.size() > 0 && Io.exists(paths.bindingsFile())) {
                final Bindings b = Bindings.load(paths.bindingsFile());
                for (String key : legendFile.keys()) {
                    if (b.get(key) != null) {
                        warn("图例元素 " + key + " 上有一条绑定，已被忽略（图例不可绑定）");
                    }
                }
            }
            final List<Object> warningsInFile = Json.list(network, "warnings");
            if (warningsInFile != null) {
                for (Object warning : warningsInFile) {
                    warn("导入时记录：" + warning);
                }
            }
            final Map<String, Object> bounds = Json.map(network, "bounds");
            if (bounds != null) {
                ok("画布 " + Json.number(bounds, "width", 0) + " × " + Json.number(bounds, "height", 0));
            }
        } catch (RuntimeException e) {
            fail("network.json 解析失败：" + e.getMessage());
        }
        if (Io.exists(paths.networkIndex())) {
            try {
                final Map<String, Object> index = Json.parseObject(Io.read(paths.networkIndex()));
                ok("注册表 current = " + Json.string(index, "current", "(空)"));
            } catch (RuntimeException e) {
                warn("index.json 解析失败（不影响渲染）：" + e.getMessage());
            }
        }
        return keys;
    }

    private void checkStyles() {
        if (!Io.exists(paths.stylesIndex())) {
            warn("styles/index.json 不存在，将只用内置的 16 个样式");
            return;
        }
        try {
            final Map<String, Object> index = Json.parseObject(Io.read(paths.stylesIndex()));
            final List<Object> styles = Json.list(index, "styles");
            int count = 0;
            int unknown = 0;
            int missingGlyph = 0;
            if (styles != null) {
                for (Object item : styles) {
                    if (!(item instanceof Map<?, ?> style)) {
                        continue;
                    }
                    count++;
                    final Object id = style.get("id");
                    if (id != null && !Styles.isSupported(String.valueOf(id))) {
                        unknown++;
                    }
                    final Object glyph = style.get("glyph");
                    if (glyph != null && !Io.exists(paths.glyphsDir().resolve(String.valueOf(glyph)))) {
                        missingGlyph++;
                    }
                }
            }
            ok("样式注册表：" + count + " 项");
            if (unknown > 0) {
                warn("有 " + unknown + " 个样式 id 不认识，会被忽略（在 index.json 里删掉它们）");
            }
            if (missingGlyph > 0) {
                warn("有 " + missingGlyph + " 个样式声明了 glyph 但文件不存在，会落到副方案");
            }
        } catch (RuntimeException e) {
            fail("styles/index.json 解析失败：" + e.getMessage());
        }
    }

    private void checkBindings(Set<String> stationKeys) {
        if (!Io.exists(paths.bindingsFile())) {
            warn("还没有绑定文件（" + paths.bindingsFile() + "），标准线路图里所有站都会显示「本站未开通」");
            return;
        }
        try {
            final Bindings bindings = Bindings.load(paths.bindingsFile());
            ok("bindings.json：" + bindings.size() + " 个车站已绑定");
            for (Bindings.Issue issue : bindings.validate(stationKeys.isEmpty() ? null : stationKeys)) {
                if ("error".equals(issue.severity())) {
                    fail(issue.message());
                } else {
                    warn(issue.message());
                }
            }
            if (!stationKeys.isEmpty()) {
                final long unbound = stationKeys.stream().filter(key -> bindings.get(key) == null).count();
                if (unbound > 0) {
                    warn("线路图上还有 " + unbound + " 个站没绑定（会显示「本站未开通」）");
                }
            }
        } catch (RuntimeException e) {
            fail("bindings.json 解析失败：" + e.getMessage());
        }
    }

    private void checkTool(ToolConfig config) {
        final int port = config.toolPort();
        try (ServerSocket socket = new ServerSocket()) {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port));
            ok("工具端口 " + port + " 可用");
        } catch (Exception e) {
            warn("工具端口 " + port + " 被占用，启动时会自动顺延（最多到 8909）");
        }
    }

    private void checkToolsDir() {
        final Path dir = paths.toolsDir();
        if (!Files.isDirectory(dir)) {
            warn("tools/ 目录还没解出（首次启动模组时会自动释放）");
            return;
        }
        final List<Path> jars = Io.listFiles(dir, ".jar");
        if (jars.isEmpty()) {
            warn("tools/ 目录里没有工具 jar");
        } else {
            ok("工具 " + jars.get(0).getFileName());
        }
    }

    private void ok(String message) {
        okCount++;
        out.println("[ OK ] " + message);
    }

    private void warn(String message) {
        warnings.add(message);
        out.println("[WARN] " + message);
    }

    private void fail(String message) {
        failures.add(message);
        out.println("[FAIL] " + message);
    }
}
