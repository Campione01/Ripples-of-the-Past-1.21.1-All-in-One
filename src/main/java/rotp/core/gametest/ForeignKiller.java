package rotp.core.gametest;

import net.minecraft.world.entity.LivingEntity;

/** Runs only in a copy that {@link SimulatedKiller} renames out of the core's packages. */
public final class ForeignKiller implements SimulatedKiller.Kills {
	public ForeignKiller() {}

	@Override
	public void kill(LivingEntity victim) {
		victim.kill();
	}

	@Override
	public void emptyHealth(LivingEntity victim) {
		victim.setHealth(0.0F);
	}

	@Override
	public void die(LivingEntity victim) {
		victim.die(victim.damageSources().generic());
	}
}
