package com.caihongcity.chatroom;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** {@code /caihong chat url} —— 告诉玩家聊天网页在哪。 */
final class ChatCommand {

    private ChatCommand() {
    }

    private static LiteralArgumentBuilder<ServerCommandSource> chat() {
        return CommandManager.literal("chat")
                .then(CommandManager.literal("url").executes(ctx -> {
                    final String url = CaihongChatroom.pageUrl();
                    ctx.getSource().sendFeedback(() -> Text.literal("聊天室：" + url)
                            .formatted(Formatting.AQUA), false);
                    return 1;
                }));
    }

    static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        // 每个根命令单独建 builder：Brigadier 的 builder 不能复用两次
        dispatcher.register(CommandManager.literal("caihong").then(chat()));
        dispatcher.register(CommandManager.literal("chc").then(chat()));
    }
}