package rotp.core.client.particle;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.client.time.ClientRegionalTimeDilationTickAccumulator;

/**
 * Regional time dilation of one particle tick. The fractional tick budget is kept on the particle itself and never on
 * the engine: a client mod may tick the particles of one engine on several threads at once (AsyncParticles), each
 * particle on one thread at a time, so nothing here is shared between particles.
 */
@ApiStatus.Internal
public final class RegionalParticleTicks {
	/** Implemented by Particle. */
	@ApiStatus.Internal
	public interface Holder {
		@Nullable
		ClientRegionalTimeDilationTickAccumulator jojo_ripples$regionalTickBudget();

		void jojo_ripples$setRegionalTickBudget(@Nullable ClientRegionalTimeDilationTickAccumulator budget);
	}

	/**
	 * Whether the particle skips this real tick at the resolved factor. At a vanilla factor nothing is written unless
	 * the particle still holds a budget from a slower region, which it then drops.
	 */
	public static boolean skipsTick(Holder particle, float factor) {
		ClientRegionalTimeDilationTickAccumulator budget = particle.jojo_ripples$regionalTickBudget();
		if (factor >= 1.0F) {
			if (budget != null) {
				particle.jojo_ripples$setRegionalTickBudget(null);
			}
			return false;
		}
		if (budget == null) {
			budget = new ClientRegionalTimeDilationTickAccumulator();
			particle.jojo_ripples$setRegionalTickBudget(budget);
		}
		return !budget.advance(factor);
	}

	/**
	 * The factor a particle's own ticks still need. A particle factor is against real time, but particles tick on the
	 * client timer, which already runs at the timer factor; a particle cannot tick faster than its client.
	 */
	public static float tickFactor(float particleFactor, float timerFactor) {
		return particleFactor < timerFactor ? particleFactor / timerFactor : 1.0F;
	}

	private RegionalParticleTicks() {}
}
