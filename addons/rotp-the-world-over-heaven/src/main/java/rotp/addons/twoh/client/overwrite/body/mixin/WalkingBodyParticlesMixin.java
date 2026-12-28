package rotp.addons.twoh.client.overwrite.body.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.client.overwrite.body.BodyParticles;

@Mixin(ParticleEngine.class)
abstract class WalkingBodyParticlesMixin {
    @Inject(method = "add", at = @At("HEAD"))
    private void twoh$comeFromWalkingBlock(Particle particle, CallbackInfo callback) {
        BodyParticles.place(particle);
    }
}
