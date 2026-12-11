package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.conversion.interop.MorphPowerInterop;
import rotp.core.impl.powers.hamon.HamonData;

@Mixin(value = HamonData.class, remap = false)
abstract class HamonDataMixin {
    @Inject(method = "canBreatheForHamon", at = @At("HEAD"), cancellable = true)
    private static void twoh$blockUndeadMorphBreathing(LivingEntity entity, CallbackInfoReturnable<Boolean> result) {
        if (MorphPowerInterop.isUndeadMorph(entity)) {
            result.setReturnValue(false);
        }
    }
}
