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
import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 网页登录会话：token → 账号。
 *
 * <p>有效期由配置 {@code session_days} 决定（默认 30 天，1–365）：Cookie 的 {@code Max-Age}
 * 与服务端的 {@code expiresAt} 用同一个天数，所以到期后浏览器不再带 Cookie、
 * 服务端也会拒绝旧 token，必须重新登录。</p>
 *
 * <p>会话会持久化到 {@code config/caihongcity-portal/sessions.json}，服务器重启后仍然有效
 * （否则「30 天免登录」只在不重启时成立）。文件里是明文 token，等同于浏览器里的 Cookie，
 * 只放在服务端配置目录、不要提交到仓库。</p>
 */
public final class SessionStore {

    public record Session(String token, UUID uuid, String name, long expiresAt) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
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
        final byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        final String token = HexFormat.of().formatHex(bytes);
        final Session session = new Session(token, uuid, name,
                System.currentTimeMillis() + days * 86_400_000L);
        sessions.put(token, session);
        save();
        return session;
    }

    public Session get(String token) {
        if (token == null) {
            return null;
        }
        final Session s = sessions.get(token);
        if (s == null) {
            return null;
        }
        if (s.expiresAt() < System.currentTimeMillis()) {
            sessions.remove(token);
            save();
            return null;
        }
        return s;
    }

    public void revoke(String token) {
        if (token != null && sessions.remove(token) != null) {
            save();
        }
    }

    public void revokeAll(UUID uuid) {
        if (sessions.entrySet().removeIf(e -> e.getValue().uuid().equals(uuid))) {
            save();
        }
    }

    /** 启动时读回未过期的会话；文件坏了就当没有，不阻塞门户启动。 */
    private void load() {
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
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
                    final Session s = new Session(o.get("token").getAsString(),
                            UUID.fromString(o.get("uuid").getAsString()), o.get("name").getAsString(),
                            o.get("expiresAt").getAsLong());
                    if (s.expiresAt() > now) {
                        sessions.put(s.token(), s);
                    }
                } catch (Exception ignored) {
                    // 单条坏数据跳过，不影响其它会话
                }
            }
        } catch (Exception ignored) {
            // 读不出来就当作没有会话
        }
    }

    /** 会话变化就落盘；玩家数量很少，同步写足够。 */
    private synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            final JsonArray array = new JsonArray();
            for (Session s : sessions.values()) {
                final JsonObject o = new JsonObject();
                o.addProperty("token", s.token());
                o.addProperty("uuid", s.uuid().toString());
                o.addProperty("name", s.name());
                o.addProperty("expiresAt", s.expiresAt());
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
}