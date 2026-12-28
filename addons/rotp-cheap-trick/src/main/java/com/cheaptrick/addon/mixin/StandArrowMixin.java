package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.logic.CheapTrickManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.powersystem.standpower.type.StandType;

@Mixin(value = StandArrowItem.class, remap = false)
abstract class StandArrowMixin {
    // The arrow normally verifies its grant by reading the slot back.
    @Inject(method = "giveResolvedStand", at = @At(value = "INVOKE",
            target = "Lrotp/core/powersystem/standpower/StandPower;setStand(Lrotp/core/powersystem/standpower/type/StandType;)V"),
            cancellable = true)
    private static void cheaptrick$arrow(LivingEntity host, StandType type, CallbackInfoReturnable<Boolean> cir) {
        if (type == CheapTrickAddon.CHEAP_TRICK.get()) {
            cir.setReturnValue(CheapTrickManager.acquire(host));
        }
    }
}
