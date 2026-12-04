package com.caihongcity.transit.tool;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工具侧读取 {@code config.json}。与模组侧的 {@code TransitConfig} 读同一份文件，
 * 但工具要能离线跑，所以不复用模组的类（那会拖进 Fabric 的依赖）。
 *
 * <p>任何一项非法都只回落到默认值，不抛异常。</p>
 */
public final class ToolConfig {

    public static final int DEFAULT_TOOL_PORT = 8899;
    public static final String DEFAULT_RMP_STYLE = "auto";
    public static final String DEFAULT_RMP_FALLBACK = Styles.DEFAULT_FALLBACK;

    private final Map<String, Object> root;

    private ToolConfig(Map<String, Object> root) {
        this.root = root == null ? new LinkedHashMap<>() : root;
    }

    public static ToolConfig load(Path configFile) {
        if (!Io.exists(configFile)) {
            return new ToolConfig(new LinkedHashMap<>());
        }
        try {
            return new ToolConfig(Json.parseObject(Io.read(configFile)));
        } catch (RuntimeException e) {
            return new ToolConfig(new LinkedHashMap<>());
        }
    }

    public String defaultPage() {
        final String value = Json.string(root, "default_page", "builtin");
        return "official".equalsIgnoreCase(value) ? "official" : "builtin";
    }

    public int toolPort() {
        final Map<String, Object> tool = section("tool");
        final double port = Json.number(tool, "port", DEFAULT_TOOL_PORT);
        final int value = (int) Math.round(port);
        return value >= 1024 && value <= 65535 ? value : DEFAULT_TOOL_PORT;
    }

    public boolean toolAllowLan() {
        return Json.bool(section("tool"), "allow_lan", false);
    }

    public String rmpDefaultStyle() {
        return Json.string(section("rmp"), "default_style", DEFAULT_RMP_STYLE);
    }

    public String rmpDefaultFallback() {
        final String value = Json.string(section("rmp"), "default_fallback", DEFAULT_RMP_FALLBACK);
        return Styles.isFallback(value) ? value : DEFAULT_RMP_FALLBACK;
    }

    public boolean rmpSilentDowngrade() {
        return Json.bool(section("rmp"), "silent_downgrade", true);
    }

    private Map<String, Object> section(String name) {
        final Map<String, Object> section = Json.map(root, name);
        return section == null ? new LinkedHashMap<>() : section;
    }
}
