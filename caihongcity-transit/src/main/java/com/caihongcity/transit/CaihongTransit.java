package com.caihongcity.transit;

import com.caihongcity.transit.config.TransitConfig;
import com.caihongcity.transit.web.ThemeFiles;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

public final class CaihongTransit implements ModInitializer {

    public static final String MOD_ID = "caihongcity_transit";
    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongTransit");

    @Override
    public void onInitialize() {
        final TransitConfig config = TransitConfig.load();
        final List<Path> created = ThemeFiles.ensureDirectory();
        if (config.printStartupInfo()) {
            printStartupInfo(config, created);
        }
    }

    private static void printStartupInfo(TransitConfig config, List<Path> created) {
        final Path dir = ThemeFiles.directory();
        final boolean hasCustom = ThemeFiles.exists("index.html");
        final String source;
        if (hasCustom) {
            source = "自定义页面 " + dir.resolve("index.html");
        } else if (config.defaultPage() == TransitConfig.DefaultPage.OFFICIAL) {
            source = "MTR 原版页面（default_page = official）";
        } else {
            source = "彩虹市交通内置页面";
        }

        LOGGER.info("");
        LOGGER.info("========== 彩虹市：交通 ==========");
        LOGGER.info("线路图地址   http://localhost:8888/");
        LOGGER.info("当前首页来源 {}", source);
        LOGGER.info("配置文件     {}  (default_page = builtin | official)", TransitConfig.path());
        LOGGER.info("主题目录     {}", dir);
        LOGGER.info("自定义指引   {}", dir.resolve("README.md"));
        LOGGER.info("详细说明     {}", dir.resolve("CUSTOMIZE.md"));
        LOGGER.info("内置页面源码 {}", dir.resolve("examples").resolve("index.html"));
        LOGGER.info("换成自己的页面：把任意 HTML 放到 {} 即可（支持 /caihong/assets/ 下的静态资源）", dir.resolve("index.html"));
        LOGGER.info("只在原版页面上换肤：放 theme.css / theme.js，并把 default_page 设为 official");
        if (!created.isEmpty()) {
            LOGGER.info("本次新生成：");
            created.forEach(path -> LOGGER.info("  + {}", path));
        }
        LOGGER.info("=================================");
        LOGGER.info("");
    }
}
