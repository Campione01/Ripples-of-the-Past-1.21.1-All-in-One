package rotp.addons.twoh.overwrite.conversion.species.mixin;

import rotp.addons.twoh.overwrite.conversion.traits.MorphTraits;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class MorphLivingMixin {
    @Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
    private void twoh$climbForSpecies(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && (Object) this instanceof ServerPlayer player
                && MorphTraits.canClimb(player)) result.setReturnValue(true);
    }

    @Inject(method = "canStandOnFluid", at = @At("RETURN"), cancellable = true)
    private void twoh$walkOnSpeciesFluid(FluidState fluid, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && fluid.is(FluidTags.LAVA)
                && MorphTraits.has((LivingEntity) (Object) this, "lava_walk")) result.setReturnValue(true);
    }

    @Inject(method = "isInvertedHealAndHarm", at = @At("RETURN"), cancellable = true)
    private void twoh$invertEffectsForUndead(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && MorphTraits.has((LivingEntity) (Object) this, "undead")) result.setReturnValue(true);
    }
}
