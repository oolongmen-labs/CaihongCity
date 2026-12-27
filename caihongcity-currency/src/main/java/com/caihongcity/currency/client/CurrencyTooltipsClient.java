package com.caihongcity.currency.client;

import com.caihongcity.currency.CaihongCityCurrency;
import com.caihongcity.currency.Denominations;
import com.caihongcity.currency.WalletInventory;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * 货币与钱包的物品提示框（客户端）。
 *
 * <p>为什么放在客户端：面额与钱包内容都在物品栈 NBT 里，提示框只在客户端渲染时读取，
 * 服务端每次拼接字符串发给每个玩家会白烧性能。
 *
 * <p>2026-12-27 起彩虹币是<b>展品</b>：钢云纪元已取消货币兼容，面额行与钱包内容始终由本类负责，
 * 另加一行「展品」说明，避免玩家以为它还是流通货币。
 */
public class CurrencyTooltipsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ItemTooltipCallback.EVENT.register((stack, context, lines) -> {
            if (stack == null || stack.isEmpty()) {
                return;
            }

            // 彩虹币：把面额写进提示框（同一物品靠 NBT 区分 1/5/10/20/50/100）
            if (CaihongCityCurrency.CHB != null && stack.isOf(CaihongCityCurrency.CHB)) {
                int denom = Denominations.denominationOf(stack);
                if (denom > 0) {
                    lines.add(Text.translatable("item.caihongcity.chb.tooltip.denomination", denom)
                            .formatted(Formatting.GOLD));
                } else {
                    lines.add(Text.translatable("item.caihongcity.chb.tooltip.unknown")
                            .formatted(Formatting.DARK_GRAY));
                }
                addExhibitLine(lines);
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
                addExhibitLine(lines);
            }
        });
    }

    private static void addExhibitLine(List<Text> lines) {
        lines.add(Text.translatable("item.caihongcity.tooltip.exhibit").formatted(Formatting.DARK_GRAY));
    }
}
