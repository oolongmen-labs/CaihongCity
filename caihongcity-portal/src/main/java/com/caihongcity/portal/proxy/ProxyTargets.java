package com.caihongcity.portal.proxy;

import com.caihongcity.portal.CaihongPortal;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 需要统一到门户端口的地图网页（dynmap / squaremap / MTR 原版）的登记表。
 *
 * <p>只做反向代理：门户一个端口对外，内部转发到各模组自己的端口。这些页面**不需要登录**，
 * 匿名直接可看。</p>
 *
 * <p>开关与端口在 {@code config/caihongcity-portal/proxy.json}；没有这个文件时按「装了哪个模组就启用哪个」自动生成。</p>
 */
public final class ProxyTargets {

    public static final String RELATIVE = "config/caihongcity-portal/proxy.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** 一个反代目标。{@code prefix} 以 / 开头、以 / 结尾。 */
    public record Target(String id, String title, String prefix, String backend) {
    }

    private static final List<Target> TARGETS = new ArrayList<>();

    private ProxyTargets() {
    }

    public static synchronized void init() {
        TARGETS.clear();
        final Path path = path();
        JsonObject root = null;
        try {
            if (Files.isRegularFile(path)) {
                root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            } else {
                root = defaults();
                Files.createDirectories(path.getParent());
                Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            CaihongPortal.LOGGER.warn("读取 {} 失败，改用自动探测：{}", RELATIVE, e.toString());
            root = defaults();
        }

        final boolean enabled = !root.has("enabled") || root.get("enabled").getAsBoolean();
        if (!enabled) {
            return;
        }
        final JsonObject targets = root.has("targets") && root.get("targets").isJsonObject()
                ? root.getAsJsonObject("targets") : new JsonObject();

        addIfUsable("dynmap", targets, "Dynmap 地图", "/dynmap/", "dynmap",
                defaultPort(8123, "dynmap/configuration.txt", "plugins/dynmap/configuration.txt",
                        "config/dynmap/configuration.txt", "config/dynmap/config.yml"));
        addIfUsable("squaremap", targets, "Squaremap 地图", "/squaremap/", "squaremap",
                squaremapPort());
        // MTR 原版地图：只有装了 MTR、且没装彩虹市地图（那会把首页整页换掉）时才代理
        final boolean mtrAvailable = isLoaded("mtr") && !isLoaded("caihongcity_map");
        addIfUsable("mtr", targets, "MTR 交通地图", "/mtr/", mtrAvailable ? "auto" : null, mtrPort());

        if (!TARGETS.isEmpty()) {
            CaihongPortal.LOGGER.info("门户反向代理已启用：{}",
                    TARGETS.stream().map(t -> t.id() + " → " + t.backend()).toList());
        }
    }

    /**
     * @param autoKey 自动探测的键；为 null 表示「已探测到不可用」，配置里显式给 backend 才启用
     */
    private static void addIfUsable(String id, JsonObject targets, String defTitle, String defPrefix,
                                    String autoKey, String autoBackend) {
        String title = defTitle;
        String prefix = defPrefix;
        String backend = "";
        boolean enabled = autoKey != null;
        if (targets.has(id) && targets.get(id).isJsonObject()) {
            final JsonObject o = targets.getAsJsonObject(id);
            if (o.has("enabled")) {
                enabled = o.get("enabled").getAsBoolean();
            }
            if (o.has("title")) {
                title = o.get("title").getAsString();
            }
            if (o.has("prefix")) {
                prefix = normalizePrefix(o.get("prefix").getAsString(), defPrefix);
            }
            if (o.has("backend") && !o.get("backend").getAsString().isBlank()) {
                backend = o.get("backend").getAsString().trim();
                enabled = true;
            }
        }
        if (!enabled) {
            return;
        }
        if (backend.isEmpty()) {
            backend = autoBackend == null ? "" : autoBackend;
        }
        if (backend.isEmpty()) {
            CaihongPortal.LOGGER.warn("{} 未探测到端口，{}.targets.{}.backend 留空则跳过", id, RELATIVE, id);
            return;
        }
        TARGETS.add(new Target(id, title, prefix, backend));
    }

    private static String normalizePrefix(String raw, String def) {
        String p = raw.trim();
        if (p.isEmpty()) {
            return def;
        }
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        if (!p.endsWith("/")) {
            p = p + "/";
        }
        return p;
    }

    /** 默认开启哪些。写成 auto 由运行时决定太绕，这里直接按探测结果写死，用户可改。 */
    private static JsonObject defaults() {
        final JsonObject root = new JsonObject();
        root.addProperty("enabled", true);
        final JsonObject targets = new JsonObject();
        targets.add("dynmap", entry(isLoaded("dynmap"), "/dynmap/", "Dynmap 地图"));
        targets.add("squaremap", entry(isLoaded("squaremap"), "/squaremap/", "Squaremap 地图"));
        targets.add("mtr", entry(isLoaded("mtr") && !isLoaded("caihongcity_map"), "/mtr/", "MTR 交通地图"));
        root.add("targets", targets);
        return root;
    }

    private static JsonObject entry(boolean enabled, String prefix, String title) {
        final JsonObject o = new JsonObject();
        o.addProperty("enabled", enabled);
        o.addProperty("prefix", prefix);
        o.addProperty("title", title);
        o.addProperty("backend", "");
        return o;
    }

    private static boolean isLoaded(String modId) {
        try {
            return FabricLoader.getInstance().isModLoaded(modId);
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------------- 端口探测 ----------------

    private static Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    private static String defaultPort(int port, String... candidates) {
        for (String rel : candidates) {
            final Path p = gameDir().resolve(rel);
            if (!Files.isRegularFile(p)) {
                continue;
            }
            try {
                final String text = Files.readString(p, StandardCharsets.UTF_8);
                final Matcher m = Pattern.compile("(?m)^\\s*webserver-port:\\s*(\\d+)").matcher(text);
                if (m.find()) {
                    return "http://127.0.0.1:" + Integer.parseInt(m.group(1));
                }
            } catch (Exception ignored) {
                // 读不到就用默认端口
            }
        }
        return "http://127.0.0.1:" + port;
    }

    private static String squaremapPort() {
        for (String rel : new String[]{"squaremap/config.yml", "config/squaremap/config.yml"}) {
            final Path p = gameDir().resolve(rel);
            if (!Files.isRegularFile(p)) {
                continue;
            }
            try {
                final Integer port = blockPort(Files.readString(p, StandardCharsets.UTF_8), "internal-webserver");
                if (port != null) {
                    return "http://127.0.0.1:" + port;
                }
            } catch (Exception ignored) {
                // 读不到就用默认端口
            }
        }
        return "http://127.0.0.1:8080";
    }

    /** 在 YAML 里找 {@code key:} 这一段，返回段内第一个 {@code port:}。 */
    static Integer blockPort(String yaml, String key) {
        final String[] lines = yaml.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            final Matcher head = Pattern.compile("^(\\s*)" + Pattern.quote(key) + ":\\s*$").matcher(lines[i]);
            if (!head.find()) {
                continue;
            }
            final int indent = head.group(1).length();
            for (int j = i + 1; j < lines.length; j++) {
                final String line = lines[j];
                if (line.isBlank()) {
                    continue;
                }
                final int lineIndent = line.length() - line.replaceAll("^\\s+", "").length();
                if (lineIndent <= indent) {
                    break;
                }
                final Matcher port = Pattern.compile("^\\s*port:\\s*(\\d+)").matcher(line);
                if (port.find()) {
                    return Integer.parseInt(port.group(1));
                }
            }
        }
        return null;
    }

    private static String mtrPort() {
        final Path p = gameDir().resolve("config/mtr.json");
        if (Files.isRegularFile(p)) {
            try {
                final JsonObject o = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject();
                if (o.has("server") && o.getAsJsonObject("server").has("webserverPort")) {
                    return "http://127.0.0.1:" + o.getAsJsonObject("server").get("webserverPort").getAsInt();
                }
            } catch (Exception ignored) {
                // 读不到就用默认端口
            }
        }
        return "http://127.0.0.1:8888";
    }

    // ---------------- 查询 ----------------

    public static List<Target> all() {
        return List.copyOf(TARGETS);
    }

    /** 按前缀匹配，取最长者。 */
    public static Target match(String path) {
        Target best = null;
        for (Target t : TARGETS) {
            if (path.startsWith(t.prefix()) && (best == null || t.prefix().length() > best.prefix().length())) {
                best = t;
            }
        }
        return best;
    }

    public static Path path() {
        return gameDir().resolve(RELATIVE);
    }
}