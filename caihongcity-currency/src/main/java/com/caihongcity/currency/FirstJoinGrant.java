package com.caihongcity.currency;

import com.caihongcity.currency.api.CurrencyApi;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * 首次进入发放启动资金：1 个钱包 + 50 张 100 面额彩虹币（合计 5000）。
 *
 * <p><b>与钢云纪元互斥</b>：装了 {@code steelcloud-core} 时本类直接不干活，
 * 由钢云的 {@code FirstJoinGrant} 负责发放——否则同一个玩家会拿到两份起始资金，
 * 而且钢云那套会发 {@code steelcloud:wallet}，两份钱包并存反而更难用。
 * 判断放在“每次进服时”而非“初始化时”，这样即使模组加载顺序变了也只有一个发放者。
 *
 * <p>幂等：领过的玩家 UUID 记在存档里的 {@link GrantedPlayersState}，
 * 换存档会重新发（状态属于存档，不属于模组）。
 */
public final class FirstJoinGrant {
    /** 开局发放：面额（须在阶梯内）。 */
    public static final int NOTE_VALUE = 100;
    /** 开局发放：张数。 */
    public static final int NOTE_COUNT = 50;
    /** 彩虹市钱包 id。 */
    private static final Identifier WALLET_ID = new Identifier(CaihongCityCurrency.CURRENCY_NAMESPACE, "wallet");

    private FirstJoinGrant() {}

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> grant(handler.getPlayer()));
    }

    /** 装钢云时让位；单独装彩虹市时自己发。 */
    public static boolean isGrantOwner() {
        return !FabricLoader.getInstance().isModLoaded("steelcloud-core");
    }

    private static void grant(ServerPlayerEntity player) {
        if (!isGrantOwner()) {
            return;
        }
        if (CaihongCityCurrency.CHB == null || CaihongCityCurrency.WALLET == null) {
            CaihongCityCurrency.LOGGER.warn("彩虹币或钱包未注册，跳过启动资金发放");
            return;
        }

        GrantedPlayersState state = GrantedPlayersState.get(player.getServerWorld());
        if (state.has(player.getUuid())) {
            return;
        }

        ItemStack wallet = findWallet(player);
        boolean isNew = wallet.isEmpty();
        if (isNew) {
            wallet = new ItemStack(CaihongCityCurrency.WALLET);
        }
        ItemStack notes = CurrencyApi.create(CaihongCityCurrency.CHB, NOTE_VALUE, NOTE_COUNT);
        WalletItem.deposit(wallet, Registries.ITEM.getId(notes.getItem()),
                CurrencyApi.denominationOf(notes), notes.getCount());

        if (isNew) {
            if (!player.getInventory().insertStack(wallet)) {
                // 背包满就掉在脚下，不能凭空吞掉玩家的起始资金
                player.getServerWorld().spawnEntity(new ItemEntity(player.getServerWorld(),
                        player.getX(), player.getY(), player.getZ(), wallet));
            }
        }

        state.mark(player.getUuid());
        player.sendMessage(Text.translatable("message.caihongcity.grant",
                (long) NOTE_VALUE * NOTE_COUNT), false);
    }

    private static ItemStack findWallet(ServerPlayerEntity player) {
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (!stack.isEmpty() && Registries.ITEM.getId(stack.getItem()).equals(WALLET_ID)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }
}
