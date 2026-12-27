package com.caihongcity.portal.command;

import com.caihongcity.portal.CaihongPortal;
import com.caihongcity.portal.CommandGuard;
import com.caihongcity.portal.L10n;
import com.caihongcity.portal.PortalConfig;
import com.caihongcity.portal.account.AccountStore;
import com.caihongcity.portal.account.CodeStore;
import com.caihongcity.portal.account.PasswordHash;
import com.caihongcity.portal.account.PendingStore;
import com.caihongcity.portal.account.RecoveryCodes;
import com.caihongcity.portal.account.SessionStore;
import com.caihongcity.portal.auth.VerificationProvider;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * {@code /account code}（游戏内登录码）、{@code /account change <旧> <新>}、
 * {@code /account create <密码>}（老的第三方验证注册，保留为可选）。
 *
 * <p><strong>防冒充</strong>：这几个命令都会修改账号，必须确认「输入命令的人就是那个玩家本人」。
 * 共四道检查，任何一道不通过都直接拒绝、不开新路径：</p>
 * <ol>
 *   <li>{@link CommandGuard#underWrapper()}：顶层命令是 {@code /execute …}/{@code /function …} 就拒绝
 *       （{@code /execute as @p run account code} 在这里挡掉，它不改变 {@code getName()} 但会被记为包装器）；</li>
 *   <li>命令源必须挂着玩家实体（控制台、命令方块、数据包 tick 函数都没有）；</li>
 *   <li>命令源的名字必须等于该实体的游戏名——{@code execute as} 只换实体、保留发起者名字，
 *       所以「名字对不上」是第二道独立的拦截，不依赖 mixin 是否生效；</li>
 *   <li>角色必须挂着真实客户端连接（{@code networkHandler != null}）——其它模组造的假玩家
 *       （Carpet bot、NPC、任务模组）没有连接，即使名字和 UUID 都对也不给发码。</li>
 * </ol>
 */
public final class AccountCommand {

    private AccountCommand() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, PortalConfig config,
                                AccountStore accounts, PendingStore pending, SessionStore sessions,
                                VerificationProvider provider, CodeStore codes) {
        dispatcher.register(CommandManager.literal("account")
                .then(CommandManager.literal("code")
                        .executes(ctx -> code(ctx.getSource(), config, accounts, codes)))
                .then(CommandManager.literal("create")
                        .then(CommandManager.argument("password", StringArgumentType.word())
                                .executes(ctx -> create(ctx.getSource(), StringArgumentType.getString(ctx, "password"),
                                        config, accounts, pending, provider, codes))))
                .then(CommandManager.literal("recover")
                        .executes(ctx -> recover(ctx.getSource(), accounts, config)))
                .then(CommandManager.literal("reset")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> {
                            ctx.getSource().sendError(
                                    L10n.t("acct.resetUsage", "用法：/account reset <玩家名>（需要权限 2）"));
                            return 0;
                        })
                        .then(CommandManager.argument("player", RestOfLineArgument.restOfLine())
                                .executes(ctx -> reset(ctx.getSource(),
                                        RestOfLineArgument.get("player", ctx), accounts, codes, config))))
                .then(CommandManager.literal("change")
                        .then(CommandManager.argument("old", StringArgumentType.word())
                                .then(CommandManager.argument("new", StringArgumentType.word())
                                        .executes(ctx -> change(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "old"),
                                                StringArgumentType.getString(ctx, "new"),
                                                config, accounts, pending, sessions, provider, codes))))));
    }

    /** {@code /account code}：发一个 8 位登录码，私聊只给本人。 */
    private static int code(ServerCommandSource source, PortalConfig config,
                            AccountStore accounts, CodeStore codes) {
        final ServerPlayerEntity player = requirePlayer(source);
        if (player == null || !dedicated(source)) {
            return 0;
        }
        if (codes == null) {
            source.sendError(L10n.t("acct.pairingOff",
                    "服务器关闭了游戏内登录码（config/caihongcity-portal/config.json 的 pairing.enabled）"));
            return 0;
        }
        final String name = player.getGameProfile().getName();
        final String code = codes.issue(player.getUuid(), name);
        // 只在服务端日志记「谁领了码」，码本身不进日志、不进聊天记录
        CaihongPortal.LOGGER.info("已发放网页登录码：{}（{}）", name, player.getUuid());

        final boolean registered = accounts.exists(player.getUuid());
        source.sendFeedback(() -> L10n.t("acct.codeTitle", "[网页登录码] %s（%s 分钟内有效，只显示这一次）",
                        code, minutes(config.pairingCodeTtlSeconds()))
                .formatted(Formatting.GRAY), false);
        source.sendFeedback(() -> Text.literal(code)
                .formatted(Formatting.AQUA, Formatting.BOLD)
                .styled(style -> style
                        .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, code))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                L10n.t("acct.codeHover", "点击复制登录码")))), false);
        source.sendFeedback(() -> L10n.t(registered ? "acct.codeNoteReset" : "acct.codeNote",
                        registered
                                ? "你已经有网页账号：在网页登录页点「用游戏内登录码」，输入这个码并设置新密码即可重设密码（旧密码立即失效）。"
                                : "在网页登录页点「用游戏内登录码」，输入这个码并设置密码即可创建账号。码一次性，用过作废。")
                .formatted(Formatting.DARK_GRAY), false);
        return 1;
    }

    /**
     * {@code /account recover}：给自己换发一张恢复码，私聊只给本人。
     *
     * <p>用途有二：老账号从没领过恢复码（P1 之前注册的），以及自己把恢复码弄丢了。
     * 同样走四道防冒充检查——能拿到新恢复码就等于能改网页口令，权限等级和 {@code /account code} 一致。</p>
     */
    private static int recover(ServerCommandSource source, AccountStore accounts, PortalConfig config) {
        final ServerPlayerEntity player = requirePlayer(source);
        if (player == null || !dedicated(source)) {
            return 0;
        }
        if (!accounts.exists(player.getUuid())) {
            source.sendError(L10n.t("acct.recoverNoAccount",
                    "你还没有网页账号：请先用 /account code 创建，恢复码会一起发给你"));
            return 0;
        }
        final String code = RecoveryCodes.generate();
        if (!accounts.setRecovery(player.getUuid(), RecoveryCodes.hash(code, config.pairingSecret()))) {
            source.sendError(L10n.t("acct.notRegistered", "账号不存在，请先用 /account code 创建"));
            return 0;
        }
        final String name = player.getGameProfile().getName();
        // 只记「谁换发了恢复码」，恢复码本身不进日志
        CaihongPortal.LOGGER.info("已换发网页恢复码：{}（{}）", name, player.getUuid());
        source.sendFeedback(() -> L10n.t("acct.recoverTitle",
                        "[网页恢复码] %s（只显示这一次，请抄到安全的地方）", code)
                .formatted(Formatting.GRAY), false);
        source.sendFeedback(() -> Text.literal(code)
                .formatted(Formatting.AQUA, Formatting.BOLD)
                .styled(style -> style
                        .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, code))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                L10n.t("acct.recoverHover", "点击复制恢复码")))), false);
        source.sendFeedback(() -> L10n.t("acct.recoverNote",
                        "忘记网页密码又进不了游戏时，在网页登录页点「用恢复码找回」，填游戏名 + 这个码 + 新密码；"
                                + "恢复码长期有效，用一次就换新的，旧的立即失效。")
                .formatted(Formatting.DARK_GRAY), false);
        return 1;
    }

    /**
     * {@code /account reset <玩家名>}（权限 2）：给**已有账号**发一个一次性重置码，由管理员转交玩家。
     *
     * <p>这是「玩家进不了游戏、也没保存恢复码」时的最后一条路：管理员只拿到一个 5 分钟、一次性的
     * 改密权，看不到新口令；玩家自己在网页上输码 + 设新密码，改完会拿到新的恢复码。</p>
     */
    private static int reset(ServerCommandSource source, String playerName, AccountStore accounts,
                             CodeStore codes, PortalConfig config) {
        if (playerName == null || playerName.isBlank()) {
            source.sendError(L10n.t("acct.resetUsage", "用法：/account reset <玩家名>（需要权限 2）"));
            return 0;
        }
        if (codes == null) {
            source.sendError(L10n.t("acct.pairingOff",
                    "服务器关闭了游戏内登录码（config/caihongcity-portal/config.json 的 pairing.enabled）"));
            return 0;
        }
        final var account = accounts.byName(playerName);
        if (account.isEmpty()) {
            source.sendError(L10n.t("acct.resetNoAccount", "没有找到网页账号：%s", playerName));
            return 0;
        }
        final java.util.UUID uuid = java.util.UUID.fromString(account.get().uuid());
        final String code = codes.issue(uuid, account.get().name(), CodeStore.Purpose.RESET);
        CaihongPortal.LOGGER.info("已发放重置码：{}（{}），操作者 {}", account.get().name(), uuid,
                source.getName());
        source.sendFeedback(() -> L10n.t("acct.resetTitle",
                        "[重置码] %s（%s 分钟内有效，一次有效）→ %s", code,
                        minutes(config.pairingCodeTtlSeconds()), account.get().name())
                .formatted(Formatting.YELLOW), false);
        source.sendFeedback(() -> Text.literal(code)
                .formatted(Formatting.AQUA, Formatting.BOLD)
                .styled(style -> style
                        .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, code))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                L10n.t("acct.codeHover", "点击复制登录码")))), false);
        source.sendFeedback(() -> L10n.t("acct.resetNote",
                        "把这个码交给玩家：他在网页登录页点「用管理员重置码」，输码 + 新密码即可。"
                                + "码一次性，只对 %s 的账号生效，不会新建账号。", account.get().name())
                .formatted(Formatting.DARK_GRAY), false);
        return 1;
    }

    private static int create(ServerCommandSource source, String password, PortalConfig config,
                              AccountStore accounts, PendingStore pending,
                              VerificationProvider provider, CodeStore codes) {
        final ServerPlayerEntity player = requirePlayer(source);
        if (player == null || !dedicated(source)) {
            return 0;
        }
        if (accounts.exists(player.getUuid())) {
            source.sendError(L10n.t("acct.exists",
                    "你已经注册过网页账号；改密请用 /account change <旧密码> <新密码>，忘记密码用 /account code"));
            return 0;
        }
        if (!provider.available()) {
            // 配了游戏内登录码就不必配第三方验证，直接引导过去
            source.sendError(codes != null
                    ? L10n.t("acct.useCode", "本服不需要第三方验证：请改用 /account code 领取网页登录码")
                    : L10n.t("acct.providerMissing",
                    "服务器还没有配置身份验证方式（config/caihongcity-portal/config.json 的 pairing.enabled 或 yggdrasil.api_root）"));
            return 0;
        }
        if (!validPassword(source, player.getGameProfile().getName(), password, config)) {
            return 0;
        }
        if (pending.hasActive(player.getUuid())) {
            source.sendError(L10n.t("acct.pending", "已经有一个待验证请求了，请先在浏览器完成，或等它过期"));
            return 0;
        }
        final PendingStore.Pending p = pending.create(PendingStore.Kind.CREATE, player.getUuid(),
                player.getGameProfile().getName(), PasswordHash.create(password));
        CaihongPortal.LOGGER.info("待验证请求 CREATE：{}（{}）", p.name(), p.uuid());
        sendLink(source, p, config, provider, true);
        return 1;
    }

    private static int change(ServerCommandSource source, String oldPassword, String newPassword,
                              PortalConfig config, AccountStore accounts, PendingStore pending,
                              SessionStore sessions, VerificationProvider provider, CodeStore codes) {
        final ServerPlayerEntity player = requirePlayer(source);
        if (player == null || !dedicated(source)) {
            return 0;
        }
        final String name = player.getGameProfile().getName();
        if (accounts.authenticate(name, oldPassword).isEmpty()) {
            source.sendError(L10n.t("acct.oldWrong", "旧密码不正确"));
            return 0;
        }
        if (!validPassword(source, name, newPassword, config)) {
            return 0;
        }
        // 有游戏内登录码就说明信任根是「能进服、能在自己聊天栏敲命令」，改密不必再去浏览器
        if (codes != null) {
            if (!accounts.changePassword(player.getUuid(), PasswordHash.create(newPassword))) {
                source.sendError(L10n.t("acct.notRegistered", "账号不存在，请先用 /account code 创建"));
                return 0;
            }
            sessions.revokeAll(player.getUuid());
            codes.revoke(player.getUuid());
            CaihongPortal.LOGGER.info("网页密码已修改：{}（{}）", name, player.getUuid());
            source.sendFeedback(() -> L10n.t("acct.changed",
                    "网页密码已修改，所有网页会话已失效，请用新密码重新登录").formatted(Formatting.GREEN), false);
            return 1;
        }
        if (!provider.available()) {
            source.sendError(L10n.t("acct.providerMissing",
                    "服务器还没有配置身份验证方式（config/caihongcity-portal/config.json 的 pairing.enabled 或 yggdrasil.api_root）"));
            return 0;
        }
        if (pending.hasActive(player.getUuid())) {
            source.sendError(L10n.t("acct.pending", "已经有一个待验证请求了，请先在浏览器完成，或等它过期"));
            return 0;
        }
        final PendingStore.Pending p = pending.create(PendingStore.Kind.CHANGE, player.getUuid(),
                name, PasswordHash.create(newPassword));
        CaihongPortal.LOGGER.info("待验证请求 CHANGE：{}（{}）", p.name(), p.uuid());
        sendLink(source, p, config, provider, false);
        return 1;
    }

    // ---------------- 防冒充 ----------------

    /**
     * 只接受「玩家本人在自己的聊天栏直接输入」。
     *
     * @return 玩家实体；不满足条件时已向命令源报错并返回 null
     */
    private static ServerPlayerEntity requirePlayer(ServerCommandSource source) {
        // 1) 顶层是 execute / function：挡 /execute as、/execute at … run account
        if (CommandGuard.underWrapper()) {
            CaihongPortal.LOGGER.warn("拒绝经 execute/function 执行的账号命令：{}", source.getName());
            source.sendError(L10n.t("acct.noWrapper",
                    "不要通过 execute / function 执行该命令；请玩家本人在聊天栏直接输入"));
            return null;
        }
        // 2) 必须挂着玩家实体：控制台、命令方块、数据包函数都没有
        if (!(source.getEntity() instanceof ServerPlayerEntity player)) {
            source.sendError(L10n.t("acct.playerOnly",
                    "该命令只能在游戏内由玩家本人执行（防止 execute 冒充）"));
            return null;
        }
        // 3) 发起者名字必须等于角色名：execute as 换实体不换名字，这里再独立拦一次
        final String issuer = source.getName() == null ? "" : source.getName();
        final String playerName = player.getGameProfile().getName();
        if (!issuer.equalsIgnoreCase(playerName)) {
            CaihongPortal.LOGGER.warn("拒绝账号命令：命令源 {} 与角色 {} 不一致（疑似 execute as 冒充）",
                    issuer, playerName);
            source.sendError(L10n.t("acct.nameMismatch",
                    "命令发起者与角色不一致，已拒绝（防止 execute 冒充）"));
            return null;
        }
        // 4) 必须是真实客户端连接：假玩家（Carpet bot / NPC / 任务模组的假实体）没有网络连接
        if (player.networkHandler == null) {
            source.sendError(L10n.t("acct.fakePlayer",
                    "该角色不是真实玩家连接（疑似假玩家），不能用这条命令"));
            return null;
        }
        return player;
    }

    private static boolean dedicated(ServerCommandSource source) {
        if (source.getServer() != null && source.getServer().isDedicated()) {
            return true;
        }
        source.sendError(L10n.t("acct.dedicatedOnly", "网页账户只在专用服务器上可用"));
        return false;
    }

    private static boolean validPassword(ServerCommandSource source, String name, String password, PortalConfig config) {
        if (password.length() < config.minPasswordLength() || password.length() > 64) {
            source.sendError(L10n.t("acct.passwordLength", "密码长度需要在 %s–64 个字符之间", config.minPasswordLength()));
            return false;
        }
        if (password.equalsIgnoreCase(name)) {
            source.sendError(L10n.t("acct.passwordSameAsName", "密码不能和角色名相同"));
            return false;
        }
        return true;
    }

    private static String minutes(int seconds) {
        return seconds % 60 == 0 ? String.valueOf(seconds / 60) : String.format(java.util.Locale.ROOT, "%.0f", seconds / 60.0);
    }

    private static void sendLink(ServerCommandSource source, PendingStore.Pending pending, PortalConfig config,
                                 VerificationProvider provider, boolean create) {
        final String url = config.baseUrl() + "/verify?token=" + pending.token();
        source.sendFeedback(() -> L10n.t(create ? "acct.linkTitleCreate" : "acct.linkTitleChange",
                        create ? "[创建网页账号] 请在 %s 分钟内打开下面的链接，用 %s 验证身份："
                               : "[修改网页密码] 请在 %s 分钟内打开下面的链接，用 %s 验证身份：",
                        config.pendingMinutes(), provider.title())
                .formatted(Formatting.GRAY), false);
        source.sendFeedback(() -> Text.literal(url)
                .formatted(Formatting.AQUA, Formatting.UNDERLINE)
                .styled(style -> style
                        .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                L10n.t("acct.linkHover", "点击在浏览器打开")))
                        ), false);
        source.sendFeedback(() -> L10n.t(create ? "acct.linkNoteCreate" : "acct.linkNoteChange",
                        create ? "验证通过后，创建网页账号才会生效；链接一次性、过期作废。"
                               : "验证通过后，重新设置密码才会生效；链接一次性、过期作废。")
                .formatted(Formatting.DARK_GRAY), false);
    }
}
