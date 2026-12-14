package com.caihongcity.map.command;

import com.caihongcity.map.L10n;
import com.caihongcity.map.tool.ToolCli;
import com.caihongcity.map.tool.ToolPaths;
import com.caihongcity.map.tool.web.ToolAccess;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code /caihongtransit ...}：服务器控制台入口。
 *
 * <p>只给 OP（权限等级 2）用。导入线路图、维护绑定都从这里发起；网页只提供绑定与预览，
 * 样式与页面由服务器上的文件直接决定，网页不能改。{@code tool allow} 把执行者的连接 IP
 * 写进白名单（7 天），其他 IP 打开工具端口会被拒。</p>
 */
public final class MapCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger("CaihongMap");

    private MapCommand() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        // 主用 /caihongmap；/caihongtransit 保留为旧名别名，老脚本与控制台习惯不用改
        dispatcher.register(tree("caihongmap"));
        dispatcher.register(tree("caihongtransit"));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> tree(String name) {
        return CommandManager.literal(name)
                .requires(source -> source.hasPermissionLevel(2))
                .executes(context -> run(context, new String[]{"help"}))
                .then(CommandManager.literal("help").executes(context -> run(context, new String[]{"help"})))
                .then(CommandManager.literal("doctor").executes(context -> run(context, new String[]{"doctor"})))
                .then(CommandManager.literal("tool")
                        .executes(context -> run(context, new String[]{"tool"}))
                        .then(CommandManager.literal("allow").executes(MapCommand::allowTool))
                        .then(CommandManager.literal("whitelist").executes(MapCommand::listWhitelist)))
                .then(CommandManager.literal("stop").executes(context -> run(context, new String[]{"stop"})))
                .then(CommandManager.literal("import-page")
                        .then(CommandManager.argument("file", StringArgumentType.greedyString())
                                .executes(context -> run(context, splitPageArgs(context)))))
                .then(CommandManager.literal("legend")
                        .executes(context -> run(context, new String[]{"legend", "list"}))
                        .then(CommandManager.argument("args", StringArgumentType.greedyString())
                                .executes(context -> run(context, splitSimple(context, "legend")))))
                .then(CommandManager.literal("import-rmp")
                        .then(CommandManager.argument("args", StringArgumentType.greedyString())
                                .executes(context -> run(context, splitRmpArgs(context)))));
    }

    /**
     * {@code /caihongmap tool allow}：把执行者当前连接的 IP 加入白名单，7 天后自动失效。
     *
     * <p>只有玩家能执行——控制台没有“连接地址”，而控制台所在机器本来就通过回环地址直接访问，
     * 不需要也不应该写入白名单。</p>
     */
    private static int allowTool(CommandContext<ServerCommandSource> context) {
        final ServerCommandSource source = context.getSource();
        if (!(source.getEntity() instanceof ServerPlayerEntity player)) {
            source.sendError(L10n.t("cmd.tool.console",
                    "请由游戏内玩家执行：白名单记录的是执行者的连接地址；在服务器本机打开的浏览器不需要授权"));
            return 0;
        }
        final String ip = player.getIp();
        final ToolAccess access = ToolAccess.load(toolPaths());
        try {
            final ToolAccess.Entry entry = access.grant(ip, player.getGameProfile().getName());
            final Text message = L10n.t("cmd.tool.allowed",
                    "已授权 %s 访问线路图工具，有效期至 %s（7 天）", ip, entry.expiresText());
            LOGGER.info("[caihongmap] {}", message.getString());
            source.sendFeedback(() -> message, false);
            return 1;
        } catch (IllegalArgumentException e) {
            source.sendError(Text.literal(e.getMessage()));
            return 0;
        }
    }

    /** {@code /caihongmap tool whitelist}：列出仍在有效期内的条目。 */
    private static int listWhitelist(CommandContext<ServerCommandSource> context) {
        final ToolAccess access = ToolAccess.load(toolPaths());
        final var entries = access.list();
        if (entries.isEmpty()) {
            context.getSource().sendFeedback(() -> Text.literal("白名单为空（本机地址始终放行）"), false);
            return 1;
        }
        final StringBuilder text = new StringBuilder("白名单（" + entries.size() + " 条，本机始终放行）：");
        for (ToolAccess.Entry entry : entries) {
            text.append("\n").append(entry.ip())
                    .append(entry.player().isBlank() ? "" : "（" + entry.player() + "）")
                    .append(" 至 ").append(entry.expiresText());
        }
        final String message = text.toString();
        context.getSource().sendFeedback(() -> Text.literal(message), false);
        return 1;
    }

    private static ToolPaths toolPaths() {
        return ToolPaths.resolve(FabricLoader.getInstance().getGameDir().toAbsolutePath().toString());
    }

    private static String[] splitPageArgs(CommandContext<ServerCommandSource> context) {
        final List<String> args = new ArrayList<>();
        args.add("import-page");
        for (String part : StringArgumentType.getString(context, "file").trim().split("\\s+")) {
            if (!part.isEmpty()) {
                args.add(part);
            }
        }
        return args.toArray(new String[0]);
    }

    /** 直接把剩余参数按空白切开交给工具，例如 {@code legend rect -600 1150 500 1400}。 */
    private static String[] splitSimple(CommandContext<ServerCommandSource> context, String command) {
        final List<String> args = new ArrayList<>();
        args.add(command);
        for (String part : StringArgumentType.getString(context, "args").trim().split("\\s+")) {
            if (!part.isEmpty()) {
                args.add(part);
            }
        }
        return args.toArray(new String[0]);
    }

    /** {@code import-rmp <文件> [名字] [--force]} —— 名字不带空格，够用了。 */
    private static String[] splitRmpArgs(CommandContext<ServerCommandSource> context) {
        final List<String> args = new ArrayList<>();
        args.add("import-rmp");
        String id = null;
        boolean force = false;
        String file = null;
        for (String part : StringArgumentType.getString(context, "args").trim().split("\\s+")) {
            if (part.isEmpty()) {
                continue;
            }
            if ("--force".equals(part)) {
                force = true;
            } else if (file == null) {
                file = part;
            } else if (id == null) {
                id = part;
            }
        }
        if (file != null) {
            args.add(file);
        }
        if (id != null) {
            args.add("--id");
            args.add(id);
        }
        if (force) {
            args.add("--force");
        }
        return args.toArray(new String[0]);
    }

    private static int run(CommandContext<ServerCommandSource> context, String[] args) {
        final List<String> full = new ArrayList<>();
        full.add("--game-dir");
        full.add(FabricLoader.getInstance().getGameDir().toAbsolutePath().toString());
        for (String arg : args) {
            full.add(arg);
        }

        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        final PrintStream stream = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        int code;
        try {
            code = new ToolCli().run(full.toArray(new String[0]), stream);
        } catch (Throwable t) {
            LOGGER.error("执行 /caihongtransit {} 失败", String.join(" ", args), t);
            context.getSource().sendError(L10n.t("cmd.failed", "执行失败：%s", t.getMessage()));
            return 0;
        }
        stream.flush();

        final String output = buffer.toString(StandardCharsets.UTF_8).stripTrailing();
        for (String line : output.split("\n")) {
            LOGGER.info("[caihongtransit] {}", line);
        }
        // 控制台自己会把日志打一遍；只有玩家/命令方块执行时才额外回显，避免控制台重复输出
        final boolean echo = context.getSource().getEntity() != null;
        if (echo && !output.isEmpty()) {
            context.getSource().sendFeedback(() -> Text.literal(output), false);
        }
        if (echo && code != 0) {
            context.getSource().sendError(L10n.t("cmd.exitCode", "退出码 %s（详情见上方输出）", code));
        }
        return code == 0 ? 1 : 0;
    }
}
