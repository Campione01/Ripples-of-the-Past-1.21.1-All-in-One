package rotp.core.subsystems.history.apply;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.world.entity.LivingEntity;

/**
 * A Stand that is out is a manifestation of its user, not saved data: a rewind calls it back before it replaces the
 * user and calls it out again afterwards if it was out at the mark.
 */
public final class StandLinks {
	private StandLinks() {}

	public static boolean isOut(LivingEntity user) {
		StandPower power = StandPower.get(user);
		return power != null && power.hasPower() && power.isSummoned();
	}

	/** @return whether a Stand was out and is called back now */
	public static boolean callBack(LivingEntity user) {
		StandPower power = StandPower.get(user);
		if (power != null && power.hasPower() && power.isSummoned()) {
			power.getPowerType().forceUnsummon(user, power);
			return true;
		}
		return false;
	}

	public static void callOut(LivingEntity user) {
		StandPower power = StandPower.get(user);
		if (power != null && power.hasPower() && !power.isSummoned()) {
			power.getPowerType().summon(user, power);
		}
	}
}
