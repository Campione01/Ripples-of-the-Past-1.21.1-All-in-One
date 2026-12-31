package rotp.core.api.hamon;

import javax.annotation.Nullable;

import rotp.core.impl.powers.hamon.sunburst.SunburstBody;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;

/**
 * Hamon used by a zombie, a vampire or a Pillar Man burns its own user from within: the skin cracks with light for a moment
 * and a share of the maximum health is gone; what burns the user to nothing bursts the body. The core's own Hamon techniques
 * call this themselves. An add-on calls it for a Hamon move of its own, once the move is paid for and has come out.
 *
 * <p>Server side; on the client, for null, and for a user of any other body nothing happens. Every method but
 * {@link #breathe} says whether the user was burnt.</p>
 */
public final class UndeadHamonBurn {
	private UndeadHamonBurn() {}

	/** How much Hamon goes through the user's body for one move. */
	public enum Weight {
		LIGHT, MIDDLE, HEAVY;

		/** The most Hamon energy a light move costs, and a middle one. */
		public static final float LIGHT_MAX_ENERGY = 600.0F;
		public static final float MIDDLE_MAX_ENERGY = 1000.0F;

		/** The weight of a move that costs so much Hamon energy. */
		public static Weight ofEnergy(float energyCost) {
			return energyCost <= LIGHT_MAX_ENERGY ? LIGHT : energyCost <= MIDDLE_MAX_ENERGY ? MIDDLE : HEAVY;
		}
	}

	/** Which part of the user's body the light breaks out of. */
	public enum Limb {
		MAIN_ARM, OFF_ARM, BOTH_ARMS, LEGS, BODY;

		public static Limb of(InteractionHand hand) {
			return hand == InteractionHand.MAIN_HAND ? MAIN_ARM : OFF_ARM;
		}
	}

	/** What a blow or shot that only carries Hamon costs, as a part of a light move. */
	private static final float CARRIED_PART = 0.5F;

	/** One single move. */
	public static boolean move(@Nullable LivingEntity user, Weight weight, Limb limb) {
		SunburstBody body = body(user);
		return body != null && SunburstState.get(user)
				.burnByMove(body.moveLoss(weight), weight.ordinal() / (float) Weight.HEAVY.ordinal(), limb);
	}

	/** One single move whose force depends on its charge (0 to 1): from a light one to a heavy one. */
	public static boolean chargedMove(@Nullable LivingEntity user, float charge, Limb limb) {
		SunburstBody body = body(user);
		float force = Math.clamp(charge, 0.0F, 1.0F);
		return body != null && SunburstState.get(user).burnByMove(body.chargedMoveLoss(force), force, limb);
	}

	/** An ordinary blow, shot or throw that carried Hamon by itself, without being cast: one beat of half a light move. */
	public static boolean carriedBy(@Nullable LivingEntity user, Limb limb) {
		return beat(user, Weight.LIGHT, CARRIED_PART, limb);
	}

	/**
	 * One beat of a move that goes on. A body takes at most one beat in {@link SunburstState#BEAT_TICKS} ticks, whatever it
	 * comes from.
	 *
	 * @param part the part of a single move's cost, 0 to 1
	 */
	public static boolean beat(@Nullable LivingEntity user, Weight weight, float part, Limb limb) {
		SunburstBody body = body(user);
		return body != null && SunburstState.get(user).burnByBeat(body.moveLoss(weight) * Math.clamp(part, 0.0F, 1.0F), limb);
	}

	/** One tick of Hamon breathing. Whoever fills a Hamon bar by breathing calls it every tick; HamonData does it itself. */
	public static void breathe(@Nullable LivingEntity user) {
		breathe(user, 0);
	}

	/**
	 * The same for a body that breathes Hamon without holding it as a power any more, and whose power does not remember it as
	 * a vampire's does.
	 *
	 * @param rememberedStrengthLevel the Strength level of the Hamon it once had: the wave of its burst is that strong. Not
	 *        asked for while the user holds Hamon.
	 */
	public static void breathe(@Nullable LivingEntity user, int rememberedStrengthLevel) {
		if (body(user) != null) {
			SunburstState.get(user).breathe(rememberedStrengthLevel);
		}
	}

	@Nullable
	private static SunburstBody body(@Nullable LivingEntity user) {
		return user == null || user.level().isClientSide() ? null : SunburstBody.of(user);
	}
}
