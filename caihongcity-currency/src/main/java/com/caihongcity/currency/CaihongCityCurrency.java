package com.caihongcity.currency;

import com.caihongcity.currency.api.CurrencyApi;
import com.caihongcity.currency.compat.SteelCloudCompat;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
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
 * 真正面额挂在物品栈 NBT（{@link CurrencyApi#NBT_DENOMINATION}），
 * 且必须在 {@link CurrencyApi#DENOMINATION_LADDER} 阶梯内。
 * 装了 {@code steelcloud-core} 时彩虹市面值 API 停用，改由钢云纪元定义。
 *
 * <p>物品注册是“需要才注册”：如果钢云纪元已经先注册了 {@code caihongcity:chb}
 * （它只在彩虹市缺席时才自注册兜底，但初始化顺序不保证），这里直接复用它，
 * 绝不重复注册（重复 id 会直接崩 Registry）。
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
        CHB = registerOrReuse(CHB_ID, new Item(new Item.Settings()));
        WALLET = registerOrReuse(WALLET_ID, new WalletItem(new Item.Settings().maxCount(1)));

        CurrencyApi.register(CHB_ID, CHB_DEFAULT_DENOMINATION);

        Registry.register(Registries.ITEM_GROUP, new Identifier(MOD_ID, "currency"), FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.caihongcity-currency.currency"))
                .icon(() -> new ItemStack(CHB))
                .entries((context, entries) -> {
                    // 按面额各放一份（每份带 CustomModelData，模型会换成对应深浅的贴图），
                    // 而不是只放一个“没有面额”的物品——否则创造模式里看只有一个面值。
                    for (int value : CurrencyApi.DENOMINATION_LADDER) {
                        entries.add(CurrencyApi.create(CHB, value, 1));
                    }
                    entries.add(WALLET);
                })
                .build());

        // 只在装了钢云纪元时生效：保证 caihongcity:chb 的 CurrencySpec 不会因初始化顺序而缺失
        SteelCloudCompat.onInitialize(CHB);

        // 开局发放（1 钱包 + 50×100）；装了钢云纪元时自动让位给钢云的发放，不会发两份
        FirstJoinGrant.register();

        if (CurrencyApi.isStandalone()) {
            LOGGER.info("CaihongCity currency API active (standalone), chb={} default denomination={} ladder={}",
                    CHB_ID, CHB_DEFAULT_DENOMINATION, CurrencyApi.ladderText());
        } else {
            LOGGER.info("steelcloud-core detected: CaihongCity currency API disabled, "
                    + "denominations are authoritative in SteelCloud (chb={} ladder={})",
                    CHB_ID, CurrencyApi.ladderText());
        }
    }

    /**
     * 注册物品；如果该 id 已被其它模组注册（例如钢云纪元先初始化并自注册了彩虹币兜底），
     * 直接复用已有物品，避免重复注册崩 Registry。
     */
    private static Item registerOrReuse(Identifier id, Item item) {
        Item existing = Registries.ITEM.get(id);
        if (existing != Items.AIR) {
            LOGGER.warn("{} 已被其它模组注册，彩虹市复用该物品（不会重复注册）", id);
            return existing;
        }
        return Registry.register(Registries.ITEM, id, item);
    }
}
