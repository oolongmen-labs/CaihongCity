package com.caihongcity.currency;

import java.util.Map;

/** 面额表：物品 id → 单张价值。彩虹币 CHB = 100。 */
public final class Denominations {
    public static final Map<String, Integer> TABLE = Map.of(
            "caihongcity:chb", 100
    );

    private Denominations() {}

    public static int valueOf(String itemId) {
        return TABLE.getOrDefault(itemId, 0);
    }
}
