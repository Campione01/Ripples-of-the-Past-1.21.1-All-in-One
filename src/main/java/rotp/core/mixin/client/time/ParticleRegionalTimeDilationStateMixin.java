package rotp.core.mixin.client.time;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import rotp.core.api.client.time.ClientRegionalTimeDilationTickAccumulator;
import rotp.core.client.particle.RegionalParticleTicks;

import net.minecraft.client.particle.Particle;

@Mixin(Particle.class)
public abstract class ParticleRegionalTimeDilationStateMixin implements RegionalParticleTicks.Holder {
	@Unique
	@Nullable
	private ClientRegionalTimeDilationTickAccumulator jojo_ripples$regionalTickBudget;

	@Override
	@Nullable
	public ClientRegionalTimeDilationTickAccumulator jojo_ripples$regionalTickBudget() {
		return jojo_ripples$regionalTickBudget;
	}

	@Override
	public void jojo_ripples$setRegionalTickBudget(@Nullable ClientRegionalTimeDilationTickAccumulator budget) {
		jojo_ripples$regionalTickBudget = budget;
	}
}
