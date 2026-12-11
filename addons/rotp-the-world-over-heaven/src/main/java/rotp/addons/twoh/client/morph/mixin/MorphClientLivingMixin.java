package rotp.addons.twoh.client.morph.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.client.morph.MorphClientMovement;

/** The local player climbs walls and stands on lava on his own client as his species does on the server. */
@Mixin(LivingEntity.class)
abstract class MorphClientLivingMixin {
    @Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
    private void twoh$morphClientClimb(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && (Object) this instanceof LocalPlayer player && MorphClientMovement.canClimb(player)) {
            result.setReturnValue(true);
        }
    }

    @Inject(method = "canStandOnFluid", at = @At("RETURN"), cancellable = true)
    private void twoh$morphClientLava(FluidState fluid, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && (Object) this instanceof LocalPlayer player
                && MorphClientMovement.standsOn(player, fluid)) {
            result.setReturnValue(true);
        }
    }
}
