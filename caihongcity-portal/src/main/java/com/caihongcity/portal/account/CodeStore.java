package com.caihongcity.portal.account;

import com.caihongcity.portal.CaihongPortal;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 游戏内网页登录码：{@code /account code} 发码，网页凭码建号或重设密码。
 *
 * <p>码是 8 位 Crockford Base32（去掉 I/L/O/U，输入时 O→0、I/L→1 容错），约 40 bit；
 * 默认 5 分钟有效、一次性、每个玩家同时只有一个（再发会作废旧码）。</p>
 *
 * <p><strong>文件里不存码，只存 HMAC-SHA256(码, 服务端密钥)</strong>。用 HMAC 而不是业务里普通的
 * {@code 盐 + SHA-256}：码只有 40 bit，密码学哈希在泄露 {@code codes.json} 后可被离线爆破，
 * 而密钥在 {@code config.json} 的 {@code pairing.code_secret} 里、不在同一个文件。</p>
 *
 * <p>码落盘在 {@code config/caihongcity-portal/codes.json}，服务器重启后仍然有效（5 分钟内）。</p>
 */
public final class CodeStore {

    public enum Result {
        /** 码有效并已消费。 */
        OK,
        /** 码不存在、已被用过、或格式不对。 */
        UNKNOWN,
        /** 码存在但已过期。 */
        EXPIRED
    }

    /**
     * 码的用途：{@code PAIR} 是玩家自己在游戏内领的登录码（可建号、可改密），
     * {@code RESET} 是管理员 {@code /account reset <玩家名>} 发的重置码（只对**已有账号**改密，绝不建号）。
     */
    public enum Purpose {
        PAIR, RESET
    }

    public record Redeemed(Result result, UUID uuid, String name, Purpose purpose) {
    }

    private record Entry(String hash, UUID uuid, String name, long expiresAt, Purpose purpose) {
    }

    /** Crockford Base32：没有 I/L/O/U，避免和 1/0/V 看混。 */
    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int LENGTH = 8;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path file;
    private final byte[] secret;
    private final int ttlSeconds;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public CodeStore(Path file, String secret, int ttlSeconds) {
        this.file = file;
        this.secret = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = Math.max(60, ttlSeconds);
        load();
    }

    /** 发一个新码，返回给人看的形态（{@code K7QD-3M2F}）；同一玩家同用途的旧码作废。 */
    public synchronized String issue(UUID uuid, String name, Purpose purpose) {
        purge();
        entries.values().removeIf(e -> e.uuid().equals(uuid) && e.purpose() == purpose);
        String code = generate();
        entries.put(hash(code), new Entry(hash(code), uuid, name,
                System.currentTimeMillis() + ttlSeconds * 1_000L, purpose));
        save();
        return format(code);
    }

    /** 玩家自己领的登录码。 */
    public synchronized String issue(UUID uuid, String name) {
        return issue(uuid, name, Purpose.PAIR);
    }

    /** 校验并消费一个码。无论成功失败都不会把码写进日志。 */
    public synchronized Redeemed redeem(String input) {
        purge();
        final String code = normalize(input);
        if (code == null) {
            return new Redeemed(Result.UNKNOWN, null, null, null);
        }
        final String key = hash(code);
        final Entry entry = entries.remove(key);
        if (entry == null) {
            return new Redeemed(Result.UNKNOWN, null, null, null);
        }
        save();
        if (entry.expiresAt() < System.currentTimeMillis()) {
            return new Redeemed(Result.EXPIRED, entry.uuid(), entry.name(), entry.purpose());
        }
        return new Redeemed(Result.OK, entry.uuid(), entry.name(), entry.purpose());
    }

    /** 当前有效码数量（排查用）。 */
    public synchronized int activeCount() {
        purge();
        return entries.size();
    }

    /** 玩家当前是否已有可用的码（避免重复发码覆盖）。 */
    public synchronized boolean hasActive(UUID uuid) {
        purge();
        return entries.values().stream().anyMatch(e -> e.uuid().equals(uuid));
    }

    /** 作废某玩家的码（例如他刚用 /account change 改过密码）。 */
    public synchronized void revoke(UUID uuid) {
        if (entries.values().removeIf(e -> e.uuid().equals(uuid))) {
            save();
        }
    }

    private void purge() {
        final long now = System.currentTimeMillis();
        if (entries.values().removeIf(e -> e.expiresAt() < now)) {
            save();
        }
    }

    private String generate() {
        final StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String format(String code) {
        return code.substring(0, 4) + "-" + code.substring(4);
    }

    /** 容错解析：大小写、空格、横线都接受，O→0、I/L→1、U→V；长度不对返回 null。 */
    static String normalize(String input) {
        if (input == null) {
            return null;
        }
        final StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < input.length(); i++) {
            char c = Character.toUpperCase(input.charAt(i));
            if (c == 'O') {
                c = '0';
            } else if (c == 'I' || c == 'L') {
                c = '1';
            } else if (c == 'U') {
                c = 'V';
            }
            if (ALPHABET.indexOf(c) >= 0) {
                sb.append(c);
            }
        }
        return sb.length() == LENGTH ? sb.toString() : null;
    }

    /** 摘要前先归一化，保证「发码」和「用码」用的是同一个规范形态。 */
    private String hash(String code) {
        final String normalized = normalize(code);
        if (normalized == null) {
            return "";
        }
        try {
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            // 理论上不会发生；真发生了也不能把明文码落到磁盘上
            throw new IllegalStateException("无法计算登录码摘要", e);
        }
    }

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
                    final Purpose purpose = o.has("purpose")
                            ? Purpose.valueOf(o.get("purpose").getAsString()) : Purpose.PAIR;
                    final Entry e = new Entry(o.get("hash").getAsString(),
                            UUID.fromString(o.get("uuid").getAsString()),
                            o.get("name").getAsString(),
                            o.get("expiresAt").getAsLong(), purpose);
                    if (e.expiresAt() > now) {
                        entries.put(e.hash(), e);
                    }
                } catch (Exception ignored) {
                    // 单条坏数据跳过
                }
            }
        } catch (Exception e) {
            CaihongPortal.LOGGER.warn("读取登录码文件失败，按无码处理：{}", e.toString());
        }
    }

    private synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            final JsonArray array = new JsonArray();
            for (Entry e : entries.values()) {
                final JsonObject o = new JsonObject();
                o.addProperty("hash", e.hash());
                o.addProperty("uuid", e.uuid().toString());
                o.addProperty("name", e.name());
                o.addProperty("expiresAt", e.expiresAt());
                o.addProperty("purpose", e.purpose().name());
                array.add(o);
            }
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            final Path tmp = file.resolveSibling("codes.json.tmp");
            Files.writeString(tmp, GSON.toJson(array) + System.lineSeparator(), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            CaihongPortal.LOGGER.error("保存登录码文件失败：{}", e.toString());
        }
    }
}
