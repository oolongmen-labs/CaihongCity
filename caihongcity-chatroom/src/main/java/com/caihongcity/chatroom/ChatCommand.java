package com.caihongcity.chatroom;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/** {@code /caihongchat link|status|stop}。 */
public final class ChatCommand {

    private ChatCommand() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, ChatroomConfig config,
                                LinkCodes codes, ChatWebServer web) {
        dispatcher.register(CommandManager.literal("caihongchat")
                .then(CommandManager.literal("link")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getEntity() instanceof ServerPlayerEntity player)) {
                                ctx.getSource().sendError(Text.literal("控制台请用 /caihongchat link <玩家名>"));
                                return 0;
                            }
                            return issue(ctx.getSource(), player.getGameProfile().getName(), player.getUuid(), config, codes);
                        })
                        .then(CommandManager.argument("player", StringArgumentType.word())
                                .requires(source -> source.hasPermissionLevel(2))
                                .executes(ctx -> {
                                    final String name = StringArgumentType.getString(ctx, "player");
                                    final Optional<GameProfile> profile = ctx.getSource().getServer().getUserCache().findByName(name);
                                    final UUID uuid = profile.map(GameProfile::getId)
                                            .orElseGet(() -> UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)));
                                    return issue(ctx.getSource(), name, uuid, config, codes);
                                })))
                .then(CommandManager.literal("status")
                        .requires(source -> source.hasPermissionLevel(2))
                        .executes(ctx -> {
                            final ServerCommandSource src = ctx.getSource();
                            src.sendFeedback(() -> Text.literal("彩虹市：聊天室"), false);
                            src.sendFeedback(() -> Text.literal("  网页端口 " + config.port() + "（运行中：" + web.running() + "）"), false);
                            src.sendFeedback(() -> Text.literal("  配置 " + ChatroomConfig.path()), false);
                            src.sendFeedback(() -> Text.literal("  在线玩家 " + src.getServer().getPlayerManager().getPlayerList().size()), false);
                            return 1;
                        }))
                .then(CommandManager.literal("stop")
                        .requires(source -> source.hasPermissionLevel(2))
                        .executes(ctx -> {
                            ctx.getSource().sendFeedback(() -> Text.literal("聊天室网页已停止"), true);
                            web.stop();
                            return 1;
                        })));
    }

    private static int issue(ServerCommandSource source, String name, UUID uuid, ChatroomConfig config, LinkCodes codes) {
        final String code = codes.create(uuid, name);
        final Text message = Text.literal("聊天室绑定码：")
                .append(Text.literal(code).formatted(Formatting.AQUA, Formatting.BOLD))
                .append(Text.literal("（" + config.linkCodeMinutes() + " 分钟内有效，网页输入后即以 " + name + " 身份发言）").formatted(Formatting.GRAY));
        source.sendFeedback(() -> message, false);
        source.sendFeedback(() -> Text.literal("打开 http://<服务器地址>:" + config.port() + "/ 输入绑定码").formatted(Formatting.GRAY), false);
        return 1;
    }
}
