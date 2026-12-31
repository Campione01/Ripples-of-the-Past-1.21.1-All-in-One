package rotp.core.gametest;

import net.minecraft.world.entity.LivingEntity;

/** Stands in for another mod that ends a life by force, as {@link SimulatedMover} does for one that moves a player. */
public final class SimulatedKiller {
	private static final Kills KILLS = SimulatedMover.standIn(
			"rotp/core/gametest/ForeignKiller", "foreignkill/ForeignKiller", Kills.class);

	private SimulatedKiller() {}

	/** What such a mod does: {@link ForeignKiller}. */
	public interface Kills {
		void kill(LivingEntity victim);

		void emptyHealth(LivingEntity victim);

		void die(LivingEntity victim);
	}

	public static Kills another() {
		return KILLS;
	}
}
