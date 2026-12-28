package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.CheapTrickMixinPlugin;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import rotp.core.powersystem.standpower.StandInstance;

/** Let a rider disc reach ordinary item use even when the player already has a Stand. */
@Pseudo
@Mixin(targets = "rotp.addons.tempdisc.TempDiscEvents", remap = false)
abstract class TemporaryDiscMixin {
    @ModifyExpressionValue(method = CheapTrickMixinPlugin.ON_DISC,
            at = @At(value = "INVOKE", target = CheapTrickMixinPlugin.DISC_STAND))
    private static StandInstance cheaptrick$separate(StandInstance borrowed) {
        return borrowed != null && borrowed.getStandType() == CheapTrickAddon.CHEAP_TRICK.get() ? null : borrowed;
    }
}
