package com.caihongcity.portal;

import com.caihongcity.portal.account.AccountStore;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** 首次进服的双语提示。 */
public final class JoinListener {

    private JoinListener() {
    }

    public static void register(AccountStore accounts, boolean pairing) {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            final var player = handler.getPlayer();
            accounts.syncName(player.getUuid(), player.getGameProfile().getName());
            if (accounts.exists(player.getUuid())) {
                return;
            }
            final String zh = pairing ? "/account code" : "/account create 密码";
            final String en = pairing ? "/account code" : "/account create <password>";
            player.sendMessage(Text.literal("[彩虹市] 你还没有网页账户。在聊天栏输入 ")
                    .formatted(Formatting.GRAY)
                    .append(Text.literal(zh).formatted(Formatting.AQUA)
                            .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, zh))
                                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal("点击填入命令")))))
                    .append(Text.literal(pairing ? " 领取网页登录码。" : " 创建。").formatted(Formatting.GRAY)), false);
            player.sendMessage(Text.literal("[Portal] No web account yet. Type ")
                    .formatted(Formatting.GRAY)
                    .append(Text.literal(en).formatted(Formatting.AQUA)
                            .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, en))
                                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal("Click to fill")))))
                    .append(Text.literal(pairing ? " to get a web login code." : " to create one.").formatted(Formatting.GRAY)), false);
        });
    }
}
