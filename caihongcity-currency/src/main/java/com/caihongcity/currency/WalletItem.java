package com.caihongcity.currency;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

/**
 * 钱包：存放货币物品，容量无限。
 *
 * <p>NBT 结构：{@code Contents} 为列表，每项 {id, count}；余额按面额 × 张数累加。
 * 本期落地“存入手持货币 + 查看余额”，取出与支付求解下期接。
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

        // 副手持有货币时，当作“存入”
        ItemStack offhand = user.getStackInHand(Hand.OFF_HAND);
        if (Denominations.valueOf(Registries.ITEM.getId(offhand.getItem()).toString()) > 0 && offhand != wallet) {
            int count = offhand.getCount();
            deposit(wallet, offhand.getItem(), count);
            user.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.AIR));
            user.sendMessage(Text.translatable("item.caihongcity.wallet.deposited", count), true);
        }

        user.sendMessage(Text.translatable("item.caihongcity.wallet.hint", balance(wallet)), true);
        return TypedActionResult.success(wallet);
    }

    public static void deposit(ItemStack wallet, Item currency, int count) {
        Identifier id = Registries.ITEM.getId(currency);
        NbtCompound nbt = wallet.getOrCreateNbt();
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            if (entry.getString(ID).equals(id.toString())) {
                entry.putInt(COUNT, entry.getInt(COUNT) + count);
                nbt.put(CONTENTS, list);
                return;
            }
        }
        NbtCompound entry = new NbtCompound();
        entry.putString(ID, id.toString());
        entry.putInt(COUNT, count);
        list.add(entry);
        nbt.put(CONTENTS, list);
    }

    /** 取出指定面额的张数（调用方负责给玩家物品）。 */
    public static boolean withdraw(ItemStack wallet, String itemId, int count) {
        NbtCompound nbt = wallet.getNbt();
        if (nbt == null || !nbt.contains(CONTENTS)) {
            return false;
        }
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            if (!entry.getString(ID).equals(itemId)) {
                continue;
            }
            int have = entry.getInt(COUNT);
            if (have < count) {
                return false;
            }
            if (have == count) {
                list.remove(i);
            } else {
                entry.putInt(COUNT, have - count);
            }
            nbt.put(CONTENTS, list);
            return true;
        }
        return false;
    }

    public static long balance(ItemStack wallet) {
        NbtCompound nbt = wallet.getNbt();
        if (nbt == null || !nbt.contains(CONTENTS)) {
            return 0L;
        }
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        long total = 0L;
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            total += (long) entry.getInt(COUNT) * Denominations.valueOf(entry.getString(ID));
        }
        return total;
    }

    /** 面额 - 张数清单，供界面展示或算法拆分。 */
    public static List<String> describeContents(ItemStack wallet) {
        List<String> result = new ArrayList<>();
        NbtCompound nbt = wallet.getNbt();
        if (nbt == null || !nbt.contains(CONTENTS)) {
            return result;
        }
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            result.add(entry.getString(ID) + " x " + entry.getInt(COUNT));
        }
        return result;
    }
}
