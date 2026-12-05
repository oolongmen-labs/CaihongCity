package com.caihongcity.transit.tool;

import java.io.PrintStream;
import java.nio.file.Path;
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
