package com.caihongcity.currency;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

/**
 * 面额读写（模块内部工具，<b>不是对外契约</b>）。
 *
 * <p>2026-12-27 起彩虹币只作为<b>展品</b>保留：模块不再对外提供货币 API，也不再与其它模组
 * 互通面值。本类只为让物品与钱包在旧存档里照常打开、照常可取；NBT key {@code Denomination}
 * 保持原样，旧数据无需迁移。
 *
 * <p>面额挂在物品栈的 NBT 上（{@code Denomination=100}），同一种物品可以有多种面值，
 * 堆叠由 {@code ItemStack.canCombine} 的 NBT 等值判定天然隔开——只有面额相同的纸币才会叠。
 * 面额取值限定在 {@link #DENOMINATION_LADDER} 内；阶梯外的历史面额读作 0，但仍能取出。
 */
public final class Denominations {
    /** 物品栈上记录面额的 NBT key（int）。 */
    public static final String NBT_DENOMINATION = "Denomination";
    /** 物品栈上记录模型选择值的 NBT key（int）。 */
    public static final String CUSTOM_MODEL_DATA_KEY = "CustomModelData";

    /** 面额阶梯（降序）。 */
    public static final int[] DENOMINATION_LADDER = {100, 50, 20, 10, 5, 1};

    private static final Map<Identifier, Integer> DEFAULT_VALUES = new LinkedHashMap<>();

    private Denominations() {}

    public static boolean isAllowedDenomination(int value) {
        for (int allowed : DENOMINATION_LADDER) {
            if (allowed == value) {
                return true;
            }
        }
        return false;
    }

    public static List<Integer> allowedDenominations() {
        List<Integer> values = new ArrayList<>(DENOMINATION_LADDER.length);
        for (int value : DENOMINATION_LADDER) {
            values.add(value);
        }
        return values;
    }

    public static String ladderText() {
        return Arrays.toString(DENOMINATION_LADDER);
    }

    /** 登记一种货币物品及其默认面额（新造一张时的缺省值）。 */
    public static void register(Identifier itemId, int defaultDenomination) {
        if (itemId == null) {
            throw new IllegalArgumentException("itemId must not be null");
        }
        if (!isAllowedDenomination(defaultDenomination)) {
            throw new IllegalArgumentException("default denomination " + defaultDenomination
                    + " is not in ladder " + ladderText());
        }
        if (DEFAULT_VALUES.putIfAbsent(itemId, defaultDenomination) != null) {
            throw new IllegalArgumentException("duplicate currency item: " + itemId);
        }
    }

    public static Optional<Integer> defaultValue(Identifier itemId) {
        if (itemId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(DEFAULT_VALUES.get(itemId));
    }

    public static boolean isCurrency(Item item) {
        return item != null && DEFAULT_VALUES.containsKey(Registries.ITEM.getId(item));
    }

    public static boolean isCurrency(ItemStack stack) {
        return stack != null && !stack.isEmpty() && isCurrency(stack.getItem());
    }

    /** 读取物品栈面额：优先 NBT，其次物品默认值；非货币或阶梯外返回 0。 */
    public static int denominationOf(ItemStack stack) {
        if (!isCurrency(stack)) {
            return 0;
        }
        NbtCompound nbt = stack.getNbt();
        if (nbt != null && nbt.contains(NBT_DENOMINATION)) {
            int value = nbt.getInt(NBT_DENOMINATION);
            return isAllowedDenomination(value) ? value : 0;
        }
        return DEFAULT_VALUES.getOrDefault(Registries.ITEM.getId(stack.getItem()), 0);
    }

    public static int defaultDenominationOf(Item item) {
        return item == null ? 0 : DEFAULT_VALUES.getOrDefault(Registries.ITEM.getId(item), 0);
    }

    /** 造一张指定面额的货币物品栈；{@code denomination <= 0} 时用默认值。 */
    public static ItemStack create(Item item, int denomination, int count) {
        if (!isCurrency(item)) {
            throw new IllegalArgumentException("not a registered currency item: " + item);
        }
        int value = denomination > 0 ? denomination : defaultDenominationOf(item);
        if (!isAllowedDenomination(value)) {
            throw new IllegalArgumentException("denomination " + value
                    + " is not in ladder " + ladderText());
        }
        ItemStack stack = new ItemStack(item, count);
        NbtCompound nbt = new NbtCompound();
        nbt.putInt(NBT_DENOMINATION, value);
        // 同一种物品按面额换贴图只能靠 CustomModelData：
        // assets/caihongcity/models/item/chb.json 里按 custom_model_data 写 overrides。
        nbt.putInt(CUSTOM_MODEL_DATA_KEY, value);
        stack.setNbt(nbt);
        return stack;
    }

    /** 物品栈总价值 = 面额 × 张数。 */
    public static long totalValue(ItemStack stack) {
        return (long) denominationOf(stack) * stack.getCount();
    }
}
