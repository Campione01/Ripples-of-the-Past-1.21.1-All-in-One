package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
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

    // The commands count whoever has the Stand in their power afterwards, where Cheap Trick never is.
    @WrapOperation(method = {"setStand(Lnet/minecraft/commands/CommandSourceStack;Ljava/util/Collection;Lrotp/core/powersystem/standpower/type/StandType;ZZ)I",
            "setRandomStand"}, at = @At(value = "INVOKE",
            target = "Lrotp/core/powersystem/standpower/StandPower;setStand(Lrotp/core/powersystem/standpower/type/StandType;)V"))
    private static void cheaptrick$attach(StandPower power, StandType type, Operation<Void> original,
            @Share("attached") LocalBooleanRef attached) {
        attached.set(type == CheapTrickAddon.CHEAP_TRICK.get() && CheapTrickManager.acquire(power.getUser()));
        if (type != CheapTrickAddon.CHEAP_TRICK.get()) {
            original.call(power, type);
        }
    }

    @ModifyExpressionValue(method = {"setStand(Lnet/minecraft/commands/CommandSourceStack;Ljava/util/Collection;Lrotp/core/powersystem/standpower/type/StandType;ZZ)I",
            "setRandomStand"}, at = @At(value = "INVOKE",
            target = "Lrotp/core/powersystem/standpower/StandPower;getPowerType()Lrotp/core/powersystem/standpower/type/StandType;"))
    private static StandType cheaptrick$count(StandType inPower, @Share("attached") LocalBooleanRef attached) {
        return attached.get() ? CheapTrickAddon.CHEAP_TRICK.get() : inPower;
    }
}
