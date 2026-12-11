package rotp.addons.twoh.overwrite.conversion.species.mixin;

import rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.mechanics.JojoDefinitions;

@Mixin(JojoDefinitions.class)
abstract class MorphCoreWeaknessMixin {
    @Inject(method = "hasHamonWeakness", at = @At("RETURN"), cancellable = true)
    private static void twoh$morphHamonWeakness(LivingEntity entity, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && MorphWeaknesses.has(entity, "hamon")) result.setReturnValue(true);
    }
}
