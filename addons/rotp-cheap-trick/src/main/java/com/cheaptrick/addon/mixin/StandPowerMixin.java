package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.logic.CheapTrickManager;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@Mixin(value = StandPower.class, remap = false)
abstract class StandPowerMixin {
    // Commands and direct grants bypass the transition API. Never install a mirror.
    @Inject(method = "setStandInstance(Ljava/util/Optional;)V", at = @At("HEAD"), cancellable = true)
    private void cheaptrick$ordinaryChange(Optional<StandInstance> next, CallbackInfo ci) {
        StandPower power = (StandPower) (Object) this;
        if (next.isEmpty()) {
            CheapTrickManager.clear(power.getUser());
        } else if (next.get().getStandType() == CheapTrickAddon.CHEAP_TRICK.get()) {
            CheapTrickManager.acquire(power.getUser());
            ci.cancel();
        }
    }
}
