package com.caihongcity.portal.command;

import com.caihongcity.portal.CaihongPortal;
import com.caihongcity.portal.CommandGuard;
import com.caihongcity.portal.L10n;
import com.caihongcity.portal.PortalConfig;
import com.caihongcity.portal.account.AccountStore;
import com.caihongcity.portal.account.PasswordHash;
import com.caihongcity.portal.account.PendingStore;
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

/** {@code /account create <密码>} 与 {@code /account change <旧密码> <新密码>}。 */
public final class AccountCommand {

    private AccountCommand() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, PortalConfig config,
                                AccountStore accounts, PendingStore pending, VerificationProvider provider) {
        dispatcher.register(CommandManager.literal("account")
                .then(CommandManager.literal("create")
                        .then(CommandManager.argument("password", StringArgumentType.word())
                                .executes(ctx -> create(ctx.getSource(), StringArgumentType.getString(ctx, "password"),
                                        config, accounts, pending, provider))))
                .then(CommandManager.literal("change")
                        .then(CommandManager.argument("old", StringArgumentType.word())
                                .then(CommandManager.argument("new", StringArgumentType.word())
                                        .executes(ctx -> change(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "old"),
                                                StringArgumentType.getString(ctx, "new"),
                                                config, accounts, pending, provider))))));
    }

    private static int create(ServerCommandSource source, String password, PortalConfig config,
                              AccountStore accounts, PendingStore pending, VerificationProvider provider) {
        final ServerPlayerEntity player = requirePlayer(source);
        if (player == null) {
            return 0;
        }
        if (!guard(source, config, provider)) {
            return 0;
        }
        if (accounts.exists(player.getUuid())) {
            source.sendError(L10n.t("acct.exists", "你已经注册过网页账号；改密请用 /account change <旧密码> <新密码>"));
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

    private static int change(ServerCommandSource source, String oldPassword, String newPassword, PortalConfig config,
                              AccountStore accounts, PendingStore pending, VerificationProvider provider) {
        final ServerPlayerEntity player = requirePlayer(source);
        if (player == null) {
            return 0;
        }
        if (!guard(source, config, provider)) {
            return 0;
        }
        if (accounts.authenticate(player.getGameProfile().getName(), oldPassword).isEmpty()) {
            source.sendError(L10n.t("acct.oldWrong", "旧密码不正确"));
            return 0;
        }
        if (!validPassword(source, player.getGameProfile().getName(), newPassword, config)) {
            return 0;
        }
        if (pending.hasActive(player.getUuid())) {
            source.sendError(L10n.t("acct.pending", "已经有一个待验证请求了，请先在浏览器完成，或等它过期"));
            return 0;
        }
        final PendingStore.Pending p = pending.create(PendingStore.Kind.CHANGE, player.getUuid(),
                player.getGameProfile().getName(), PasswordHash.create(newPassword));
        CaihongPortal.LOGGER.info("待验证请求 CHANGE：{}（{}）", p.name(), p.uuid());
        sendLink(source, p, config, provider, false);
        return 1;
    }

    private static ServerPlayerEntity requirePlayer(ServerCommandSource source) {
        if (CommandGuard.underWrapper()) {
            source.sendError(L10n.t("acct.noWrapper", "不要通过 execute / function 执行该命令；请玩家本人在聊天栏直接输入"));
            return null;
        }
        if (source.getEntity() instanceof ServerPlayerEntity player) {
            return player;
        }
        source.sendError(L10n.t("acct.playerOnly", "该命令只能在游戏内由玩家本人执行（防止 execute 冒充）"));
        return null;
    }

    private static boolean guard(ServerCommandSource source, PortalConfig config, VerificationProvider provider) {
        if (!source.getServer().isDedicated()) {
            source.sendError(L10n.t("acct.dedicatedOnly", "网页账户只在专用服务器上可用"));
            return false;
        }
        if (!provider.available()) {
            source.sendError(L10n.t("acct.providerMissing",
                    "服务器还没有配置身份验证方式（config/caihongcity-portal/config.json 的 yggdrasil.api_root）"));
            return false;
        }
        return true;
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
