package com.caihongcity.currency;

import com.caihongcity.currency.api.CurrencyApi;
import net.minecraft.util.Identifier;

/**
 * 面额默认值表：物品 id → 新造一张时的缺省面额。
 *
 * <p><b>注意</b>：真正面额挂在物品栈 NBT（{@link CurrencyApi#NBT_DENOMINATION}），
 * 本表只提供缺省值，读写面额请走 {@link CurrencyApi}。
 * 保留这个类是为了让“默认值”与“运行时面额”在代码里显式分离。
 */
public final class Denominations {
    /** 彩虹币默认面额。 */
    public static final int CHB = 100;

    private Denominations() {}

    public static int defaultValueOf(String itemId) {
        Identifier id = Identifier.tryParse(itemId);
        return id == null ? 0 : CurrencyApi.defaultValue(id).orElse(0);
    }
}
