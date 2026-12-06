package com.caihongcity.transit.tool;

import com.caihongcity.transit.tool.web.ToolServer;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 命令行入口。同一份代码有两个宿主：
 * <ul>
 *   <li>独立运行：{@code java -jar caihongcity-transit-tool-<ver>.jar ...}</li>
 *   <li>服务器控制台：{@code /caihongtransit ...}（模组内直接调用 {@link #run}）</li>
 * </ul>
 */
public final class ToolCli {

    /** 与模组版本保持一致；manifest 有 Implementation-Version 时以 manifest 为准。 */
    private static final String FALLBACK_VERSION = "0.1.0";

    public static void main(String[] args) {
        final PrintStream out = Io.utf8(System.out);
        final int code = new ToolCli().run(args, out);
        out.flush();
        if (code != 0) {
            System.exit(code);
        }
    }

    public int run(String[] args, PrintStream out) {
        final List<String> positional = new ArrayList<>();
        String gameDir = null;
        String id = null;
        Integer port = null;
        Boolean allowLan = null;
        boolean force = false;
        // 第一个位置参数之后一律当字面量，否则 legend rect 的负坐标（-625）会被当成未知开关
        boolean literal = false;

        for (int i = 0; i < args.length; i++) {
            final String arg = args[i];
            switch (arg) {
                case "--game-dir", "-g" -> gameDir = value(args, ++i, arg, out);
                case "--id" -> id = value(args, ++i, arg, out);
                case "--port" -> port = parseInt(value(args, ++i, arg, out));
                case "--force", "-f" -> force = true;
                case "--allow-lan" -> allowLan = true;
                case "--only-loopback" -> allowLan = false;
                case "--help", "-h" -> {
                    printHelp(out);
                    return 0;
                }
                default -> {
                    if (!literal && arg.startsWith("-") && arg.length() > 1) {
                        out.println("未知参数：" + arg);
                        printHelp(out);
                        return 2;
                    }
                    positional.add(arg);
                    literal = true;
                }
            }
        }

        final String command = positional.isEmpty() ? "help" : positional.get(0);
        final ToolPaths paths = ToolPaths.resolve(gameDir);

        switch (command) {
            case "help" -> {
                printHelp(out);
                return 0;
            }
            case "version", "--version" -> {
                out.println("caihongcity-transit-tool " + version());
                return 0;
            }
            case "doctor" -> {
                return new Doctor(paths, out).run();
            }
            case "import-page" -> {
                return new ImportPage(paths).run(positional.size() > 1 ? positional.get(1) : null, force, out);
            }
            case "import-rmp" -> {
                return new ImportRmp(paths).run(positional.size() > 1 ? positional.get(1) : null, id, force, out);
            }
            case "bind" -> {
                final String[] rest = positional.subList(1, positional.size()).toArray(new String[0]);
                return new BindCli(paths).run(rest, out);
            }
            case "legend" -> {
                final String[] rest = positional.subList(1, positional.size()).toArray(new String[0]);
                return new Legend(paths).run(rest, out);
            }
            case "tool", "serve", "workbench" -> {
                if (port != null) {
                    out.println("提示：--port 已废弃，端口固定读 config/opanel.json 的 webServerPort（与 OPanel 相同）");
                }
                if (allowLan != null) {
                    out.println("提示：--allow-lan / --only-loopback 已废弃，监听地址同样来自 config/opanel.json 的 webServerHost");
                }
                final ToolServer.Endpoint endpoint = ToolServer.start(paths, out);
                return endpoint == null ? 1 : 0;
            }
            case "stop" -> {
                ToolServer.stopCurrent();
                out.println("线路图工具已停止");
                return 0;
            }
            default -> {
                out.println("未知命令：" + command);
                printHelp(out);
                return 2;
            }
        }
    }

    private static String value(String[] args, int index, String flag, PrintStream out) {
        if (index >= args.length) {
            out.println(flag + " 后面要跟一个值");
            return null;
        }
        return args[index];
    }

    private static Integer parseInt(String raw) {
        try {
            return raw == null ? null : Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String version() {
        final String fromManifest = ToolCli.class.getPackage() == null
                ? null
                : ToolCli.class.getPackage().getImplementationVersion();
        return fromManifest == null || fromManifest.isBlank() ? FALLBACK_VERSION : fromManifest;
    }

    private static void printHelp(PrintStream out) {
        out.println("彩虹市：交通 · 线路图工具 " + version());
        out.println();
        out.println("用法：caihong-transit <命令> [参数]");
        out.println();
        out.println("  doctor                         自检：配置、页面、线路图、样式、绑定、端口");
        out.println("  import-page <html> [--force]   安装自定义首页（覆盖前自动备份）");
        out.println("  import-rmp <json> [--id 名字] [--force]");
        out.println("                                 导入 RMP 存档为 map/rmp/network.json");
        out.println("  bind list | set <rmpKey> <mtrId> [名字] | unset <rmpKey|mtrId> | dedupe [--dry]");
        out.println("                                 维护线路图车站 ⇄ 游戏车站的一对一绑定");
        out.println("  bind routes                    列出 RMP / MTR 两侧的交路");
        out.println("  bind route <rmp交路> <RMP起点|-> <RMP终点|-> <MTR交路> <MTR起点|-> <MTR终点|-> [--dry]");
        out.println("                                 按交路整条对位绑定（网页「绑定整条交路」的等效命令）");
        out.println("  bind history                    查看绑定时间线（游标 / 最多 32 步）");
        out.println("  bind undo [时间点]              撤回一步，或跳到某个时间点（0＝最初）");
        out.println("  bind redo                       重做一步（撤回后、新操作前有效）");
        out.println("  legend list | add <id…> | remove <id…> | clear");
        out.println("                                 管理图例元素（不绑定、不可点）");
        out.println("  legend rect <x1> <y1> <x2> <y2> 按矩形批量框选为图例（RMP 画布坐标）");
        out.println("  tool [--port N] [--allow-lan]  起绑定工作台（默认 127.0.0.1:8899）");
        out.println("  stop                           停掉正在运行的工作台");
        out.println("  version                        版本号");
        out.println("  help                           本说明");
        out.println();
        out.println("全局参数：");
        out.println("  --game-dir <目录>              游戏目录（默认环境变量 CAIHONG_GAME_DIR，再退回当前目录）");
        out.println();
        out.println("在服务器控制台里，把命令换成 /caihongtransit 即可，例如：");
        out.println("  /caihongtransit doctor");
        out.println("  /caihongtransit import-rmp egg-city.json --id egg-city");
        out.println("  /caihongtransit tool");
    }
}
