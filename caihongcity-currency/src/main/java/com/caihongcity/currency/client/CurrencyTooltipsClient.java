package com.caihongcity.currency.client;

import com.caihongcity.currency.CaihongCityCurrency;
import com.caihongcity.currency.WalletInventory;
import com.caihongcity.currency.api.CurrencyApi;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * 货币与钱包的物品提示框（客户端）。
 *
 * <p>为什么放在客户端：面额与钱包内容都在物品栈 NBT 里，提示框只在客户端渲染时读取，
 * 服务端每次拼接字符串发给每个玩家会白烧性能。
 *
 * <p>与钢云纪元共存时不重复加面额行：装了 {@code steelcloud-core} 时它已经在
 * {@code SteelCloudCoreClient} 里给 {@code caihongcity:chb} 加过面额行；但
 * {@code caihongcity:wallet} 是彩虹市自己的物品，钢云那边不管，所以钱包内容始终由本类负责。
 */
public class CurrencyTooltipsClient implements ClientModInitializer {
    private static boolean steelcloudLoaded;

    @Override
    public void onInitializeClient() {
        steelcloudLoaded = FabricLoader.getInstance().isModLoaded("steelcloud-core");

        ItemTooltipCallback.EVENT.register((stack, context, lines) -> {
            if (stack == null || stack.isEmpty()) {
                return;
            }

            // 彩虹币：把面额写进提示框（同一物品靠 NBT 区分 1/5/10/20/50/100）
            if (CaihongCityCurrency.CHB != null && stack.isOf(CaihongCityCurrency.CHB)) {
                if (steelcloudLoaded) {
                    return;
                }
                int denom = CurrencyApi.denominationOf(stack);
                if (denom > 0) {
                    lines.add(Text.translatable("item.caihongcity.chb.tooltip.denomination", denom)
                            .formatted(Formatting.GOLD));
                } else {
                    lines.add(Text.translatable("item.caihongcity.chb.tooltip.unknown")
                            .formatted(Formatting.DARK_GRAY));
                }
                return;
            }

            // 钱包：把内容物（面额 × 张数）与总余额列出来
            if (CaihongCityCurrency.WALLET != null && stack.isOf(CaihongCityCurrency.WALLET)) {
                List<Text> contents = WalletInventory.describe(stack);
                if (contents.isEmpty()) {
                    lines.add(Text.translatable("item.caihongcity.wallet.tooltip.empty")
                            .formatted(Formatting.DARK_GRAY));
                } else {
                    for (Text line : contents) {
                        lines.add(line.copy().formatted(Formatting.GRAY));
                    }
                }
            }
        });
    }

    /** 供其它客户端逻辑查询：是否与钢云纪元同装。 */
    public static boolean isSteelcloudLoaded() {
        return steelcloudLoaded;
    }
}
