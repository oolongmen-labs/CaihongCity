package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.Json;
import com.caihongcity.transit.tool.ToolPaths;
import org.mindrot.jbcrypt.BCrypt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 与 OPanel 共用的配置文件 {@code config/opanel.json}。
 *
 * <p>字段、默认值、密钥生成方式、初始密钥文件位置全部对齐 OPanel 2.2.x：
 * 这样没装 OPanel 时我们自己起的工具用的就是同一把密钥，之后装 OPanel 可以直接沿用。</p>
 *
 * <p>只在“文件不存在”或“密钥为空”时写盘；OPanel 运行时绝不回写（避免两边互相覆盖）。</p>
 */
public final class OpanelConfig {

    public static final int DEFAULT_PORT = 3000;
    public static final String DEFAULT_HOST = "0.0.0.0";
    public static final int BCRYPT_COST = 12;

    private static final int KEY_LENGTH = 16;
    private static final String KEY_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789@$";
    private static final String TEMPLATE = """
            # Remember to DELETE this file for your server security!
            # 为了您服务器的安全，请记得删除此文件！

            """;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Path configFile;
    private final Path keyFile;
    private final Map<String, Object> root;

    private OpanelConfig(Path configFile, Path keyFile, Map<String, Object> root) {
        this.configFile = configFile;
        this.keyFile = keyFile;
        this.root = root;
    }

    public static OpanelConfig load(ToolPaths paths) {
        final Path file = paths.gameDir().resolve("config").resolve("opanel.json");
        final Path keyFile = paths.gameDir().resolve("opanel").resolve("INITIAL_ACCESS_KEY.txt");
        Map<String, Object> root = null;
        if (Io.exists(file)) {
            try {
                root = Json.parseObject(Io.read(file));
            } catch (RuntimeException ignored) {
                root = null;
            }
        }
        if (root == null) {
            root = defaults();
        }
        return new OpanelConfig(file, keyFile, root);
    }

    /** OPanel 2.2.x 的完整默认结构；少写字段会让 OPanel 读到 0 值。 */
    private static Map<String, Object> defaults() {
        final Map<String, Object> map = new LinkedHashMap<>();
        map.put("accessKey", "");
        map.put("salt", "");
        map.put("webServerHost", DEFAULT_HOST);
        map.put("webServerPort", DEFAULT_PORT);
        map.put("mcdrSocketPort", 25576);
        map.put("mapPrerenderConcurrent", 4);
        map.put("monitorSnapshotInterval", 1000);
        map.put("monitorHistoryEnabled", true);
        map.put("monitorHistoryMinuteRetentionDays", 7);
        map.put("monitorHistoryQuarterHourRetentionDays", 90);
        map.put("monitorHistoryHourlyRetentionDays", 365);
        map.put("serverRestartDelay", 10);
        map.put("cookieSecure", false);
        map.put("proxyHeaders", false);
        map.put("oidcEnabled", false);
        map.put("oidcDiscoveryUrl", "");
        map.put("oidcClientId", "");
        map.put("oidcClientSecret", "");
        map.put("oidcDisplayName", "OIDC");
        return map;
    }

    public int port() {
        final double value = Json.number(root, "webServerPort", DEFAULT_PORT);
        final int port = (int) Math.round(value);
        return port >= 1 && port <= 65535 ? port : DEFAULT_PORT;
    }

    public String host() {
        final String value = Json.string(root, "webServerHost", DEFAULT_HOST);
        return value == null || value.isBlank() ? DEFAULT_HOST : value;
    }

    public boolean hasKey() {
        final String key = Json.string(root, "accessKey", "");
        return key != null && !key.isBlank();
    }

    /**
     * 对齐 OPanel 的首启行为：没有密钥就生成 16 位随机串，存哈希，明文写
     * {@code opanel/INITIAL_ACCESS_KEY.txt}（同样的两行提示 + 密钥）。
     *
     * @return 新生成的明文密钥；已有密钥时返回 {@code null}
     */
    public synchronized String initializeKeyIfMissing() {
        if (hasKey()) {
            return null;
        }
        final String plain = randomKey();
        root.put("accessKey", hash(plain));
        if (Json.string(root, "salt", "").isBlank()) {
            root.put("salt", randomKey(6));
        }
        save();
        writeInitialKeyFile(plain);
        return plain;
    }

    /** 首次登录成功后删除明文密钥文件（与 OPanel 一致）。 */
    public synchronized void clearInitialKeyFile() {
        try {
            Files.deleteIfExists(keyFile);
        } catch (IOException ignored) {
            // 删不掉不影响登录，下一次启动会再尝试
        }
    }

    public boolean verify(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return false;
        }
        final String stored = Json.string(root, "accessKey", "");
        if (stored == null || stored.isBlank()) {
            return false;
        }
        return BCrypt.checkpw(prehash(plaintext), stored);
    }

    public static String hash(String plaintext) {
        return BCrypt.hashpw(prehash(plaintext), BCrypt.gensalt(BCRYPT_COST));
    }

    /** OPanel：先 SHA-256 再 Base64，最后交给 BCrypt。 */
    private static String prehash(String plaintext) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    public Path configFile() {
        return configFile;
    }

    public Path keyFile() {
        return keyFile;
    }

    private void save() {
        Io.write(configFile, Json.writePretty(root));
    }

    private void writeInitialKeyFile(String plain) {
        try {
            Files.createDirectories(keyFile.getParent());
            Files.writeString(keyFile, TEMPLATE + plain, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("无法写入初始密钥文件：" + keyFile, e);
        }
    }

    private static String randomKey() {
        return randomKey(KEY_LENGTH);
    }

    private static String randomKey(int length) {
        final StringBuilder builder = new StringBuilder(length);
        while (builder.length() < length) {
            builder.append(KEY_CHARS.charAt(RANDOM.nextInt(KEY_CHARS.length())));
        }
        return builder.toString();
    }
}
