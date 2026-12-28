package rotp.core.mixin.client.time;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.client.time.ClientRegionalTimeDilationPolicies;
import rotp.core.api.client.time.ClientRegionalTimeDilationQuery;
import rotp.core.api.client.time.ClientRegionalTimeDilationSurface;
import rotp.core.client.particle.RegionalParticleTicks;
import rotp.core.client.timeflow.ClientTimerRegionalFactor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.world.phys.Vec3;

// No engine state: AsyncParticles calls tickParticle for many particles of this engine on worker threads at once.
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineRegionalTimeDilationMixin {
	@Inject(method = "tickParticle", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$scheduleRegionalTick(
			Particle particle,
			CallbackInfo ci) {
		if (!particle.isAlive()) {
			return;
		}

		Vec3 position = particle.getPos();
		float factor = RegionalParticleTicks.tickFactor(
				ClientRegionalTimeDilationPolicies.resolve(
						new ClientRegionalTimeDilationQuery(
								ClientRegionalTimeDilationSurface.PARTICLE,
								position,
								Minecraft.getInstance().player)),
				ClientTimerRegionalFactor.current());
		if (RegionalParticleTicks.skipsTick(
				(RegionalParticleTicks.Holder) particle,
				factor)) {
			jojo_ripples$stabilizeSkippedTick(
					(ParticleRegionalTimeDilationInterpolationAccessor)
							(Object) particle);
			ci.cancel();
		}
	}

	@Unique
	private static void jojo_ripples$stabilizeSkippedTick(
			ParticleRegionalTimeDilationInterpolationAccessor particle) {
		particle.jojo_ripples$setPreviousX(
				particle.jojo_ripples$getCurrentX());
		particle.jojo_ripples$setPreviousY(
				particle.jojo_ripples$getCurrentY());
		particle.jojo_ripples$setPreviousZ(
				particle.jojo_ripples$getCurrentZ());
		particle.jojo_ripples$setPreviousRoll(
				particle.jojo_ripples$getCurrentRoll());
	}
}
