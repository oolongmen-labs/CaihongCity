package com.caihongcity.portal.account;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 网页登录会话：{@code token} → 账号。
 *
 * <p>有效期由 {@code session_days} 决定（默认 30 天，1–365），Cookie 的 {@code Max-Age}
 * 与服务端的 {@code expiresAt} 用同一个天数。</p>
 *
 * <p><strong>文件里只存 {@code SHA-256(token)}</strong>：{@code sessions.json} 等同于「所有人的登录态」，
 * 存明文等于存一堆可直接冒用的 Cookie。改用摘要后，拿到文件也只能看到「有这几台设备」。
 * 旧版本留下的明文 {@code token} 行会被读进来（当成有效会话）并在下次落盘时自动换成摘要。</p>
 *
 * <p>每条会话还有一个对外可见的短 {@code id}（摘要前 8 位十六进制）。网页端用它列设备、踢设备；
 * 它无法反推 token，所以可以放心显示。</p>
 */
public final class SessionStore {

    /**
     * 一条会话。
     *
     * @param id      对外短 id（摘要前 8 位），用于「退出这台设备」
     * @param token   浏览器侧的原始 token；只在内存里，落盘时换成 {@code hash}
     * @param created 建立时间
     * @param seen    最近一次带着这个 Cookie 访问的时间（有效期内刷新）
     * @param ip      建立时的来源 IP，{@code ""} 表示未知
     * @param ua      建立时的 User-Agent（截断到 120 字符），用于在页面上分辨设备
     */
    public record Session(String id, String token, String hash, UUID uuid, String name,
                          long created, long seen, long expiresAt, String ip, String ua) {
    }

    /** 页面上展示一条会话用的视图。 */
    public record View(String id, long created, long seen, long expiresAt, String ip, String ua, boolean current) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** 最近活跃时间的刷新粒度：一分钟内多次请求不重复落盘。 */
    private static final long TOUCH_MS = 60_000L;

    private final Map<String, Session> byHash = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final int days;
    private final Path file;

    public SessionStore(int days) {
        this(days, null);
    }

    public SessionStore(int days, Path file) {
        this.days = Math.max(1, days);
        this.file = file;
        load();
    }

    public Session create(UUID uuid, String name) {
        return create(uuid, name, null, null);
    }

    public Session create(UUID uuid, String name, String ip, String userAgent) {
        final byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        final String token = HexFormat.of().formatHex(bytes);
        final String hash = digest(token);
        final long now = System.currentTimeMillis();
        final Session session = new Session(hash.substring(0, 8), token, hash, uuid, name,
                now, now, now + days * 86_400_000L, blank(ip), trim(userAgent));
        byHash.put(hash, session);
        save();
        return session;
    }

    public Session get(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        final String hash = digest(token);
        final Session s = byHash.get(hash);
        if (s == null) {
            return null;
        }
        final long now = System.currentTimeMillis();
        if (s.expiresAt() < now) {
            byHash.remove(hash);
            save();
            return null;
        }
        if (now - s.seen() > TOUCH_MS) {
            final Session touched = new Session(s.id(), s.token(), s.hash(), s.uuid(), s.name(),
                    s.created(), now, s.expiresAt(), s.ip(), s.ua());
            byHash.put(hash, touched);
            save();
            return touched;
        }
        return s;
    }

    /** 当前账号的所有会话，最近的排前面。 */
    public List<View> list(UUID uuid, String currentToken) {
        final String currentHash = currentToken == null ? "" : digest(currentToken);
        final long now = System.currentTimeMillis();
        final List<Session> mine = new ArrayList<>();
        for (Session s : byHash.values()) {
            if (s.uuid().equals(uuid) && s.expiresAt() >= now) {
                mine.add(s);
            }
        }
        mine.sort(Comparator.comparingLong(Session::seen).reversed());
        final List<View> out = new ArrayList<>(mine.size());
        for (Session s : mine) {
            out.add(new View(s.id(), s.created(), s.seen(), s.expiresAt(), s.ip(), s.ua(),
                    s.hash().equals(currentHash)));
        }
        return out;
    }

    public String idOf(String token) {
        final Session s = get(token);
        return s == null ? "" : s.id();
    }

    public void revoke(String token) {
        if (token == null || token.isEmpty()) {
            return;
        }
        if (byHash.remove(digest(token)) != null) {
            save();
        }
    }

    /** 吊销该账号的某一台设备（按对外 id）；只能吊销自己的。 */
    public boolean revokeId(UUID uuid, String id) {
        if (id == null || id.isBlank()) {
            return false;
        }
        final boolean[] done = {false};
        byHash.entrySet().removeIf(e -> {
            final Session s = e.getValue();
            if (s.uuid().equals(uuid) && s.id().equalsIgnoreCase(id)) {
                done[0] = true;
                return true;
            }
            return false;
        });
        if (done[0]) {
            save();
        }
        return done[0];
    }

    public void revokeAll(UUID uuid) {
        if (byHash.entrySet().removeIf(e -> e.getValue().uuid().equals(uuid))) {
            save();
        }
    }

    /** 只保留当前这条，其它设备全部下线。 */
    public int revokeOthers(UUID uuid, String keepToken) {
        final String keep = keepToken == null ? "" : digest(keepToken);
        final int[] n = {0};
        byHash.entrySet().removeIf(e -> {
            final Session s = e.getValue();
            if (s.uuid().equals(uuid) && !s.hash().equals(keep)) {
                n[0]++;
                return true;
            }
            return false;
        });
        if (n[0] > 0) {
            save();
        }
        return n[0];
    }

    // ---------------- 持久化 ----------------

    /** 启动时读回未过期的会话；文件坏了就当没有，不阻塞门户启动。 */
    private void load() {
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        boolean migrated = false;
        try {
            final JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!root.isJsonArray()) {
                return;
            }
            final long now = System.currentTimeMillis();
            for (JsonElement element : root.getAsJsonArray()) {
                if (!element.isJsonObject()) {
                    continue;
                }
                final JsonObject o = element.getAsJsonObject();
                try {
                    String hash;
                    String token = null;
                    if (o.has("hash")) {
                        hash = o.get("hash").getAsString();
                    } else {
                        // 旧格式：明文 token → 就地换成摘要
                        token = o.get("token").getAsString();
                        hash = digest(token);
                        migrated = true;
                    }
                    final long expiresAt = o.get("expiresAt").getAsLong();
                    if (expiresAt <= now) {
                        migrated = true;
                        continue;
                    }
                    final Session s = new Session(
                            hash.substring(0, 8), token == null ? "" : token, hash,
                            UUID.fromString(o.get("uuid").getAsString()), o.get("name").getAsString(),
                            o.has("created") ? o.get("created").getAsLong() : expiresAt - days * 86_400_000L,
                            o.has("seen") ? o.get("seen").getAsLong() : now,
                            expiresAt,
                            o.has("ip") ? o.get("ip").getAsString() : "",
                            o.has("ua") ? o.get("ua").getAsString() : "");
                    byHash.put(hash, s);
                } catch (Exception ignored) {
                    // 单条坏数据跳过，不影响其它会话
                }
            }
        } catch (Exception ignored) {
            // 读不出来就当作没有会话
        }
        if (migrated) {
            save();
        }
    }

    /** 会话变化就落盘；玩家数量很少，同步写足够。文件里永远只有摘要。 */
    private synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            final JsonArray array = new JsonArray();
            for (Session s : byHash.values()) {
                final JsonObject o = new JsonObject();
                o.addProperty("hash", s.hash());
                o.addProperty("uuid", s.uuid().toString());
                o.addProperty("name", s.name());
                o.addProperty("created", s.created());
                o.addProperty("seen", s.seen());
                o.addProperty("expiresAt", s.expiresAt());
                if (!s.ip().isEmpty()) {
                    o.addProperty("ip", s.ip());
                }
                if (!s.ua().isEmpty()) {
                    o.addProperty("ua", s.ua());
                }
                array.add(o);
            }
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.writeString(file, GSON.toJson(array) + System.lineSeparator(), StandardCharsets.UTF_8);
            try {
                final Set<PosixFilePermission> perms = EnumSet.of(PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE);
                Files.setPosixFilePermissions(file, perms);
            } catch (UnsupportedOperationException ignored) {
                // Windows 等没有 POSIX 权限，跳过
            }
        } catch (Exception ignored) {
            // 落盘失败不影响本次登录，只是重启后要重新登录
        }
    }

    private static String digest(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("无法计算会话摘要", e);
        }
    }

    private static String blank(String s) {
        return s == null ? "" : s.trim();
    }

    private static String trim(String ua) {
        if (ua == null) {
            return "";
        }
        final String t = ua.replace('"', ' ').trim();
        return t.length() > 120 ? t.substring(0, 120) : t;
    }
}
