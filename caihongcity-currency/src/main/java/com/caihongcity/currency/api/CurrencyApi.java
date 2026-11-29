package com.caihongcity.currency.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

/**
 * 彩虹市自有的货币面值 API（独立运行时的权威实现）。
 *
 * <p>面额不写死在注册代码里，而是挂在物品栈的 NBT 上：{@code Denomination=100}。
 * 于是同一种物品可以有多种面值，而堆叠由 {@code ItemStack.canCombine} 的
 * NBT 等值判定天然隔离——只有面额相同的纸币才会叠在一起。
 *
 * <p><b>与钢云纪元的关系</b>：如果运行环境里装了 {@code steelcloud-core}，
 * 本 API 自动停用（{@link #isStandalone()} 返回 false），面额权威交回钢云纪元的
 * {@code CurrencyService}；彩虹市只保留物品本体与钱包容器。
 */
public final class CurrencyApi {
    /** 物品栈上记录面额的 NBT key（int）。 */
    public static final String NBT_DENOMINATION = "Denomination";

    private static final Map<Identifier, Integer> DEFAULT_VALUES = new LinkedHashMap<>();
    private static final boolean STANDALONE = !FabricLoader.getInstance().isModLoaded("steelcloud-core");

    private CurrencyApi() {}

    /** 未安装钢云纪元时为 true：彩虹市自己定义面额并按 NBT 取值。 */
    public static boolean isStandalone() {
        return STANDALONE;
    }

    /**
     * 登记一种货币物品及其默认面额。重复 id 或非正数抛 {@link IllegalArgumentException}。
     * 登记本身与是否启用无关——物品与钱包在任何环境下都要能工作。
     */
    public static void register(Identifier itemId, int defaultDenomination) {
        if (itemId == null) {
            throw new IllegalArgumentException("itemId must not be null");
        }
        if (defaultDenomination <= 0) {
            throw new IllegalArgumentException("denomination must be positive: " + defaultDenomination);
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

    /** 该物品是否是已登记的货币物品。 */
    public static boolean isCurrency(Item item) {
        return item != null && DEFAULT_VALUES.containsKey(Registries.ITEM.getId(item));
    }

    public static boolean isCurrency(ItemStack stack) {
        return stack != null && !stack.isEmpty() && isCurrency(stack.getItem());
    }

    /**
     * 读取物品栈的面额：优先 NBT，其次物品默认值；非货币物品返回 0。
     */
    public static int denominationOf(ItemStack stack) {
        if (!isCurrency(stack)) {
            return 0;
        }
        NbtCompound nbt = stack.getNbt();
        if (nbt != null && nbt.contains(NBT_DENOMINATION)) {
            int value = nbt.getInt(NBT_DENOMINATION);
            if (value > 0) {
                return value;
            }
        }
        return DEFAULT_VALUES.getOrDefault(Registries.ITEM.getId(stack.getItem()), 0);
    }

    /** 物品的默认面额；非货币物品返回 0。 */
    public static int defaultDenominationOf(Item item) {
        return item == null ? 0 : DEFAULT_VALUES.getOrDefault(Registries.ITEM.getId(item), 0);
    }

    /**
     * 造一张指定面额的货币物品栈；{@code denomination <= 0} 时用物品默认值。
     */
    public static ItemStack create(Item item, int denomination, int count) {
        if (!isCurrency(item)) {
            throw new IllegalArgumentException("not a registered currency item: " + item);
        }
        int value = denomination > 0 ? denomination : defaultDenominationOf(item);
        ItemStack stack = new ItemStack(item, count);
        NbtCompound nbt = new NbtCompound();
        nbt.putInt(NBT_DENOMINATION, value);
        stack.setNbt(nbt);
        return stack;
    }

    /** 物品栈总价值 = 面额 × 张数。 */
    public static long totalValue(ItemStack stack) {
        return (long) denominationOf(stack) * stack.getCount();
    }
}
