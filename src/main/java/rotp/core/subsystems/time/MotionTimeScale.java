package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;

import rotp.core.api.time.EntityTimeRates;

/**
 * The arithmetic of EntityTimeRates' MOTION rate r for a living entity that moves as in a film slowed 1/r times. The
 * provider scales its walking and swimming speeds by r and its gravity by r squared (Made in Heaven). In the air the core
 * keeps the vertical motion on that film: velocities times r, accelerations times r squared, and the per-tick vertical
 * drag weakened ({@link #airDrag}) so that a fall's terminal speed is r times vanilla's; a jump reaches its full height
 * about 1/r times later. In water and lava a tick's drag is that of r vanilla ticks ({@link #drag}) and the pushes are
 * raised to match ({@link #pushFactor}): the steady speeds stay r times vanilla's, and a bob, a dive or a start from rest
 * plays out over 1/r times as many ticks, not over as many ticks r times as far. Vanilla's sinking rule runs on the
 * velocity divided by r and the gravity divided by r squared. At r = 1 every value is vanilla.
 */
@ApiStatus.Internal
public final class MotionTimeScale {
	/** LivingEntity.travel's vertical air drag. */
	public static final double AIR_DRAG = 0.98F;
	/** The share of its velocity Levitation keeps each tick (travel: v + (speed - v) x 0.2). */
	private static final double LEVITATION_KEEP = 1.0 - 0.2;
	private static final int MAX_JUMP_TICKS = 100_000;

	private MotionTimeScale() {}

	/** The entity's gravity without its attribute modifiers, 0 without gravity. */
	public static double baseGravity(LivingEntity entity) {
		if (entity.isNoGravity()) {
			return 0.0;
		}
		AttributeInstance gravity = entity.getAttribute(Attributes.GRAVITY);
		return gravity != null ? gravity.getBaseValue() : entity.getGravity();
	}

	/**
	 * The per-tick vertical drag in the air at rate r: under gravity times r squared a fall then tends to r times vanilla's
	 * terminal speed, g d / (1 - d) (3.92 blocks a tick), and it gets there about 1/r times later (about d^r a tick).
	 */
	public static double airDrag(float rate) {
		if (rate == 1.0F || !(rate > 0.0F)) {
			return AIR_DRAG;
		}
		return AIR_DRAG / (AIR_DRAG + rate * (1.0 - AIR_DRAG));
	}

	/** Implemented by Entity: whether a bubble column pushed it in this tick or the one before. */
	public interface BubbleColumnTouch {
		boolean jojo_ripples$inBubbleColumn();
	}

	/** Whether travel uses fluid motion, even when a wading entity also stands on the bottom. */
	public static boolean usesFluidTravel(LivingEntity entity, boolean affectedByFluids) {
		if (!affectedByFluids) {
			return false;
		}
		FluidState fluid = entity.level().getFluidState(entity.blockPosition());
		return !entity.canStandOnFluid(fluid)
				&& (entity.isInWater() || entity.isInLava()
						|| fluid.getFluidType() != NeoForgeMod.LAVA_TYPE.value() && entity.isInFluidType(fluid));
	}

	/**
	 * The rate a fluid's drag and pushes are taken at for this entity: 1 in a bubble column, whose pushes hold a being
	 * at the column's speed cap each tick, which a drag of r vanilla ticks after it would not keep.
	 */
	public static float fluidDragRate(Entity entity, float rate) {
		return entity instanceof BubbleColumnTouch touch && touch.jojo_ripples$inBubbleColumn() ? 1.0F : rate;
	}

	/**
	 * The factor on LocalPlayer's sneak down a fluid, which is scaled as LivingEntity's kick up it: by {@link #pushFactor}
	 * at the fluid's vertical drag, and in lava, whose kick SWIM_SPEED does not carry, also by a field player's rate.
	 */
	public static double fluidSinkFactor(LivingEntity entity, FluidType fluid) {
		boolean lava = fluid == NeoForgeMod.LAVA_TYPE.value();
		double factor = pushFactor(lava ? 0.5 : (double) 0.8F, fluidDragRate(entity, EntityTimeRates.motionStepRate(entity)));
		return lava ? factor * TimeFlowPlayerActions.motionRate(entity) : factor;
	}

	/**
	 * A drag that keeps a share d of a velocity each vanilla tick, over a tick at rate r: that of r vanilla ticks, d^r.
	 * Water's and lava's drags take a velocity to its steady speed within a few ticks: kept per tick, a pull back into
	 * the water at 4 times would carry four times as far before the drag stops it, and slowed, every bob would die out.
	 */
	public static double drag(double drag, float rate) {
		if (rate == 1.0F || !(rate > 0.0F) || !(drag > 0.0) || !(drag < 1.0)) {
			return drag;
		}
		return Math.pow(drag, rate);
	}

	/**
	 * The factor on a per-tick push the provider already scales by r (a swimming speed, the kick up a fluid, a sink by
	 * gravity), so that under {@link #drag} it still drives the being to r times vanilla's steady speed:
	 * (1 - d^r) / (1 - d).
	 */
	public static double pushFactor(double drag, float rate) {
		if (rate == 1.0F || !(rate > 0.0F) || !(drag > 0.0) || !(drag < 1.0)) {
			return 1.0;
		}
		return (1.0 - Math.pow(drag, rate)) / (1.0 - drag);
	}

	/**
	 * Swimming toward the pitch moves a share {@code gain} of the way to the look's height each tick, and the water's
	 * drag {@code drag} follows. The share of a tick at rate r: what r vanilla ticks leave, 1 - (1 - gain)^r.
	 */
	public static double pitchGain(double gain, float rate) {
		if (rate == 1.0F || !(rate > 0.0F) || !(gain > 0.0) || !(gain < 1.0)) {
			return gain;
		}
		return 1.0 - Math.pow(1.0 - gain, rate);
	}

	/**
	 * The height swimming moves toward at rate r with {@link #pitchGain} and the water's drag of r, so that the steady
	 * speed is r times vanilla's. Vanilla's tick moves a share g toward the look's height t, moves, keeps d of the speed
	 * and sinks by s ({@code sink}, 0 for none), which settles at w = (g t - (1 - g) s) / (1 - (1 - g) d). At rate r the
	 * sink is r s pushed by {@link #pushFactor}, and the target is set so that the same rule settles at r w.
	 */
	public static double pitchTarget(double lookY, double gain, double drag, double sink, float rate) {
		if (rate == 1.0F || !(rate > 0.0F) || !(gain > 0.0) || !(gain < 1.0) || !(drag > 0.0) || !(drag < 1.0)) {
			return rate * lookY;
		}
		double settled = (gain * lookY - (1.0 - gain) * sink) / (1.0 - (1.0 - gain) * drag);
		double pull = pitchGain(gain, rate);
		double keptPerTick = (1.0 - pull) * drag(drag, rate);
		return (rate * settled * (1.0 - keptPerTick) + (1.0 - pull) * rate * sink * pushFactor(drag, rate)) / pull;
	}

	/** The factor on Levitation's speed that gives r times vanilla's steady rise, (0.2 speed d) / (1 - 0.8 d), at the air drag of r. */
	public static double levitationSpeedFactor(float rate) {
		if (rate == 1.0F || !(rate > 0.0F)) {
			return 1.0;
		}
		double drag = airDrag(rate);
		return rate * AIR_DRAG * (1.0 - LEVITATION_KEEP * drag) / (drag * (1.0 - LEVITATION_KEEP * AIR_DRAG));
	}

	/**
	 * The climb speed travel sets on a ladder, vine or powder snow, so that the rise of each tick, (speed - gravity)
	 * times the air drag of r, is r times vanilla's (speed - base gravity) times its drag.
	 */
	public static double climbSpeed(double vanillaSpeed, float rate, double gravity, double baseGravity) {
		return (vanillaSpeed - baseGravity) * rate * AIR_DRAG / airDrag(rate) + gravity;
	}

	/** Slow Falling's cap on the gravity, an acceleration: r squared times vanilla's. */
	public static double slowFallingCap(double vanillaCap, float rate) {
		return vanillaCap * rate * rate;
	}

	/**
	 * The jump power that reaches, under the entity's gravity and the air drag of r, the height its plain power plus Jump
	 * Boost's bonus reaches at its base gravity and vanilla's drag. The provider keeps the plain jump's height under
	 * vanilla's drag (Made in Heaven's jump strength does), so the plain power is taken for that height.
	 */
	public static double jumpPower(double plainPower, double bonus, double gravity, double baseGravity, float rate) {
		if (!(gravity > 0.0) || !(plainPower >= 0.0) || !Double.isFinite(bonus)) {
			return plainPower + bonus;
		}
		double height = jumpHeight(plainPower, gravity, AIR_DRAG);
		if (bonus != 0.0) {
			if (!(baseGravity > 0.0)) {
				return plainPower + bonus;
			}
			double basePlainPower = powerForHeight(height, baseGravity, AIR_DRAG);
			height = jumpHeight(basePlainPower + bonus, baseGravity, AIR_DRAG);
		}
		return powerForHeight(height, gravity, airDrag(rate));
	}

	/**
	 * The lift travel sets against a wall at the end of a tick in water or lava, so that once out of the fluid the being
	 * rises as high as vanilla's: vanilla's lift carries it a height H above where travel set it, at its base gravity
	 * and vanilla's drag, and the lift is the power for that height under the entity's gravity and the air drag of r.
	 * Above rate 1 a tick holds r vanilla ticks. If its climb from {@code startY} to {@code endY} carried the feet over
	 * the fluid's {@code surface}, vanilla came out within it, at the first of those ticks to end above the surface,
	 * taking the climb as even over them, and lifted there: the lift is then for what is left of H from that height. If
	 * the tick already rose past the top, the lift takes it back down to the top within the next tick, so that its fall
	 * starts from vanilla's height and does not dive deeper. Set r times vanilla's, the lift rose 1.7 times as high at 4
	 * times and 0.8 times as high at a quarter. Without gravity it is r times vanilla's. A NaN surface is no fluid under
	 * the feet.
	 */
	public static double liftPower(double vanillaPower, double gravity, double baseGravity, float rate, double startY,
			double endY, double surface) {
		if (rate == 1.0F || !(rate > 0.0F) || !(gravity > 0.0) || !(baseGravity > 0.0)) {
			return vanillaPower * rate;
		}
		double height = jumpHeight(vanillaPower, baseGravity, AIR_DRAG);
		if (rate > 1.0F && endY > surface && surface > startY) {
			double climb = (endY - startY) / rate;
			double out = Math.min(endY, startY + climb * Math.ceil((surface - startY) / climb));
			height += out - endY;
			if (height < 0.0) {
				return height;
			}
		}
		return powerForHeight(height, gravity, airDrag(rate));
	}

	/**
	 * A vanilla-unit vertical velocity in the air at rate r, given out at once rather than held: a fall r times as fast;
	 * a launch at the power that rises as high under the gravity of r and the air drag of r as it does in vanilla, as a
	 * jump's does. Taken r times, a launch's first tick alone would carry it what vanilla rises in r ticks with no
	 * gravity: twice as high at 20 times for a riptide, five times for a small one. Without gravity it is r times.
	 */
	public static double verticalToWorld(double vanilla, double vanillaGravity, float rate) {
		if (rate == 1.0F || !(rate > 0.0F)) {
			return vanilla;
		}
		if (!(vanilla > 0.0) || !(vanillaGravity > 0.0)) {
			return vanilla * rate;
		}
		double height = jumpHeight(vanilla, vanillaGravity, AIR_DRAG);
		return powerForHeight(height, vanillaGravity * rate * rate, airDrag(rate));
	}

	/**
	 * The vanilla-unit vertical velocity of {@link #verticalToWorld}'s. A being resting on the ground holds vanilla's
	 * rest, whatever its gravity of r left it with: r times that read back would sink a knock-up at 8 times.
	 */
	public static double verticalToVanilla(double world, double vanillaGravity, float rate, boolean onGround) {
		if (rate == 1.0F || !(rate > 0.0F)) {
			return world;
		}
		if (onGround && world < 0.0) {
			return -vanillaGravity * AIR_DRAG;
		}
		if (!(world > 0.0) || !(vanillaGravity > 0.0)) {
			return world / rate;
		}
		double height = jumpHeight(world, vanillaGravity * rate * rate, airDrag(rate));
		return powerForHeight(height, vanillaGravity, AIR_DRAG);
	}

	/** The share of its vertical velocity creative flight keeps each tick (Player.travel: d2 x 0.6). */
	public static final double FLIGHT_VERTICAL_DRAG = 0.6;

	/**
	 * A tick of creative flight's vertical motion at rate r, in vanilla units: each vanilla tick the flier adds its climb
	 * or descent input, moves by its velocity and keeps 0.6 of it. A part of a tick moves and keeps as a continuous share
	 * of one. Returns the height moved in the tick and the vanilla-unit velocity after it.
	 */
	public static double[] flightFilm(double velocity, double lift, float rate) {
		double moved = 0.0;
		double drag = FLIGHT_VERTICAL_DRAG;
		for (float elapsed = 0.0F; elapsed < rate;) {
			float part = Math.min(1.0F, rate - elapsed);
			if (part == 1.0F) {
				moved += velocity + lift;
				velocity = (velocity + lift) * drag;
			}
			else {
				double sum = pushFactor(drag, part);
				moved += velocity * sum + lift * (part - drag * sum) / (1.0 - drag);
				velocity = velocity * drag(drag, part) + lift * drag * sum;
			}
			elapsed += part;
		}
		return new double[] { moved, velocity };
	}

	/** LivingEntity.travel in the air at vanilla's drag: each tick the entity moves by its velocity, then it becomes (v - g) x 0.98. */
	public static double jumpHeight(double power, double gravity) {
		return jumpHeight(power, gravity, AIR_DRAG);
	}

	/** The least power whose jump reaches the height under this gravity and vanilla's drag. */
	public static double powerForHeight(double height, double gravity) {
		return powerForHeight(height, gravity, AIR_DRAG);
	}

	/** Each tick the entity moves by its velocity, then it becomes (v - g) x drag. */
	public static double jumpHeight(double power, double gravity, double drag) {
		double height = 0.0;
		double velocity = power;
		for (int tick = 0; tick < MAX_JUMP_TICKS && velocity > 0.0; tick++) {
			height += velocity;
			velocity = (velocity - gravity) * drag;
		}
		return height;
	}

	/** The least power whose jump reaches the height under this gravity and drag. */
	public static double powerForHeight(double height, double gravity, double drag) {
		if (!(height > 0.0)) {
			return 0.0;
		}
		// the first tick alone rises by the power, so the height itself reaches the height
		double low = 0.0;
		double high = height;
		for (int step = 0; step < 50; step++) {
			double middle = (low + high) / 2.0;
			if (jumpHeight(middle, gravity, drag) < height) {
				low = middle;
			}
			else {
				high = middle;
			}
		}
		return high;
	}
}
