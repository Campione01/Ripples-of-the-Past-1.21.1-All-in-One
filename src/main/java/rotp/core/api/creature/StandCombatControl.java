package rotp.core.api.creature;

import rotp.core.api.stand.StandUserSize;
import rotp.core.subsystems.mobcontrol.MobControlState;
import rotp.core.subsystems.mobcontrol.StandCombatEngine;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Who moves a mob that fights with its Stand, for any Stand AI (mob Stand users): a mob that walks to its target by
 * itself keeps doing so and its Stand strikes on arrival. One that shoots, or has no attack of its own, approaches
 * within {@link #approachDistance(Mob)} blocks and faces its target (STAND_COMBAT band, under any order). A long-range Stand
 * only turns it toward the target. It engages at {@link #ENGAGE_HEALTH} of its health or more and lets go below
 * {@link #RETREAT_HEALTH} (a bonded creature then falls back to its owner, any other flees as its kind does), never
 * changing its mind within {@link #DWELL_TICKS} ticks. Call {@link #engage} while the fight lasts (every tick or every
 * few); a mob not asked for {@code 40} ticks is let go. A mob under a Stand-only policy (MobStandAI#setCombat) is never
 * moved or turned: NATIVE.
 */
public final class StandCombatControl {
	public static final float ENGAGE_HEALTH = 0.5F;
	public static final float RETREAT_HEALTH = 0.25F;
	public static final int DWELL_TICKS = 20;
	/** @deprecated This is the normal-size distance. Use {@link #approachDistance(Mob)} for the current Stand. */
	@Deprecated
	public static final double APPROACH_DISTANCE = 2.5D;

	public enum Decision {
		/** The mob's own goals move it. */
		NATIVE,
		/** Brought to the target and facing it. */
		APPROACH,
		/** Only turned toward the target. */
		FACE,
		/** Not fighting: too hurt. */
		RETREAT
	}

	private StandCombatControl() {}

	/** Resume approaching when farther from the target than this. */
	public static double approachDistance(Mob mob) {
		return StandUserSize.approachDistance(mob, APPROACH_DISTANCE);
	}

	/** Stop once within this distance of the target. */
	public static double approachStopDistance(Mob mob) {
		return StandUserSize.approachDistance(mob, APPROACH_DISTANCE - 0.5D);
	}

	public static MobCombatStyle styleOf(Mob mob) {
		return MobControlState.get(mob).combatStyle();
	}

	/**
	 * @param longRangeStand whether the mob's Stand fights from afar
	 * @param standUsable    whether its Stand can strike now (a shooter falls back on its bow when it cannot)
	 */
	public static Decision engage(Mob mob, LivingEntity target, boolean longRangeStand, boolean standUsable) {
		if (mob.level().isClientSide()) {
			return Decision.NATIVE;
		}
		return StandCombatEngine.engage(mob, target, longRangeStand, standUsable);
	}

	public static void disengage(Mob mob) {
		StandCombatEngine.disengage(mob);
	}

	public static boolean isEngaged(Mob mob) {
		return StandCombatEngine.isEngaged(mob);
	}
}
