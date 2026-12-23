package rotp.core.subsystems.history.apply;

import java.util.function.Supplier;

import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.SummonedStand;

import net.minecraft.world.entity.Entity;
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

	/**
	 * Lets an entity read saved data with its Stand out: the data brings a Stand power that knows nothing of it. The Stand
	 * stays its user's, unless the data names another type; then it is called back.
	 */
	public static <T> T keepingOut(Entity entity, Supplier<T> load) {
		LivingEntity user = entity instanceof LivingEntity living ? living : null;
		StandPower previous = user != null ? StandPower.get(user) : null;
		SummonedStand summoned = previous != null ? previous.getSummonedStand() : null;
		StandType type = previous != null ? previous.getPowerType() : null;
		try {
			return load.get();
		}
		finally {
			StandPower restored = user != null ? StandPower.get(user) : null;
			if (summoned != null && restored != previous) {
				if (restored != null && restored.getPowerType() == type) {
					restored.setSummonedStand(summoned);
				}
				else if (type != null) {
					type.forceUnsummon(user, previous);
				}
			}
		}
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
