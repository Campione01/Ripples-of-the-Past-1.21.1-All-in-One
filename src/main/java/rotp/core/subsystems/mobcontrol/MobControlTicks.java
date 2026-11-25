package rotp.core.subsystems.mobcontrol;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.world.entity.Mob;

/** MobControl's part of the end of a mob's tick (server), outside of its AI step. */
@ApiStatus.Internal
public final class MobControlTicks {
	static final int INSTALL_CHECK_INTERVAL = 20;

	private MobControlTicks() {}

	public static void afterTick(Mob mob, MobControlState state) {
		if (state.installPending) {
			state.install();
		}
		else if (!state.isInstalled() && (mob.tickCount + mob.getId()) % INSTALL_CHECK_INTERVAL == 0
				&& (CreatureBonds.isBonded(mob) || hasStand(mob))) {
			state.install();
		}
		BrainDirectiveAdapter.afterTick(mob, state);
		StandCombatEngine.afterTick(mob, state);
	}

	/** A mob that joins a level with a bond or a Stand gets the control goals at once. */
	public static void onJoin(Mob mob) {
		if (hasStand(mob)) {
			MobControlState.get(mob).install();
		}
	}

	/** A mob gained, changed or lost its Stand: its traits are read again, and one with a Stand gets the goals. */
	public static void onStandChanged(Mob mob, boolean hasStand) {
		MobControlState state = hasStand ? MobControlState.get(mob) : MobControlState.existing(mob);
		if (state != null) {
			state.forgetTraits();
			if (hasStand) {
				state.installLater();
			}
		}
	}

	public static boolean hasStand(Mob mob) {
		StandPower power = StandPower.get(mob);
		return power != null && power.hasPower();
	}
}
