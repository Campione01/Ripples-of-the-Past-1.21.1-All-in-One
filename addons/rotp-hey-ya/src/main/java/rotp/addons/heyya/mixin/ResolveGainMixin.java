package rotp.addons.heyya.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.heyya.HeyYaState;
import rotp.core.mechanics.resolve.ResolveCounter;

@Mixin(value = ResolveCounter.class, remap = false)
abstract class ResolveGainMixin {
    @Inject(method = "boostAddedValue", at = @At("RETURN"), cancellable = true)
    private void heyya$boost(float base, LivingEntity user, CallbackInfoReturnable<Float> result) {
        if (base > 0 && HeyYaState.encouraged(user)) result.setReturnValue(result.getReturnValue() * 1.15F);
    }
}
