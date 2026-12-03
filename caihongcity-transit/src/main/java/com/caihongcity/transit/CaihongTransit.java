package com.caihongcity.transit;

import com.caihongcity.transit.web.ThemeFiles;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CaihongTransit implements ModInitializer {

    public static final String MOD_ID = "caihongcity_transit";
    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongTransit");

    @Override
    public void onInitialize() {
        ThemeFiles.ensureDirectory();
        LOGGER.info("彩虹市：交通 已加载；线路图主题目录 = {}", ThemeFiles.directory());
    }
}
