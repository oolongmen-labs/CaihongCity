package com.caihongcity.portal.chat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.function.Supplier;

/** {@code /caihong chat ...} —— 网页地址与消息管理。 */
final class ChatCommand {

    private ChatCommand() {
    }

    private static LiteralArgumentBuilder<ServerCommandSource> chat() {
        return CommandManager.literal("chat")
                .then(CommandManager.literal("url").executes(ctx -> {
                    final String url = ChatroomModule.pageUrl();
                    feedback(ctx.getSource(), () -> L10n.t("url", "聊天室：%s", url)
                            .formatted(Formatting.AQUA));
                    return 1;
                }))
                // 管理员撤回：软删除，正文清空、保留序号；不改游戏内已发出的聊天，也不写控制台日志
                .then(CommandManager.literal("delete")
                        .requires(src -> src.hasPermissionLevel(2))
                        .then(CommandManager.argument("seq", LongArgumentType.longArg(1))
                                .executes(ctx -> {
                                    final long seq = LongArgumentType.getLong(ctx, "seq");
                                    final ChatStore.Entry entry = ChatroomModule.service().retract(seq);
                                    if (entry == null) {
                                        feedback(ctx.getSource(), () -> L10n.t("delete.miss",
                                                "没有序号 %d 的消息，或它已经被撤回", seq)
                                                .formatted(Formatting.RED));
                                        return 0;
                                    }
                                    feedback(ctx.getSource(), () -> L10n.t("delete.done",
                                            "已撤回 #%d（%s）", seq, entry.name())
                                            .formatted(Formatting.YELLOW));
                                    return 1;
                                })))
                .then(CommandManager.literal("stats").executes(ctx -> {
                    final ChatService svc = ChatroomModule.service();
                    feedback(ctx.getSource(), () -> L10n.t("stats",
                            "聊天室：累计 %d 条，在线 %d 人", svc.latestSeq(), svc.onlineCount())
                            .formatted(Formatting.GRAY));
                    return 1;
                }));
    }

    private static void feedback(ServerCommandSource source, Supplier<Text> text) {
        source.sendFeedback(text, false);
    }

    static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        // 每个根命令单独建 builder：Brigadier 的 builder 不能复用两次
        dispatcher.register(CommandManager.literal("caihong").then(chat()));
        dispatcher.register(CommandManager.literal("chc").then(chat()));
    }
}
