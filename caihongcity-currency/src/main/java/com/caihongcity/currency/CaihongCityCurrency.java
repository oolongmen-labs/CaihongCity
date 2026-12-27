package com.caihongcity.currency;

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
 * 彩虹市：货币（<b>展品态</b>）。
 *
 * <p>2026-12-27：钢云纪元取消了与彩虹市的货币兼容，而彩虹市是创造模式城建整合包，
 * 彩虹币将改为「抽象数据」而不是物品。因此本模块不再承担任何货币系统职责：
 * 已移除面值 API（{@code api/CurrencyApi}）、钢云纪元兼容层（{@code compat/SteelCloudCompat}）
 * 与开局发放（{@code FirstJoinGrant} / {@code GrantedPlayersState}）。
 *
 * <p>保留的只有<b>展品</b>：{@code caihongcity:chb} 与 {@code caihongcity:wallet} 两个物品、
 * 贴图模型、创造标签页与提示框，让旧存档里的彩虹币与钱包照常显示、照常能开能取。
 * NBT 结构（{@code Denomination}、钱包 {@code Contents}）原样不动，不做数据迁移，
 * 也不再写入任何跨模组契约字段。后续把彩虹币重做成数据化抽象货币时，本模块可整体替换。
 */
public class CaihongCityCurrency implements ModInitializer {
    public static final String MOD_ID = "caihongcity-currency";
    public static final String CURRENCY_NAMESPACE = "caihongcity";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** 彩虹币的物品 id：caihongcity:chb（展品）。 */
    public static final Identifier CHB_ID = new Identifier(CURRENCY_NAMESPACE, "chb");
    /** 钱包的物品 id：caihongcity:wallet（展品）。 */
    public static final Identifier WALLET_ID = new Identifier(CURRENCY_NAMESPACE, "wallet");
    /** 新造彩虹币的默认面额（展品展示用）。 */
    public static final int CHB_DEFAULT_DENOMINATION = 100;

    public static Item CHB;
    public static Item WALLET;

    @Override
    public void onInitialize() {
        CHB = Registry.register(Registries.ITEM, CHB_ID, new Item(new Item.Settings()));
        WALLET = Registry.register(Registries.ITEM, WALLET_ID, new WalletItem(new Item.Settings().maxCount(1)));

        Denominations.register(CHB_ID, CHB_DEFAULT_DENOMINATION);

        Registry.register(Registries.ITEM_GROUP, new Identifier(MOD_ID, "currency"), FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.caihongcity-currency.currency"))
                .icon(() -> new ItemStack(CHB))
                .entries((context, entries) -> {
                    // 按面额各放一份（每份带 CustomModelData，模型换成对应深浅的贴图），
                    // 而不是只放一个“没有面额”的物品——否则创造模式里看只有一个面值。
                    for (int value : Denominations.DENOMINATION_LADDER) {
                        entries.add(Denominations.create(CHB, value, 1));
                    }
                    entries.add(WALLET);
                })
                .build());

        LOGGER.info("CaihongCity currency in exhibit mode: chb={} wallet={} ladder={} "
                + "(no economy API, no cross-mod compatibility, no first-join grant)",
                CHB_ID, WALLET_ID, Denominations.ladderText());
    }
}
