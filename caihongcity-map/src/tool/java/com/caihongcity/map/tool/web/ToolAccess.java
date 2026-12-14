package com.caihongcity.map.tool.web;

import com.caihongcity.map.tool.Io;
import com.caihongcity.map.tool.Json;
import com.caihongcity.map.tool.ToolPaths;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 独立工具的访问白名单：按客户端 IP 放行，条目固定 7 天过期。
 *
 * <p>本机（回环地址）始终放行——管理员在服务器上直接开浏览器不需要授权，也不需要写进白名单。
 * 其余地址必须由管理员在游戏内执行 {@code /caihongmap tool allow} 授权，记录写在
 * {@code config/caihongcity-map/tool-access.json}，可手改、可删除文件清空。</p>
 */
public final class ToolAccess {

    public static final String FILE_NAME = "tool-access.json";
    public static final long TTL_MILLIS = 7L * 24L * 60L * 60L * 1000L;

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final Path file;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    private ToolAccess(Path file) {
        this.file = file;
    }

    public static ToolAccess load(ToolPaths paths) {
        final ToolAccess access = new ToolAccess(paths.configDir().resolve(FILE_NAME));
        access.reload();
        return access;
    }

    /** 一条授权：谁、什么时候、到什么时候。 */
    public record Entry(String ip, String player, long grantedAt, long expiresAt) {

        public boolean expired() {
            return expiresAt <= System.currentTimeMillis();
        }

        public String expiresText() {
            return TIME.format(Instant.ofEpochMilli(expiresAt));
        }

        Map<String, Object> toMap() {
            final Map<String, Object> root = new LinkedHashMap<>();
            root.put("ip", ip);
            root.put("player", player);
            root.put("grantedAt", grantedAt);
            root.put("expiresAt", expiresAt);
            return root;
        }
    }

    /** 本机地址：IPv4 回环、IPv6 回环，以及 IPv6 表示的 IPv4 回环。 */
    public static boolean isLocal(String ip) {
        if (ip == null) {
            return false;
        }
        final String key = normalize(ip);
        return "127.0.0.1".equals(key)
                || key.startsWith("127.")
                || "::1".equals(key)
                || "0:0:0:0:0:0:0:1".equals(key);
    }

    /** 把 IPv6 映射的 IPv4（{@code ::ffff:1.2.3.4}）还原成点分十进制。 */
    public static String normalize(String ip) {
        if (ip == null) {
            return null;
        }
        String key = ip.trim();
        if (key.isEmpty()) {
            return null;
        }
        final int scope = key.indexOf('%');
        if (scope > 0) {
            key = key.substring(0, scope);
        }
        if (key.regionMatches(true, 0, "::ffff:", 0, 7) && key.indexOf('.') > 0) {
            key = key.substring(7);
        }
        return key;
    }

    public synchronized boolean allows(String ip) {
        final String key = normalize(ip);
        if (key == null) {
            return false;
        }
        if (isLocal(key)) {
            return true;
        }
        final Entry entry = entries.get(key);
        if (entry == null) {
            return false;
        }
        if (entry.expired()) {
            entries.remove(key);
            save();
            return false;
        }
        return true;
    }

    public synchronized Entry grant(String ip, String player) {
        final String key = normalize(ip);
        if (key == null) {
            throw new IllegalArgumentException("无法识别的 IP 地址：" + ip);
        }
        if (isLocal(key)) {
            throw new IllegalArgumentException("本机地址本来就可以访问，不需要授权");
        }
        final long now = System.currentTimeMillis();
        final Entry entry = new Entry(key, player == null ? "" : player, now, now + TTL_MILLIS);
        entries.put(key, entry);
        save();
        return entry;
    }

    public synchronized boolean revoke(String ip) {
        final String key = normalize(ip);
        if (key == null) {
            return false;
        }
        if (entries.remove(key) == null) {
            return false;
        }
        save();
        return true;
    }

    /** 当前仍在有效期内的条目，顺带清掉过期的。 */
    public synchronized List<Entry> list() {
        prune();
        return new ArrayList<>(entries.values());
    }

    public synchronized int prune() {
        final int before = entries.size();
        entries.entrySet().removeIf(entry -> entry.getValue().expired());
        if (entries.size() != before) {
            save();
        }
        return before - entries.size();
    }

    public Path file() {
        return file;
    }

    private void reload() {
        entries.clear();
        if (!Io.exists(file)) {
            return;
        }
        try {
            final Map<String, Object> root = Json.parseObject(Io.read(file));
            for (Object raw : Json.list(root, "entries")) {
                if (!(raw instanceof Map<?, ?> map)) {
                    continue;
                }
                @SuppressWarnings("unchecked") final Map<String, Object> item = (Map<String, Object>) map;
                final String ip = normalize(Json.string(item, "ip", ""));
                if (ip == null) {
                    continue;
                }
                entries.put(ip, new Entry(ip,
                        Json.string(item, "player", ""),
                        Math.round(Json.number(item, "grantedAt", 0)),
                        Math.round(Json.number(item, "expiresAt", 0))));
            }
        } catch (RuntimeException ignored) {
            // 文件坏了按空白名单处理，不阻塞启动
        }
    }

    private void save() {
        final Map<String, Object> root = new LinkedHashMap<>();
        final List<Object> list = new ArrayList<>();
        for (Entry entry : entries.values()) {
            list.add(entry.toMap());
        }
        root.put("note", "线路图工具白名单：由 /caihongmap tool allow 写入，每条有效期 7 天；本机地址始终放行");
        root.put("entries", list);
        try {
            Io.write(file, Json.writePretty(root) + "\n");
        } catch (RuntimeException ignored) {
            // 写失败不回滚内存状态：重启后按文件内容恢复
        }
    }
}