package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.core.command.commands.StandCommand;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

@Mixin(value = StandCommand.class, remap = false)
abstract class StandCommandMixin {
    @WrapOperation(method = "setStand(Lnet/minecraft/commands/CommandSourceStack;Ljava/util/Collection;Lrotp/core/powersystem/standpower/type/StandType;ZZ)I", at = @At(value = "INVOKE",
            target = "Lrotp/core/command/commands/StandCommand;clearBeforeReplace(Lrotp/core/powersystem/standpower/StandPower;)V"))
    private static void cheaptrick$give(StandPower power, Operation<Void> original, CommandSourceStack source,
            Collection<?> targets, StandType type, boolean replace, boolean force) {
        if (type != CheapTrickAddon.CHEAP_TRICK.get()) {
            if (replace) CheapTrickManager.clear(power.getUser());
            original.call(power);
        }
    }

    @WrapOperation(method = "setRandomStand", at = @At(value = "INVOKE",
            target = "Lrotp/core/command/commands/StandCommand;clearBeforeReplace(Lrotp/core/powersystem/standpower/StandPower;)V"))
    private static void cheaptrick$random(StandPower power, Operation<Void> original, CommandSourceStack source,
            Collection<?> targets, boolean replace) {
        if (replace) CheapTrickManager.clear(power.getUser());
        original.call(power);
    }
}
