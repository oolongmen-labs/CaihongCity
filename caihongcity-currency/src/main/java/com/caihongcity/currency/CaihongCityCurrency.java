package com.caihongcity.currency;

import com.caihongcity.currency.api.CurrencyApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 彩虹市：货币。
 *
 * <p>彩虹币固定注册在 {@code caihongcity} 命名空间。
 * Mc 的 Identifier 路径强制小写，所以真实 ID 是 {@code caihongcity:chb}；
 * 文档里的 {@code caihongcity:CHB} 只能作为常量名/展示用。
 *
 * <p>面额不再写死在注册处：默认面额 100 只是“新造一张时的缺省值”，
 * 真正面额挂在物品栈 NBT（{@link CurrencyApi#NBT_DENOMINATION}）。
 * 装了 {@code steelcloud-core} 时彩虹市面值 API 停用，改由钢云纪元定义。
 */
public class CaihongCityCurrency implements ModInitializer {
    public static final String MOD_ID = "caihongcity-currency";
    public static final String CURRENCY_NAMESPACE = "caihongcity";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** 彩虹币的真实物品 id：caihongcity:chb。 */
    public static final Identifier CHB_ID = new Identifier(CURRENCY_NAMESPACE, "chb");
    public static final Identifier WALLET_ID = new Identifier(CURRENCY_NAMESPACE, "wallet");
    /** 新造彩虹币的默认面额。 */
    public static final int CHB_DEFAULT_DENOMINATION = 100;

    public static Item CHB;
    public static Item WALLET;

    @Override
    public void onInitialize() {
        CHB = Registry.register(Registries.ITEM, CHB_ID, new Item(new Item.Settings()));
        WALLET = Registry.register(Registries.ITEM, WALLET_ID, new WalletItem(new Item.Settings().maxCount(1)));

        CurrencyApi.register(CHB_ID, CHB_DEFAULT_DENOMINATION);

        Registry.register(Registries.ITEM_GROUP, new Identifier(MOD_ID, "currency"), FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.caihongcity-currency.currency"))
                .icon(() -> new ItemStack(CHB))
                .entries((context, entries) -> {
                    entries.add(CurrencyApi.create(CHB, CHB_DEFAULT_DENOMINATION, 1));
                    entries.add(WALLET);
                })
                .build());

        if (CurrencyApi.isStandalone()) {
            LOGGER.info("CaihongCity currency API active (standalone), chb={} default denomination={}",
                    CHB_ID, CHB_DEFAULT_DENOMINATION);
        } else {
            LOGGER.info("steelcloud-core detected: CaihongCity currency API disabled, "
                    + "denominations are authoritative in SteelCloud (chb={})", CHB_ID);
        }
    }
}
