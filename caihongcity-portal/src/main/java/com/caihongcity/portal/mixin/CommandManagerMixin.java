package com.caihongcity.portal.mixin;

import com.caihongcity.portal.CommandGuard;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CommandManager.class)
public class CommandManagerMixin {

    @Inject(method = "executeWithPrefix", at = @At("HEAD"))
    private void caihong$enter(ServerCommandSource source, String command, CallbackInfoReturnable<Integer> cir) {
        CommandGuard.enterCommand(command);
    }

    @Inject(method = "executeWithPrefix", at = @At("RETURN"))
    private void caihong$exit(ServerCommandSource source, String command, CallbackInfoReturnable<Integer> cir) {
        CommandGuard.exitCommand();
    }
}
