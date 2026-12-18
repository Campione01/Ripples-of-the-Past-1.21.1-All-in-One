package rotp.core.api.stand;

import java.util.Map;

import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * Which melee rule a Stand follows now and how far it strikes (owner, 2026-12-17). Every distance is in blocks at the
 * Stand's current size and already follows the server's strict melee distance and melee reach limit; both sides answer.
 */
public final class StandMeleeReachQuery {
	private StandMeleeReachQuery() {}

	/** The profile in force: the Stand entity's own, else the core's row for its type, else its control type's. */
	public static MeleeReachProfile profile(StandEntity stand) {
		return StandMeleeReach.profile(stand);
	}

	/** Which melee group the Stand is in now; {@link MeleeReachProfile.Group#NONE} when it is not melee. */
	public static MeleeReachProfile.Group group(StandEntity stand) {
		return StandMeleeReach.group(stand);
	}

	/** How far its strikes keep full strength (F). */
	public static double fullStrengthRange(StandEntity stand, LivingEntity user) {
		return StandMeleeReach.fullStrengthRange(stand, user);
	}

	/** How far its strikes reach at all (M), or under remote control how far it goes from its user. */
	public static double farthestReach(StandEntity stand, LivingEntity user, boolean remoteControl) {
		return StandMeleeReach.maxReach(stand, user, remoteControl);
	}

	/** The core's own rows by Stand type id, which an add-on's profile overrides. */
	public static Map<ResourceLocation, MeleeReachProfile> coreRows() {
		return StandMeleeReach.coreRows();
	}
}
