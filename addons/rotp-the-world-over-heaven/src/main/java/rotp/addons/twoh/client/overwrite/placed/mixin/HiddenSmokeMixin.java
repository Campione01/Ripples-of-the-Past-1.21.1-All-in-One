package rotp.addons.twoh.client.overwrite.placed.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

@Mixin(ParticleEngine.class)
abstract class HiddenSmokeMixin {
    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void twoh$hideSmoke(Particle particle, CallbackInfo callback) {
        if (PlacedLooks.isUnseen()) callback.cancel();
    }
}
