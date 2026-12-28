package rotp.core.api.healing;

import net.minecraft.world.entity.LivingEntity;

/** Add-on behaviour for a living target healed by Gold Experience. */
public interface GoldExperienceLivingHealExtension {
	/**
	 * Side-effect free on both logical sides. A condition permits healing even at full health
	 * or with the strongest regeneration effect already active.
	 */
	default boolean hasHealableCondition(LivingEntity target, LivingEntity healer) {
		return false;
	}

	/** Server only, once after spending the material and applying the living heal. May change the target. */
	default void afterLivingHeal(GoldExperienceLivingHealContext context) {}
}
