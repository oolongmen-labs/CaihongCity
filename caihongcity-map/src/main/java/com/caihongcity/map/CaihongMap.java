package com.caihongcity.map;

import com.caihongcity.map.command.MapCommand;
import com.caihongcity.map.config.MapConfig;
import com.caihongcity.map.web.ThemeFiles;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class CaihongMap implements ModInitializer {

    public static final String MOD_ID = "caihongcity_map";
    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongMap");

    @Override
    public void onInitialize() {
        L10n.registerIntoServerLang();
        final MapConfig config = MapConfig.load();
        final List<Path> created = new ArrayList<>(ThemeFiles.ensureDirectory());

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                MapCommand.register(dispatcher));

        // 线路图工具：独立监听 config/caihongcity-map/config.json 的 tool.port，IP 白名单放行
        OpanelCompat.registerJoinNotice();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            OpanelCompat.logStartupState();
            ToolBootstrap.start();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ToolBootstrap.stop());

        if (config.printStartupInfo()) {
            printStartupInfo(config, created);
        }
    }

    private static void printStartupInfo(MapConfig config, List<Path> created) {
        final Path dir = ThemeFiles.directory();
        final boolean hasCustom = ThemeFiles.exists("index.html");
        final String source;
        if (hasCustom) {
            source = "自定义页面 " + dir.resolve("index.html");
        } else if (config.defaultPage() == MapConfig.DefaultPage.OFFICIAL) {
            source = "MTR 原版页面（default_page = official）";
        } else {
            source = "彩虹市交通内置页面";
        }

        final Path rmpDir = dir.resolve("rmp");
        final boolean hasNetwork = Files.isRegularFile(rmpDir.resolve("network.json"));
        final boolean hasBindings = Files.isRegularFile(rmpDir.resolve("bindings.json"));

        LOGGER.info("");
        LOGGER.info("========== 彩虹市：地图 ==========");
        LOGGER.info("线路图地址   http://localhost:8888/");
        LOGGER.info("当前首页来源 {}", source);
        LOGGER.info("配置文件     {}  (default_page = builtin | official)", MapConfig.path());
        LOGGER.info("主题目录     {}", dir);
        LOGGER.info("自定义指引   {}", dir.resolve("README.md"));
        LOGGER.info("详细说明     {}", dir.resolve("CUSTOMIZE.md"));
        LOGGER.info("内置页面源码 {}", dir.resolve("examples").resolve("index.html"));
        LOGGER.info("换成自己的页面：把任意 HTML 放到 {} 即可（支持 /caihong/assets/ 下的静态资源）", dir.resolve("index.html"));
        LOGGER.info("只在原版页面上换肤：放 theme.css / theme.js，并把 default_page 设为 official");
        LOGGER.info("--- 线路图工具（写盘只走这里，网页只读；样式与页面直接放文件）---");
        LOGGER.info("控制台用法   /caihongtransit doctor | import-page <文件> | import-rmp <文件> [名字] | tool | tool allow | tool whitelist | stop");
        LOGGER.info("访问授权     玩家在游戏内执行 /caihongmap tool allow，把该玩家当前 IP 加入白名单（7 天）；本机地址始终放行");
        LOGGER.info("离线用法     java -jar mods/caihongcity-map-{}.jar --game-dir <游戏目录> doctor（同一个 jar，无内置子程序）", "");
        LOGGER.info("              静态资源：map/ 下放页面，map/rmp/ 下放 network.json / bindings.json，写盘只走控制台或上面的命令");
        LOGGER.info("标准线路图   {}（{}）", rmpDir.resolve("network.json"), hasNetwork ? "已导入" : "未导入");
        LOGGER.info("绑定文件     {}（{}）", rmpDir.resolve("bindings.json"), hasBindings ? "已有" : "无");
        LOGGER.info("默认样式     {}，副方案 {}，降级提示 {}", config.rmpDefaultStyle(),
                config.rmpDefaultFallback(), config.rmpSilentDowngrade() ? "静默" : "弹窗");
        if (!created.isEmpty()) {
            LOGGER.info("本次新生成：");
            created.forEach(path -> LOGGER.info("  + {}", path));
        }
        LOGGER.info("=================================");
        LOGGER.info("");
    }
}
