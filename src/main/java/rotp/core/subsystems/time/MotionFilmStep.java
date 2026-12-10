package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * A travel call that stands for one vanilla tick within a field player's tick: a glide runs vanilla's elytra branch once
 * for each vanilla tick that begins in the tick. Inside such a call the entity's motion step rate
 * ({@link rotp.core.api.time.EntityTimeRates#motionStepRate}) reads as 1 and its gravity as vanilla's.
 */
@ApiStatus.Internal
public final class MotionFilmStep {
	private MotionFilmStep() {}

	/** Implemented by LivingEntity. */
	public interface Holder {
		/** 1 inside a travel call that stands for a vanilla tick, 0 outside one. */
		float jojo_ripples$filmStep();

		/** The whole tick's rate of that call. */
		float jojo_ripples$filmRate();
	}

	/**
	 * Implemented by LivingEntity: a firework rocket's boost on a field player's glide, which the glide then takes in
	 * each vanilla tick that begins in its next travel, as vanilla's rocket boosts each tick.
	 */
	public interface GlideBoost {
		void jojo_ripples$boostNextGlide();
	}

	/** FireworkRocketEntity's boost in vanilla units: 0.1 look, and half the way to 1.5 look. */
	public static Vec3 rocketBoost(Vec3 motion, Vec3 look) {
		return motion.add(look.x * 0.1 + (look.x * 1.5 - motion.x) * 0.5, look.y * 0.1 + (look.y * 1.5 - motion.y) * 0.5,
				look.z * 0.1 + (look.z * 1.5 - motion.z) * 0.5);
	}

	/** 1 inside a travel call that stands for a vanilla tick, 0 outside one. */
	public static float stepRate(Entity entity) {
		return entity instanceof Holder holder ? holder.jojo_ripples$filmStep() : 0.0F;
	}

	/** The factor that takes the entity's gravity at its tick's rate to vanilla's: (1 / rate) squared in a vanilla tick. */
	public static double gravityScale(Entity entity) {
		if (!(entity instanceof Holder holder) || !(holder.jojo_ripples$filmStep() > 0.0F)) {
			return 1.0;
		}
		double share = (double) holder.jojo_ripples$filmStep() / holder.jojo_ripples$filmRate();
		return share * share;
	}
}
