package rotp.addons.maidinheaven.compat.tlm.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.maidinheaven.compat.tlm.MihConstitution;
import rotp.core.mechanics.standarrow.StandVirusEffect;

@Mixin(value = StandVirusEffect.class, remap = false)
abstract class MihMeteoriteMixin {
    @Inject(method = "onNearbyVirusSource", at = @At("HEAD"), cancellable = true, require = 1)
    private static void mih$skipDuringRecovery(LivingEntity target, CallbackInfo ci) {
        if (MihConstitution.recovering(target)) ci.cancel();
    }
}
