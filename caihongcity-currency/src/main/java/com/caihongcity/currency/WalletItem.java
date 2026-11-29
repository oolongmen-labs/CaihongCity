package com.caihongcity.currency;

import com.caihongcity.currency.api.CurrencyApi;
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
 * <p>NBT 结构：{@code Contents} 为列表，每项 {@code {id, denom, count}}。
 * 条目按 (物品 id, 面额) 分组——同一种物品的不同面额是两条独立记录。
 * 余额 = Σ 面额 × 张数；旧数据缺 {@code denom} 时按物品默认面额回退。
 *
 * <p>本期落地“存入手持货币 + 查看余额”；取出与支付求解在下期接 PaymentSolver。
 */
public class WalletItem extends Item {
    public static final String CONTENTS = "Contents";
    public static final String ID = "id";
    public static final String DENOMINATION = "denom";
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

        // 另一只手拿着货币时，当作“存入”
        Hand other = hand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND;
        ItemStack otherStack = user.getStackInHand(other);
        int deposited = deposit(wallet, otherStack);
        if (deposited > 0) {
            user.setStackInHand(other, new ItemStack(Items.AIR));
            user.sendMessage(Text.translatable("item.caihongcity.wallet.deposited", deposited), true);
        }

        user.sendMessage(Text.translatable("item.caihongcity.wallet.hint", balance(wallet)), true);
        return TypedActionResult.success(wallet);
    }

    /**
     * 把整叠货币存进钱包，返回实际存入的张数（非货币返回 0，调用方据此清手）。
     */
    public static int deposit(ItemStack wallet, ItemStack currency) {
        if (wallet == null || currency == null || currency.isEmpty()) {
            return 0;
        }
        if (wallet == currency) {
            return 0;
        }
        int denomination = CurrencyApi.denominationOf(currency);
        if (denomination <= 0) {
            return 0;
        }
        int count = currency.getCount();
        deposit(wallet, Registries.ITEM.getId(currency.getItem()), denomination, count);
        return count;
    }

    /** 按 (物品 id, 面额) 合并存入。 */
    public static void deposit(ItemStack wallet, Identifier itemId, int denomination, int count) {
        if (count <= 0) {
            return;
        }
        int value = denomination > 0 ? denomination : CurrencyApi.defaultValue(itemId).orElse(0);
        if (value <= 0) {
            return;
        }
        NbtCompound nbt = wallet.getOrCreateNbt();
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            if (entry.getString(ID).equals(itemId.toString()) && entryDenomination(entry) == value) {
                entry.putInt(COUNT, entry.getInt(COUNT) + count);
                nbt.put(CONTENTS, list);
                return;
            }
        }
        NbtCompound entry = new NbtCompound();
        entry.putString(ID, itemId.toString());
        entry.putInt(DENOMINATION, value);
        entry.putInt(COUNT, count);
        list.add(entry);
        nbt.put(CONTENTS, list);
    }

    /**
     * 取出指定面额的张数，返回实际取出的张数（不足则一点不取，返回 0）。
     */
    public static int withdraw(ItemStack wallet, Item item, int denomination, int count) {
        if (count <= 0) {
            return 0;
        }
        Identifier itemId = Registries.ITEM.getId(item);
        int value = denomination > 0 ? denomination : CurrencyApi.defaultValue(itemId).orElse(0);
        NbtCompound nbt = wallet.getNbt();
        if (nbt == null || !nbt.contains(CONTENTS)) {
            return 0;
        }
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            if (!entry.getString(ID).equals(itemId.toString()) || entryDenomination(entry) != value) {
                continue;
            }
            int have = entry.getInt(COUNT);
            if (have < count) {
                return 0;
            }
            if (have == count) {
                list.remove(i);
            } else {
                entry.putInt(COUNT, have - count);
            }
            nbt.put(CONTENTS, list);
            return count;
        }
        return 0;
    }

    public static long balance(ItemStack wallet) {
        long total = 0L;
        for (NbtCompound entry : entries(wallet)) {
            total += (long) entry.getInt(COUNT) * entryDenomination(entry);
        }
        return total;
    }

    /** 面额 - 张数清单，供界面展示或支付拆分使用。 */
    public static List<String> describeContents(ItemStack wallet) {
        List<String> result = new ArrayList<>();
        for (NbtCompound entry : entries(wallet)) {
            result.add(entry.getString(ID) + " 面额 " + entryDenomination(entry) + " × " + entry.getInt(COUNT));
        }
        return result;
    }

    /** 按 (物品 id, 面额) 取张数；没有该面额返回 0。 */
    public static int countOf(ItemStack wallet, Identifier itemId, int denomination) {
        for (NbtCompound entry : entries(wallet)) {
            if (entry.getString(ID).equals(itemId.toString()) && entryDenomination(entry) == denomination) {
                return entry.getInt(COUNT);
            }
        }
        return 0;
    }

    private static List<NbtCompound> entries(ItemStack wallet) {
        List<NbtCompound> result = new ArrayList<>();
        NbtCompound nbt = wallet == null ? null : wallet.getNbt();
        if (nbt == null || !nbt.contains(CONTENTS)) {
            return result;
        }
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            result.add(list.getCompound(i));
        }
        return result;
    }

    /** 条目面额；旧数据缺 key 时回退到物品默认面额。 */
    private static int entryDenomination(NbtCompound entry) {
        if (entry.contains(DENOMINATION)) {
            int value = entry.getInt(DENOMINATION);
            if (value > 0) {
                return value;
            }
        }
        return CurrencyApi.defaultValue(Identifier.tryParse(entry.getString(ID))).orElse(0);
    }
}
