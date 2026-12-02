package com.caihongcity.currency;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

/**
 * 开局发放的幂等记录：谁已经领过起始资金。
 *
 * <p>存进存档（{@code <world>/data/caihongcity_currency.dat}），不是配置文件——
 * 状态属于这个存档，换个存档就该重新发。用 {@link PersistentState} 让原版负责落盘，
 * 不自己写文件，避免出现“玩家退出时没写盘”的丢标记问题。
 */
public class GrantedPlayersState extends PersistentState {
    private static final String ID = "caihongcity_currency";
    private static final String GRANTED = "Granted";

    private final Set<UUID> granted = new HashSet<>();

    public static GrantedPlayersState get(ServerWorld world) {
        return world.getServer().getOverworld().getPersistentStateManager()
                .getOrCreate(GrantedPlayersState::fromNbt, GrantedPlayersState::new, ID);
    }

    public boolean has(UUID player) {
        return granted.contains(player);
    }

    /** 记一笔并立刻标脏；调用方不需要再自己 markDirty。 */
    public void mark(UUID player) {
        if (granted.add(player)) {
            markDirty();
        }
    }

    private static GrantedPlayersState fromNbt(NbtCompound nbt) {
        GrantedPlayersState state = new GrantedPlayersState();
        NbtList list = nbt.getList(GRANTED, NbtElement.STRING_TYPE);
        for (int i = 0; i < list.size(); i++) {
            UUID id = parse(list.getString(i));
            if (id != null) {
                state.granted.add(id);
            }
        }
        return state;
    }

    private static UUID parse(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            // 坏数据（手改过的存档）直接跳过，不能让整份状态读失败
            return null;
        }
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList list = new NbtList();
        for (UUID id : granted) {
            list.add(NbtString.of(id.toString()));
        }
        nbt.put(GRANTED, list);
        return nbt;
    }
}
