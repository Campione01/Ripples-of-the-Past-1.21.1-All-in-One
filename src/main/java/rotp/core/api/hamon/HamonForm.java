package rotp.core.api.hamon;

import net.minecraft.world.entity.LivingEntity;

/**
 * What a user's body makes of its Hamon beyond the trained levels (the Ultimate Lifeform's hundredfold Hamon). A body
 * hands its form in through {@link HamonForms}; Hamon asks it every tick on both sides and saves nothing of it, so the
 * form ends with the body. Each method is given the ordinary value and returns it unless the form changes it.
 */
public interface HamonForm {
	/** Hamon as it was trained. */
	HamonForm ORDINARY = new HamonForm() {};

	/** The damage factor in place of the one of the Strength level (1 to 7), not on top of it. */
	default float strengthFactor(float levelFactor) {
		return levelFactor;
	}

	/**
	 * The ticks in which the bar fills itself from empty, without a breath, a pose or air; 0 when it has to be breathed.
	 * A body that breathes by itself never runs short of breath, and nothing in its blood holds its Hamon back.
	 */
	default int selfBreathingTicks() {
		return 0;
	}

	default boolean breathesByItself() {
		return selfBreathingTicks() > 0;
	}

	/** Whether the techniques of every character can be learned, and any number of them, while the form lasts. */
	default boolean liftsTechniqueLimit() {
		return false;
	}

	/** Whether Hamon outlives the user's death with this body, whatever keepHamonOnDeath says. */
	default boolean keepsHamonOnDeath() {
		return false;
	}

	/** Whether {@link #tickAura} takes the place of the ordinary aura. */
	default boolean hasOwnAura() {
		return false;
	}

	/**
	 * Client: this tick's aura, while the user has the Hamon bar open and for some time after each technique.
	 *
	 * @param energyShare how full the bar is, 0 to 1
	 */
	default void tickAura(LivingEntity user, float energyShare) {}
}
