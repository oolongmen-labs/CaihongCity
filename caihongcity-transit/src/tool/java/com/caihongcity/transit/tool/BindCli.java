package com.caihongcity.transit.tool;

import java.io.PrintStream;
import java.nio.file.Path;
import com.caihongcity.transit.tool.web.BindingStore;
import com.caihongcity.transit.tool.web.RouteCatalog;
import com.caihongcity.transit.tool.web.ToolService;

import java.util.List;
import java.util.Map;

/**
 * {@code bind} 命令：手工维护「线路图节点 ⇄ 游戏车站」的一对一绑定。
 *
 * <p>所有写盘都经由这里，网页只读 bindings.json（网页里的改动需要导出后覆盖文件）。</p>
 */
public final class BindCli {

    private final ToolPaths paths;

    public BindCli(ToolPaths paths) {
        this.paths = paths;
    }

    public int run(String[] args, PrintStream out) {
        final String sub = args.length == 0 ? "list" : args[0];
        if (sub.equals("routes") || sub.equals("route") || sub.equals("history")
                || sub.equals("undo") || sub.equals("redo")) {
            return runRoute(sub, args, out);
        }
        final Path file = paths.bindingsFile();
        if (!Io.exists(file)) {
            out.println("还没有 bindings.json（先 import-rmp 并建立绑定）");
            return 1;
        }
        final Bindings bindings = Bindings.load(file);

        switch (sub) {
            case "list" -> {
                out.println("共 " + bindings.size() + " 条绑定：");
                for (Bindings.Entry e : bindings.all()) {
                    out.println("  " + e.rmpKey() + "  →  " + e.mtrId()
                            + (e.name().isEmpty() ? "" : "  (" + e.name() + ")")
                            + (e.locked() ? "  [locked]" : ""));
                }
                printIssues(bindings, out);
                return 0;
            }
            case "set" -> {
                if (args.length < 3) {
                    out.println("用法：bind set <rmpKey> <mtrId> [名字]");
                    return 2;
                }
                final String rmpKey = args[1];
                final String mtrId = args[2];
                final String name = args.length > 3 ? args[3] : "";
                final String stolen = bindings.rmpOf(mtrId);
                if (stolen != null && !stolen.equals(rmpKey)) {
                    out.println("解除了 " + stolen + "（同一个游戏车站只能绑一个节点）");
                }
                bindings.put(new Bindings.Entry(rmpKey, mtrId, name, "manual", false, Io.now()));
                bindings.save(file);
                out.println("已绑定 " + rmpKey + " → " + mtrId);
                printIssues(bindings, out);
                return 0;
            }
            case "unset" -> {
                if (args.length < 2) {
                    out.println("用法：bind unset <rmpKey 或 mtrId>");
                    return 2;
                }
                final String raw = args[1];
                Bindings.Entry removed = bindings.remove(raw);
                if (removed == null) {
                    removed = bindings.removeByMtr(raw);
                }
                if (removed == null) {
                    out.println("没有这条绑定：" + raw);
                    return 1;
                }
                bindings.save(file);
                out.println("已解绑 " + removed.rmpKey() + " → " + removed.mtrId());
                return 0;
            }
            case "dedupe" -> {
                final boolean dry = args.length > 1 && ("--dry".equals(args[1]) || "-n".equals(args[1]));
                final List<String> dropped = bindings.dedupeByMtr();
                if (dropped.isEmpty()) {
                    out.println("没有多对一的绑定");
                    return 0;
                }
                out.println((dry ? "会解绑 " : "已解绑 ") + dropped.size() + " 条多对一绑定：");
                for (String key : dropped) {
                    out.println("  " + key);
                }
                if (!dry) {
                    bindings.save(file);
                }
                return 0;
            }
            default -> {
                out.println("用法：bind list | set <rmpKey> <mtrId> [名字] | unset <rmpKey|mtrId> | dedupe [--dry]");
                return 2;
            }
        }
    }

    /** 整条交路绑定 / 撤回。数据源与网页端是同一套（MTR 端口从 config/mtr.json 读）。 */
    private int runRoute(String sub, String[] args, PrintStream out) {
        final ToolService service = ToolService.of(paths);
        final BindingStore store = service.bindings();
        switch (sub) {
            case "routes" -> {
                final var lines = RouteCatalog.rmpLines(paths);
                out.println("RMP 交路（" + lines.size() + " 条）：");
                for (RouteCatalog.Line line : lines) {
                    out.println("  " + line.id());
                    out.println("      " + line.label() + "  首站 " + line.stops().get(0).name()
                            + "  末站 " + line.stops().get(line.stops().size() - 1).name());
                }
                final var mtrLines = RouteCatalog.mtrLines(service.mtrRoutes());
                out.println("MTR 交路（" + mtrLines.size() + " 条）：");
                for (RouteCatalog.Line line : mtrLines) {
                    out.println("  " + line.id() + "  " + line.label());
                }
                return 0;
            }
            case "route" -> {
                if (args.length < 7) {
                    out.println("用法：bind route <rmp交路> <RMP起点|-> <RMP终点|-> <mtr交路> <MTR起点|-> <MTR终点|-> [--dry]");
                    return 2;
                }
                final boolean dry = List.of(args).contains("--dry");
                final String rmpStart = "-".equals(args[2]) ? "" : args[2];
                final String rmpEnd = "-".equals(args[3]) ? "" : args[3];
                final String mtrStart = "-".equals(args[5]) ? "" : args[5];
                final String mtrEnd = "-".equals(args[6]) ? "" : args[6];
                final var plan = store.planRoute(args[1], rmpStart, rmpEnd, args[4], mtrStart, mtrEnd);
                out.println(plan.rmpLine().label() + "  →  " + plan.mtrLine().label());
                for (String warning : plan.warnings()) {
                    out.println("  ! " + warning);
                }
                for (var pair : plan.pairs()) {
                    out.println("  " + pair.index() + ". " + pair.rmpName() + "  ↔  " + pair.mtrName()
                            + "  [" + pair.status() + "]");
                }
                if (dry) {
                    out.println("（--dry：没有写盘）");
                    return 0;
                }
                final int bound = store.applyRoute(args[1], rmpStart, rmpEnd, args[4], mtrStart, mtrEnd);
                out.println("已绑定 " + bound + " 站，可撤回：bind undo");
                return 0;
            }
            case "history" -> {
                final var root = store.history().list();
                @SuppressWarnings("unchecked")
                final var items = (java.util.List<Map<String, Object>>) root.get("items");
                out.println("时间线 " + root.get("cursor") + "/" + root.get("maxSeq")
                        + "（最多 " + store.history().CAPACITY + " 步；← 撤回 / → 重做）：");
                for (var item : items) {
                    final boolean current = Boolean.TRUE.equals(item.get("current"));
                    out.println((current ? "  ▸ " : "    ") + "#" + item.get("seq") + "  " + item.get("at")
                            + "  " + item.get("action") + "  " + item.get("detail"));
                }
                return 0;
            }
            case "undo" -> {
                final var result = args.length > 1 ? store.jump(Long.parseLong(args[1])) : store.undo();
                out.println(Boolean.TRUE.equals(result.get("ok"))
                        ? "已撤回到 " + result.get("cursor") + "/" + result.get("maxSeq")
                        : String.valueOf(result.get("error")));
                return Boolean.TRUE.equals(result.get("ok")) ? 0 : 1;
            }
            case "redo" -> {
                final var result = store.redo();
                out.println(Boolean.TRUE.equals(result.get("ok"))
                        ? "已重做到 " + result.get("cursor") + "/" + result.get("maxSeq")
                        : String.valueOf(result.get("error")));
                return Boolean.TRUE.equals(result.get("ok")) ? 0 : 1;
            }
            default -> {
                return 2;
            }
        }
    }

    private static void printIssues(Bindings bindings, PrintStream out) {
        final List<Bindings.Issue> issues = bindings.validate(null);
        if (issues.isEmpty()) {
            return;
        }
        out.println();
        for (Bindings.Issue issue : issues) {
            out.println("[" + issue.severity() + "] " + issue.code() + "：" + issue.message());
        }
    }
}
