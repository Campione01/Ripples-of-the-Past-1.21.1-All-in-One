package rotp.core.api.hamon;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a user's body makes of its Hamon beyond the trained levels (the Ultimate Lifeform's rainbow Hamon). A body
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

	/**
	 * Whether the techniques of every character can be learned, and any number of them, while the form lasts. The first
	 * one learned picks its character, if none has been picked.
	 */
	default boolean liftsTechniqueLimit() {
		return false;
	}

	/** Server: whether Hamon outlives this death with the body, whatever keepHamonOnDeath says. */
	default boolean keepsHamonOnDeath(LivingEntity user) {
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

	/** The spark of this Hamon, in place of the ordinary one and of every technique's own colour; null for neither. */
	@Nullable
	default ParticleOptions spark() {
		return null;
	}

	/**
	 * Server: a hit of the user's own Hamon has landed. Not called for what an infused block, animal or thing does later.
	 *
	 * @param direct what struck: the user, their wave or their shot; null for none
	 */
	default void afterHit(LivingEntity user, LivingEntity target, @Nullable Entity direct) {}

	/** Whether Sendo Overdrive and hypnosis go off on the press, at their full strength and price, instead of being held. */
	default boolean skipsHolding() {
		return false;
	}

	/** Blocks. */
	default float sendoRadius(float ordinary) {
		return ordinary;
	}

	default int sendoWaves(int ordinary) {
		return ordinary;
	}

	/** Blocks. */
	default float turquoiseRadius(float ordinary) {
		return ordinary;
	}

	default int turquoiseTicks(int ordinary) {
		return ordinary;
	}

	/** How much of the walking speed the Sendo Wave Kick's leap adds to itself. */
	default double kickLeapSpeedShare(double ordinary) {
		return ordinary;
	}

	/** How much of its rise the Sendo Wave Kick's leap keeps, which goes where the user looks. */
	default double kickLeapRiseShare(double ordinary) {
		return ordinary;
	}

	/** The waves the Sendo Wave Kick sends into the ground it lands on. */
	default int kickLandingWaves() {
		return 0;
	}

	/** Blocks. */
	default float kickLandingRadius() {
		return 0.0F;
	}

	default int shockTicks(int ordinary) {
		return ordinary;
	}

	/** The effect's amplifier: 0 is level I. */
	default int shockAmplifier(int ordinary) {
		return ordinary;
	}

	default int hypnosisTicks(int ordinary) {
		return ordinary;
	}

	/**
	 * The Hamon damage of an infused plant, animal or thing, before the size of the user's body counts.
	 *
	 * @param ordinary with {@link #strengthFactor} and the user's energy in it
	 */
	default float infusionDamage(float ordinary) {
		return ordinary;
	}

	/** How long a plant or an animal keeps its infusion. */
	default int infusionTicks(int ordinary) {
		return ordinary;
	}

	/** Whether a block takes the infusion of plants that does not take it from ordinary Hamon. */
	default boolean infuses(BlockState state) {
		return false;
	}

	/** How long whoever touches an infused animal is shocked. */
	default int infusionShockTicks(int ordinary) {
		return ordinary;
	}

	/** Whether the charge of what the user shoots or throws wears off in flight. */
	default boolean shotChargeWearsOff() {
		return true;
	}
}
