package com.caihongcity.transit;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 彩虹市：交通 —— 独立子模组骨架。
 *
 * <p>与「彩虹市：地图」互不依赖：本模组只管交通玩法，线路图的渲染、RMP 导入与两图绑定
 * 都在 map 那边。当前还没有玩法实现，只保留入口、日志与配置目录约定
 * （{@code config/caihongcity-transit/}），后续功能按玩家操作链路逐条加。</p>
 */
public final class CaihongTransit implements ModInitializer {

    public static final String MOD_ID = "caihongcity_transit";
    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongTransit");

    @Override
    public void onInitialize() {
        LOGGER.info("彩虹市：交通 {} 已加载（骨架版，暂无玩法实现）", MOD_ID);
    }
}
