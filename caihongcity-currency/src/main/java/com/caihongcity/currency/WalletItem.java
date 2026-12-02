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
 * <p>NBT 结构：{@code Contents} 为列表，每项 {@code {currency, id, denom, count}}。
 * 条目按 (物品 id, 面额) 分组——同一种物品的不同面额是两条独立记录。
 * 余额 = Σ 面额 × 张数；旧数据缺 {@code denom} 时按物品默认面额回退。
 *
 * <p><b>为什么条目里要有 {@code currency}</b>：钢云纪元的 {@code SteelWalletItem}
 * 用同一个 {@code Contents} 结构，但它的条目多一个 {@code currency}（货币 id）。
 * 两边钱包可以同时存在、内容语义一致，所以本模组写入条目时必须带上该字段；
 * 读到旧格式（缺 {@code currency}）时仍按 (id, denom) 匹配，并在下次写入/合并时补齐。
 *
 * <p>交互：另一只手拿货币 → 存入；普通右键 → 打开 9×3 箱格界面（格子背后是
 * {@link WalletInventory}，每次改动立刻写回 NBT）；潜行 + 右键 → 快捷取出面额最大的一叠。
 * 与钢云纪元 {@code steelcloud:wallet} 的交互与 NBT 完全一致。
 */
public class WalletItem extends Item {
    public static final String CONTENTS = "Contents";
    /** 货币 id（与钢云纪元 SteelWalletItem 同名字段，值为 {@code caihongcity:chb} 这类 id）。 */
    public static final String CURRENCY = "currency";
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
            return TypedActionResult.success(wallet);
        }

        // 潜行 + 右键：取出面额最大的一叠
        if (user.isSneaking()) {
            int[] withdrawn = withdrawLargest(wallet, user, other);
            if (withdrawn == null) {
                user.sendMessage(Text.translatable("item.caihongcity.wallet.empty"), true);
            } else {
                user.sendMessage(Text.translatable("item.caihongcity.wallet.withdrawn",
                        withdrawn[0], withdrawn[1]), true);
            }
            return TypedActionResult.success(wallet);
        }

        // 普通右键：打开 9×3 箱格界面，格子里就是钱，直接拖放
        user.openHandledScreen(new net.minecraft.screen.SimpleNamedScreenHandlerFactory(
                (syncId, playerInventory, player) -> net.minecraft.screen.GenericContainerScreenHandler
                        .createGeneric9x3(syncId, playerInventory, new WalletInventory(wallet)),
                Text.translatable("container.caihongcity.wallet")));
        return TypedActionResult.success(wallet);
    }

    /**
     * 取出面额最大的一叠（最多 64 张），放进空着的那只手，塞不下就掉在脚下。
     * 返回 {张数, 面额}；钱包为空返回 null。
     */
    public static int[] withdrawLargest(ItemStack wallet, PlayerEntity user, Hand targetHand) {
        NbtCompound nbt = wallet.getNbt();
        if (nbt == null || !nbt.contains(CONTENTS)) {
            return null;
        }
        NbtList list = nbt.getList(CONTENTS, NbtList.COMPOUND_TYPE);
        int bestIndex = -1;
        int bestDenom = 0;
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            int denom = entryDenomination(entry);
            if (denom > bestDenom) {
                bestDenom = denom;
                bestIndex = i;
            }
        }
        if (bestIndex < 0) {
            return null;
        }

        NbtCompound entry = list.getCompound(bestIndex);
        Identifier itemId = Identifier.tryParse(entry.getString(ID));
        Item item = itemId == null ? null : Registries.ITEM.get(itemId);
        if (item == null || item == Items.AIR) {
            return null;
        }

        int available = entry.getInt(COUNT);
        int take = Math.min(available, Math.max(1, item.getMaxCount()));
        if (available == take) {
            list.remove(bestIndex);
        } else {
            entry.putInt(COUNT, available - take);
        }
        nbt.put(CONTENTS, list);

        ItemStack stack = stackOf(item, bestDenom, take);
        ItemStack handStack = user.getStackInHand(targetHand);
        if (handStack.isEmpty()) {
            user.setStackInHand(targetHand, stack);
        } else {
            user.getInventory().offerOrDrop(stack);
        }
        return new int[]{take, bestDenom};
    }

    /**
     * 造一叠纸币。阶梯内的面额走 {@link CurrencyApi#create}（校验 + 写 NBT）；
     * 阶梯外的历史面额（早期版本留下的）直接按原数值写 NBT——这类纸币在彩虹市与钢云
     * 都按 0 值处理（{@link CurrencyApi#denominationOf} 返回 0），但要能取出来，
     * 不能因为校验把旧钱卡死在钱包里，更不能抛异常。
     */
    private static ItemStack stackOf(Item item, int denomination, int count) {
        if (CurrencyApi.isAllowedDenomination(denomination)) {
            return CurrencyApi.create(item, denomination, count);
        }
        ItemStack stack = new ItemStack(item, count);
        NbtCompound nbt = new NbtCompound();
        nbt.putInt(CurrencyApi.NBT_DENOMINATION, denomination);
        stack.setNbt(nbt);
        return stack;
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

    /**
     * 按 (物品 id, 面额) 合并存入。
     *
     * <p>货币 id 与本模组的物品 id 相同（{@code caihongcity:chb}），所以条目里的
     * {@code currency} 与 {@code id} 写同一个值；合并到旧条目时顺手把缺失的 {@code currency} 补齐。
     */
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
                entry.putString(CURRENCY, itemId.toString());
                entry.putInt(COUNT, entry.getInt(COUNT) + count);
                nbt.put(CONTENTS, list);
                return;
            }
        }
        NbtCompound entry = new NbtCompound();
        entry.putString(CURRENCY, itemId.toString());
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
