package com.caihongcity.currency;

import com.caihongcity.currency.api.CurrencyApi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

/**
 * 钱包的“箱格视图”：把 {@code Contents} 里的 {@code {currency,id,denom,count}}
 * 摊成若干个最多 64 张的物品栈，让原版 9×3 箱子界面直接读写。
 *
 * <p>与钢云纪元 {@code WalletInventory} 是同一套 NBT 语义，所以两个钱包可以互换内容：
 * <ul>
 *   <li>每次 {@link #setStack} 立刻写回钱包 NBT，玩家中途下线/切维度不会丢东西；</li>
 *   <li>同一面额超过 64 张会摊到多格；一页 27 格放不下的部分留在缓冲里，仍参与写回，
 *       不会被截断（只是暂时看不到）；</li>
 *   <li>看不懂的条目（别的模组塞进来的别的货币）原样保留，不做转换。</li>
 * </ul>
 */
public final class WalletInventory implements Inventory {
    /** 9×3 箱子界面能显示的格数。 */
    public static final int VISIBLE_SLOTS = 27;
    /** 单格最多多少张。 */
    public static final int SLOT_CAPACITY = 64;

    private final ItemStack wallet;
    private final List<ItemStack> buffer = new ArrayList<>();
    private final List<NbtCompound> foreignEntries = new ArrayList<>();

    public WalletInventory(ItemStack wallet) {
        this.wallet = wallet;
        load();
    }

    /** 从 NBT 摊平；无法识别的条目先收起来，写回时原样放回。 */
    private void load() {
        buffer.clear();
        foreignEntries.clear();
        for (NbtCompound entry : entriesOf(wallet)) {
            int denom = entry.getInt(WalletItem.DENOMINATION);
            int count = entry.getInt(WalletItem.COUNT);
            ItemStack probe = probeStack(entry.getString(WalletItem.ID), denom);
            if (probe.isEmpty() || count <= 0 || CurrencyApi.denominationOf(probe) <= 0) {
                foreignEntries.add(entry.copy());
                continue;
            }
            int remaining = count;
            while (remaining > 0) {
                int chunk = Math.min(remaining, SLOT_CAPACITY);
                ItemStack stack = probe.copy();
                stack.setCount(chunk);
                buffer.add(stack);
                remaining -= chunk;
            }
        }
    }

    /** 按 id + 面额造一张探针纸钞，用来校验“这条记录读得懂”。 */
    private static ItemStack probeStack(String itemId, int denom) {
        var id = net.minecraft.util.Identifier.tryParse(itemId);
        if (id == null) {
            return ItemStack.EMPTY;
        }
        var item = Registries.ITEM.get(id);
        if (item == net.minecraft.item.Items.AIR) {
            return ItemStack.EMPTY;
        }
        if (CurrencyApi.isAllowedDenomination(denom)) {
            try {
                return CurrencyApi.create(item, denom, 1);
            } catch (IllegalArgumentException e) {
                return ItemStack.EMPTY;
            }
        }
        return ItemStack.EMPTY;
    }

    static List<NbtCompound> entriesOf(ItemStack wallet) {
        List<NbtCompound> result = new ArrayList<>();
        NbtCompound nbt = wallet == null ? null : wallet.getNbt();
        if (nbt == null || !nbt.contains(WalletItem.CONTENTS)) {
            return result;
        }
        NbtList list = nbt.getList(WalletItem.CONTENTS, NbtList.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            result.add(list.getCompound(i));
        }
        return result;
    }

    /** 把缓冲里所有物品栈按 (货币, 物品, 面额) 合并回 NBT。 */
    private void save() {
        NbtCompound nbt = wallet.getOrCreateNbt();
        NbtList list = new NbtList();

        Map<String, NbtCompound> merged = new LinkedHashMap<>();
        for (ItemStack stack : buffer) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            int denom = CurrencyApi.denominationOf(stack);
            if (denom <= 0) {
                continue;
            }
            String itemId = Registries.ITEM.getId(stack.getItem()).toString();
            String key = itemId + "|" + denom;
            NbtCompound entry = merged.get(key);
            if (entry == null) {
                entry = new NbtCompound();
                entry.putString(WalletItem.CURRENCY, itemId);
                entry.putString(WalletItem.ID, itemId);
                entry.putInt(WalletItem.DENOMINATION, denom);
                entry.putInt(WalletItem.COUNT, 0);
                merged.put(key, entry);
            }
            entry.putInt(WalletItem.COUNT, entry.getInt(WalletItem.COUNT) + stack.getCount());
        }
        List<NbtCompound> ordered = new ArrayList<>(merged.values());
        ordered.sort((a, b) -> Integer.compare(
                b.getInt(WalletItem.DENOMINATION), a.getInt(WalletItem.DENOMINATION)));
        for (NbtCompound entry : ordered) {
            list.add(entry);
        }
        for (NbtCompound entry : foreignEntries) {
            list.add(entry);
        }
        if (list.isEmpty()) {
            nbt.remove(WalletItem.CONTENTS);
        } else {
            nbt.put(WalletItem.CONTENTS, list);
        }
    }

    @Override
    public int size() {
        return VISIBLE_SLOTS;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : buffer) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return foreignEntries.isEmpty();
    }

    @Override
    public ItemStack getStack(int slot) {
        return slot >= 0 && slot < buffer.size() ? buffer.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeStack(int slot, int amount) {
        if (slot < 0 || slot >= buffer.size()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = buffer.get(slot);
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = amount >= stack.getCount() ? stack.copy() : stack.split(amount);
        if (amount >= stack.getCount()) {
            buffer.set(slot, ItemStack.EMPTY);
        }
        compact();
        save();
        return taken;
    }

    @Override
    public ItemStack removeStack(int slot) {
        return removeStack(slot, Integer.MAX_VALUE);
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        if (slot < 0 || slot >= VISIBLE_SLOTS) {
            if (stack != null && !stack.isEmpty()) {
                return;
            }
        }
        while (buffer.size() <= slot) {
            buffer.add(ItemStack.EMPTY);
        }
        buffer.set(slot, stack == null ? ItemStack.EMPTY : stack);
        compact();
        save();
    }

    /** 清掉空栈并保持面额降序，避免界面留一堆空洞。 */
    private void compact() {
        List<ItemStack> nonEmpty = new ArrayList<>();
        for (ItemStack stack : buffer) {
            if (!stack.isEmpty()) {
                nonEmpty.add(stack);
            }
        }
        Map<Integer, Integer> order = new HashMap<>();
        List<Integer> ladder = CurrencyApi.allowedDenominations();
        for (int i = 0; i < ladder.size(); i++) {
            order.put(ladder.get(i), i);
        }
        nonEmpty.sort((a, b) -> Integer.compare(
                order.getOrDefault(CurrencyApi.denominationOf(a), Integer.MAX_VALUE),
                order.getOrDefault(CurrencyApi.denominationOf(b), Integer.MAX_VALUE)));
        buffer.clear();
        buffer.addAll(nonEmpty);
    }

    @Override
    public void markDirty() {
        save();
    }

    @Override
    public boolean canPlayerUse(PlayerEntity player) {
        return true;
    }

    @Override
    public void clear() {
        buffer.clear();
        foreignEntries.clear();
        save();
    }

    /** 只接受本模组货币的纸币；别的东西（包括钱包自己）一律进不来。 */
    @Override
    public boolean isValid(int slot, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return true;
        }
        return CurrencyApi.denominationOf(stack) > 0;
    }

    @Override
    public int getMaxCountPerStack() {
        return SLOT_CAPACITY;
    }

    @Override
    public void onClose(PlayerEntity player) {
        save();
    }

    /** 提示框文案：按面额汇总，例 “100 × 50 → 5000 CHB”，末行给总额。 */
    public static List<Text> describe(ItemStack wallet) {
        List<Text> lines = new ArrayList<>();
        if (wallet == null || wallet.isEmpty()) {
            return lines;
        }
        Map<Integer, Integer> byDenom = new TreeMap<>(Collections.reverseOrder());
        long total = 0L;
        for (NbtCompound entry : entriesOf(wallet)) {
            int denom = entry.getInt(WalletItem.DENOMINATION);
            int count = entry.getInt(WalletItem.COUNT);
            if (denom <= 0 || count <= 0) {
                continue;
            }
            byDenom.merge(denom, count, Integer::sum);
            total += (long) denom * count;
        }
        if (byDenom.isEmpty()) {
            return lines;
        }
        for (Map.Entry<Integer, Integer> e : byDenom.entrySet()) {
            lines.add(Text.translatable("item.caihongcity.wallet.tooltip.entry",
                    e.getKey(), e.getValue(), (long) e.getKey() * e.getValue()));
        }
        lines.add(Text.translatable("item.caihongcity.wallet.tooltip.total", total));
        return lines;
    }
}
