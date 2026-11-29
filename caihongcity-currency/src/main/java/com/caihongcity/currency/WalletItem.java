package com.caihongcity.currency;

import java.util.List;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

/**
 * 钱包：存放货币物品，容量无限。
 *
 * <p>存储格式：物品 NBT 的 {@code Contents} 列表，每项一条 {id, count}；
 * 彩虹币按面额累加为余额，支付时再拆回物品。本期只落地“存/取 + 余额”，
 * 支付求解（净转移 + DP 找零）接 caihongcity-currency 的支付服务。
 */
public class WalletItem extends Item {
    public static final String CONTENTS = "Contents";
    public static final String ID = "id";
    public static final String COUNT = "count";

    public WalletItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack wallet = user.getStackInHand(hand);
        if (world.isClient) {
            return TypedActionResult.success(wallet);
        }
        // TODO(下一期)：打开钱包界面——存入手持货币、取出指定面额、余额展示
        user.sendMessage(net.minecraft.text.Text.translatable("item.caihongcity.wallet.hint", balance(wallet)), true);
        return TypedActionResult.success(wallet);
    }

    /** 读取钱包余额（按面额 × 张数累加）。 */
    public static long balance(ItemStack wallet) {
        NbtCompound nbt = wallet.getNbt();
        if (nbt == null || !nbt.contains(CONTENTS)) {
            return 0L;
        }
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        long total = 0L;
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            total += (long) entry.getInt(COUNT) * CaihongCityCurrency.DENOMINATION.getOrDefault(entry.getString(ID), 0);
        }
        return total;
    }

    public static List<String> describeContents(ItemStack wallet) {
        // 占位：界面需要每种面额张数时从此处扩展
        return List.of();
    }
}
