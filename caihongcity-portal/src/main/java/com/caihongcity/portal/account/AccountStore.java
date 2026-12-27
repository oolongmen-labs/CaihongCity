package com.caihongcity.portal.account;

import com.caihongcity.portal.CaihongPortal;
import com.caihongcity.portal.PortalConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 网页账号：UUID 唯一，账号名 = 注册时的游戏名（改名后同步）。
 *
 * <p>存 {@code config/caihongcity-portal/accounts.json}，写临时文件再原子替换；
 * 单进程内所有读写串行化，账号量级几百以内足够。</p>
 */
public final class AccountStore {

    /**
     * 一条网页账号。
     *
     * @param recovery {@code HMAC-SHA256(恢复码)}，空串表示还没发过（老账号）；明文恢复码从不落盘
     */
    public record Account(String uuid, String name, PasswordHash.Record password,
                          long createdAt, String verifiedVia, long updatedAt, String recovery) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path file;
    private final Map<String, Account> accounts = new LinkedHashMap<>();

    public AccountStore() {
        this(PortalConfig.configDir().resolve("accounts.json"));
    }

    public AccountStore(Path file) {
        this.file = file;
        load();
    }

    private synchronized void load() {
        try {
            if (!Files.isRegularFile(file)) {
                return;
            }
            final JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!root.has("accounts") || !root.get("accounts").isJsonObject()) {
                return;
            }
            final JsonObject map = root.getAsJsonObject("accounts");
            for (String uuid : map.keySet()) {
                final JsonObject o = map.getAsJsonObject(uuid);
                accounts.put(uuid, new Account(
                        uuid,
                        o.get("name").getAsString(),
                        PasswordHash.Record.fromJson(o.getAsJsonObject("password")),
                        o.has("created") ? o.get("created").getAsLong() : 0L,
                        o.has("verified_via") ? o.get("verified_via").getAsString() : "",
                        o.has("updated") ? o.get("updated").getAsLong() : 0L,
                        o.has("recovery") && !o.get("recovery").isJsonNull() ? o.get("recovery").getAsString() : ""));
            }
            CaihongPortal.LOGGER.info("已载入 {} 个网页账号", accounts.size());
        } catch (Exception e) {
            CaihongPortal.LOGGER.error("读取账号文件失败：{}", e.toString());
        }
    }

    private synchronized void save() {
        try {
            final JsonObject root = new JsonObject();
            root.addProperty("version", 1);
            final JsonObject map = new JsonObject();
            for (Account a : accounts.values()) {
                final JsonObject o = new JsonObject();
                o.addProperty("name", a.name());
                o.add("password", a.password().toJson());
                o.addProperty("created", a.createdAt());
                o.addProperty("verified_via", a.verifiedVia());
                o.addProperty("updated", a.updatedAt());
                if (a.recovery() != null && !a.recovery().isEmpty()) {
                    o.addProperty("recovery", a.recovery());
                }
                map.add(a.uuid(), o);
            }
            root.add("accounts", map);
            Files.createDirectories(file.getParent());
            final Path tmp = file.resolveSibling("accounts.json.tmp");
            Files.writeString(tmp, GSON.toJson(root) + System.lineSeparator(), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            CaihongPortal.LOGGER.error("保存账号文件失败：{}", e.toString());
        }
    }

    public synchronized boolean exists(UUID uuid) {
        return accounts.containsKey(uuid.toString());
    }

    public synchronized Optional<Account> byUuid(UUID uuid) {
        return Optional.ofNullable(accounts.get(uuid.toString()));
    }

    public synchronized Optional<Account> byName(String name) {
        if (name == null) {
            return Optional.empty();
        }
        final String key = name.toLowerCase(Locale.ROOT);
        return accounts.values().stream().filter(a -> a.name().toLowerCase(Locale.ROOT).equals(key)).findFirst();
    }

    /** 账号名 + 密码校验；失败统一返回 empty，调用方不要区分“无此账号/密码错”。 */
    public synchronized Optional<Account> authenticate(String name, String password) {
        final Optional<Account> account = byName(name);
        if (account.isPresent() && PasswordHash.verify(password, account.get().password())) {
            return account;
        }
        return Optional.empty();
    }

    public synchronized boolean create(UUID uuid, String name, PasswordHash.Record password, String verifiedVia) {
        if (accounts.containsKey(uuid.toString()) || byName(name).isPresent()) {
            return false;
        }
        final long now = System.currentTimeMillis();
        accounts.put(uuid.toString(), new Account(uuid.toString(), name, password, now, verifiedVia, now, ""));
        save();
        return true;
    }

    public synchronized boolean changePassword(UUID uuid, PasswordHash.Record password) {
        final Account old = accounts.get(uuid.toString());
        if (old == null) {
            return false;
        }
        // 换口令不动恢复码：只有显式 setRecovery 才会覆盖，避免「改密顺手把第二把钥匙弄丢」
        accounts.put(uuid.toString(), new Account(old.uuid(), old.name(), password,
                old.createdAt(), old.verifiedVia(), System.currentTimeMillis(), old.recovery()));
        save();
        return true;
    }

    /** 进服时同步显示名（玩家改名后账号跟着改；新名字被占用则保留旧名）。 */
    public synchronized void syncName(UUID uuid, String name) {
        final Account old = accounts.get(uuid.toString());
        if (old == null || old.name().equals(name)) {
            return;
        }
        final Optional<Account> occupied = byName(name);
        if (occupied.isPresent() && !occupied.get().uuid().equals(uuid.toString())) {
            return;
        }
        accounts.put(uuid.toString(), new Account(old.uuid(), name, old.password(),
                old.createdAt(), old.verifiedVia(), System.currentTimeMillis(), old.recovery()));
        save();
    }

    /**
     * 换发恢复码（只存摘要）。
     *
     * @return 账号不存在时返回 false
     */
    public synchronized boolean setRecovery(UUID uuid, String hash) {
        final Account old = accounts.get(uuid.toString());
        if (old == null) {
            return false;
        }
        accounts.put(uuid.toString(), new Account(old.uuid(), old.name(), old.password(),
                old.createdAt(), old.verifiedVia(), System.currentTimeMillis(), hash == null ? "" : hash));
        save();
        return true;
    }
}
