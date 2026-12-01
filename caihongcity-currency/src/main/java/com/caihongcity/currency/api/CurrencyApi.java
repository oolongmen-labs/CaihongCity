package com.caihongcity.currency.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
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
 * <p><b>面额阶梯必须与钢云纪元逐值一致</b>：钢云纪元的 {@code RainbowCurrency.LADDER}
 * 是 {@code {100, 50, 20, 10, 5, 1}}，它的 {@code CurrencySpec} 只认阶梯内的值，
 * 阶梯外的物品栈在钢云侧一律按 0 处理。本类用同一个阶梯做校验，避免独立游玩时
 * 造出“钢云读不懂”的面额。
 *
 * <p><b>与钢云纪元的关系</b>：如果运行环境里装了 {@code steelcloud-core}，
 * 本 API 自动停用（{@link #isStandalone()} 返回 false），面额权威交回钢云纪元的
 * {@code CurrencyService}；彩虹市只保留物品本体与钱包容器。
 */
public final class CurrencyApi {
    /** 物品栈上记录面额的 NBT key（int），与钢云纪元 {@code NbtKeys.DENOMINATION} 相同。 */
    public static final String NBT_DENOMINATION = "Denomination";
    /** 物品栈上记录模型选择值的 NBT key（int），与钢云纪元 {@code CurrencySpec.CUSTOM_MODEL_DATA_KEY} 相同。 */
    public static final String CUSTOM_MODEL_DATA_KEY = "CustomModelData";

    /** 面额阶梯（降序），须与钢云纪元 {@code RainbowCurrency.LADDER} 逐值一致。 */
    public static final int[] DENOMINATION_LADDER = {100, 50, 20, 10, 5, 1};

    private static final Map<Identifier, Integer> DEFAULT_VALUES = new LinkedHashMap<>();
    private static final boolean STANDALONE = !FabricLoader.getInstance().isModLoaded("steelcloud-core");

    private CurrencyApi() {}

    /** 未安装钢云纪元时为 true：彩虹市自己定义面额并按 NBT 取值。 */
    public static boolean isStandalone() {
        return STANDALONE;
    }

    /** 面额是否在阶梯内（与钢云纪元口径一致）。 */
    public static boolean isAllowedDenomination(int value) {
        for (int allowed : DENOMINATION_LADDER) {
            if (allowed == value) {
                return true;
            }
        }
        return false;
    }

    /** 面额阶梯（装箱，便于遍历与展示）。 */
    public static List<Integer> allowedDenominations() {
        List<Integer> values = new ArrayList<>(DENOMINATION_LADDER.length);
        for (int value : DENOMINATION_LADDER) {
            values.add(value);
        }
        return values;
    }

    /** 阶梯的展示串，用于异常信息。 */
    public static String ladderText() {
        return Arrays.toString(DENOMINATION_LADDER);
    }

    /**
     * 登记一种货币物品及其默认面额。重复 id 或非阶梯面额抛 {@link IllegalArgumentException}。
     * 登记本身与是否启用无关——物品与钱包在任何环境下都要能工作。
     */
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

    /** 该物品是否是已登记的货币物品。 */
    public static boolean isCurrency(Item item) {
        return item != null && DEFAULT_VALUES.containsKey(Registries.ITEM.getId(item));
    }

    public static boolean isCurrency(ItemStack stack) {
        return stack != null && !stack.isEmpty() && isCurrency(stack.getItem());
    }

    /**
     * 读取物品栈的面额：优先 NBT，其次物品默认值；非货币物品返回 0。
     *
     * <p>NBT 里写了阶梯外的面额时返回 0，而不是回退默认值——这与钢云纪元
     * {@code CurrencySpec#denominationValueOf} 的口径一致：钢云不认识的纸币，在两边都算 0 值，
     * 不会出现“独立档按 33 元、整合包按 0 元”的两种解释。
     */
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

    /** 物品的默认面额；非货币物品返回 0。 */
    public static int defaultDenominationOf(Item item) {
        return item == null ? 0 : DEFAULT_VALUES.getOrDefault(Registries.ITEM.getId(item), 0);
    }

    /**
     * 造一张指定面额的货币物品栈；{@code denomination <= 0} 时用物品默认值。
     * 阶梯外的面额抛 {@link IllegalArgumentException}，避免产出钢云读不懂的纸币。
     */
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
        // 同一种物品要按面额换贴图，只能靠 CustomModelData 选模型：
        // assets/caihongcity/models/item/chb.json 里按 custom_model_data 写 overrides，
        // 面额越高贴图越深，映射写在模型里，这里只负责把面额标上去。
        nbt.putInt(CUSTOM_MODEL_DATA_KEY, value);
        stack.setNbt(nbt);
        return stack;
    }

    /** 物品栈总价值 = 面额 × 张数。 */
    public static long totalValue(ItemStack stack) {
        return (long) denominationOf(stack) * stack.getCount();
    }
}
