package rotp.addons.twoh.overwrite.conversion.species.mixin;

import rotp.addons.twoh.overwrite.conversion.traits.MorphTraits;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PowderSnowBlock.class)
abstract class MorphPowderSnowMixin {
    @Inject(method = "canEntityWalkOnPowderSnow", at = @At("RETURN"), cancellable = true)
    private static void twoh$walkForSpecies(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && MorphTraits.has(entity, "powder_snow_walk")) result.setReturnValue(true);
    }
}
