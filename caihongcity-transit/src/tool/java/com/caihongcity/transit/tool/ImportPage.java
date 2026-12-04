package com.caihongcity.transit.tool;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * {@code import-page}：把一个 HTML 装成线路图首页。
 *
 * <p>只允许 HTML；超过 8MB 拒绝（与模组侧的读取上限一致，否则装进去也读不出来）。
 * 目标已存在时必须 {@code --force}，覆盖前自动备份。</p>
 */
public final class ImportPage {

    private static final long MAX_BYTES = 8L * 1024 * 1024;

    private final ToolPaths paths;

    public ImportPage(ToolPaths paths) {
        this.paths = paths;
    }

    public int run(String fileArg, boolean force, PrintStream out) {
        if (fileArg == null || fileArg.isBlank()) {
            out.println("用法：import-page <HTML 文件> [--force]");
            return 2;
        }
        final Path source = Path.of(fileArg).toAbsolutePath().normalize();
        if (!Io.exists(source)) {
            out.println("找不到文件：" + source);
            return 2;
        }
        final long size = Io.size(source);
        if (size > MAX_BYTES) {
            out.println("文件太大（" + Io.humanSize(size) + "），上限 8 MB");
            return 2;
        }
        final String name = source.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!name.endsWith(".html") && !name.endsWith(".htm")) {
            out.println("只接受 .html / .htm（要把 CSS/JS 放进来请用 map/assets/ 目录）");
            return 2;
        }

        final Path target = paths.pageFile();
        paths.ensureDirectories();
        if (Io.exists(target) && !force) {
            out.println("已存在 " + target);
            out.println("如要覆盖请加 --force（覆盖前会自动备份）");
            return 2;
        }

        try {
            final Path backup = Io.backup(target);
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            out.println("已安装首页：" + target + "（" + Io.humanSize(size) + "）");
            if (backup != null) {
                out.println("旧首页已备份：" + backup);
            }
            out.println("配套资源放 " + paths.assetsDir() + "，页面里用 /caihong/assets/... 引用");
            out.println("主题令牌放 " + paths.themeDir().resolve("tokens.css") + "，页面里用 /caihong/theme/tokens.css 引用");
            out.println("刷新线路图页面即生效（无需重启）");
            return 0;
        } catch (Exception e) {
            out.println("安装失败：" + e.getMessage());
            return 1;
        }
    }
}
