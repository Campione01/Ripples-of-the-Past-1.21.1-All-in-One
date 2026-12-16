package rotp.core.mixin.client.phantom;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import rotp.core.client.phantom.PhantomContext;
import rotp.core.client.phantom.PhantomMomentsClient;

/** A particle made while the phantoms of a moment are handled is a particle of that moment: it takes its look. */
@Mixin(ParticleEngine.class)
public abstract class ParticleEnginePhantomMixin {
	@Inject(method = "add(Lnet/minecraft/client/particle/Particle;)V", at = @At("HEAD"))
	private void jojo_ripples$phantomParticle(Particle effect, CallbackInfo ci) {
		// The flag speaks for the client thread only; AsyncParticles also adds particles from its tick workers.
		if (!PhantomContext.active || !Minecraft.getInstance().isSameThread()) {
			return;
		}
		PhantomMomentsClient.look().tint(effect);
	}
}
