package com.caihongcity.currency;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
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
 * <p>钱包是存货币物品的容器（无限容量，类似收纳袋），存物逻辑分期实现。
 */
public class CaihongCityCurrency implements ModInitializer {
    public static final String MOD_ID = "caihongcity-currency";
    public static final String CURRENCY_NAMESPACE = "caihongcity";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** 彩虹币（面额 100）的真实物品 id：caihongcity:chb。 */
    public static final Identifier CHB_ID = new Identifier(CURRENCY_NAMESPACE, "chb");
    public static final Identifier WALLET_ID = new Identifier(CURRENCY_NAMESPACE, "wallet");

    public static Item CHB;
    public static Item WALLET;

    @Override
    public void onInitialize() {
        CHB = Registry.register(Registries.ITEM, CHB_ID, new Item(new Item.Settings()));
        WALLET = Registry.register(Registries.ITEM, WALLET_ID, new WalletItem(new Item.Settings().maxCount(1)));

        Registry.register(Registries.ITEM_GROUP, new Identifier(MOD_ID, "currency"), FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.caihongcity-currency.currency"))
                .icon(() -> new ItemStack(CHB))
                .entries((context, entries) -> {
                    entries.add(CHB);
                    entries.add(WALLET);
                })
                .build());

        LOGGER.info("CaihongCity Currency initialized (chb={}, wallet={})", CHB_ID, WALLET_ID);
    }
}
