package rotp.core.api.stand;

import net.minecraft.world.entity.LivingEntity;

/** Add-on ownership of a factor already present in the user's size. Register once during common setup. */
@FunctionalInterface
public interface StandScaleContributor {
	void contribute(LivingEntity user, StandUserSize.Builder context);

	/** Return true only after moving this contributor's resize toward one. One contributor acts per step. */
	default boolean stepScaleRecovery(LivingEntity user, float maxStep) {
		return false;
	}
}
