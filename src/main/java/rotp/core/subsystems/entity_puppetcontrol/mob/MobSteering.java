package rotp.core.subsystems.entity_puppetcontrol.mob;

import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob.Gait;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidType;

/**
 * How the legs, wings and fins of a steered creature answer the keys of the one inside it: in place of its whole AI step,
 * on the side that simulates the body ({@link SteeredMob#drive}). It only gives the inputs or the motion; the creature's
 * own travel makes the step, so blocks, ladders, ice and currents stay what they are to it.
 */
public final class MobSteering {

	/** What the one inside wants: forward and left from -1 to 1, the others held or not. */
	public record Keys(float forward, float left, boolean jump, boolean sneak, boolean sprint) {
		public static final Keys NONE = new Keys(0.0F, 0.0F, false, false, false);
	}

	private static final double SPRINT_SHARE = 1.3D;
	// a walking player is pushed by 0.1 a tick on plain ground
	private static final double WALK_PUSH_SHARE = 0.25D;
	private static final double LEAST_WALK_PUSH = 0.04D;
	private static final double MOST_WALK_PUSH = 0.1D;
	/** What a player's own jump and sneak keys do in a liquid, each tick. */
	private static final double LIQUID_RISE_PER_TICK = 0.04D;
	private static final double SHORE_HOP_PER_TICK = 0.3D;
	private static final double GROUND_PRESS_PER_TICK = 0.08D;
	private static final double HIGH_HOP_PER_TICK = 0.5D;
	private static final int SLIME_REST_TICKS = 6;
	private static final int RABBIT_REST_TICKS = 2;

	private MobSteering() {}

	static void step(SteeredMob steered, Mob body, Keys keys) {
		steered.holdLook(body);
		body.setSpeed(0.0F);
		body.setXxa(0.0F);
		body.setYya(0.0F);
		body.setZza(0.0F);
		body.setJumping(false);
		// in a cart or a boat it only looks
		if (body.isPassenger()) {
			return;
		}
		Gait gait = steered.gaitOf(body);
		if (gait == Gait.FLIES) {
			fly(steered, body, keys);
		}
		else if (gait == Gait.SWIMS && body.isInWater()) {
			swim(steered, body, keys);
		}
		else if (gait == Gait.HOPS && !isAfloat(body)) {
			hop(steered, body, keys);
		}
		else {
			walk(steered, body, keys);
		}
	}

	private static void walk(SteeredMob steered, Mob body, Keys keys) {
		boolean horse = body instanceof AbstractHorse;
		sprint(body, keys.sprint() && !horse);
		// a horse at full speed runs as under a rider
		double push = horse && keys.sprint() ? body.getAttributeValue(Attributes.MOVEMENT_SPEED)
				: scaled(body.getAttribute(Attributes.MOVEMENT_SPEED), WALK_PUSH_SHARE, LEAST_WALK_PUSH, MOST_WALK_PUSH);
		push(steered, body, keys, (float) push);
		if (isAfloat(body)) {
			double rise = (keys.jump() ? LIQUID_RISE_PER_TICK : 0.0D) - (keys.sneak() ? LIQUID_RISE_PER_TICK : 0.0D);
			if (rise != 0.0D) {
				body.setDeltaMovement(body.getDeltaMovement().add(0.0D, rise, 0.0D));
			}
		}
		else {
			body.setJumping(keys.jump());
		}
		if (body instanceof Spider spider) {
			spider.setClimbing(spider.horizontalCollision);
		}
		else if (body instanceof Squid && !body.isInWater()) {
			// out of the water only its server side knows how to fall
			Vec3 motion = body.getDeltaMovement();
			body.setDeltaMovement(0.0D, (motion.y - body.getGravity()) * 0.98D, 0.0D);
		}
	}

	// travel turns the inputs by the body's yaw, so a direction in the world is taken apart by it
	private static void push(SteeredMob steered, Mob body, Keys keys, float push) {
		Vec3 wish = steered.withinRange(body, flatWish(steered.yRot(), keys));
		steered.stopAtRange(body);
		Vec3 forward = forward(steered.yRot());
		Vec3 left = left(steered.yRot());
		body.setSpeed(push);
		body.setZza((float) wish.dot(forward));
		body.setXxa((float) wish.dot(left));
	}

	private static void fly(SteeredMob steered, Mob body, Keys keys) {
		Vec3 wish = steered.withinRange(body, lookWish(steered, keys));
		boolean stands = body.onGround() && wish.y <= 0.0D;
		steered.setFloating(body, !stands);
		AttributeInstance pace = body.getAttribute(Attributes.FLYING_SPEED);
		if (pace == null) {
			pace = body.getAttribute(Attributes.MOVEMENT_SPEED);
		}
		double cruise = scaled(pace, 0.5D, 0.2D, 0.4D) * (keys.sprint() ? SPRINT_SHARE : 1.0D);
		if (stands || body.isInWater()) {
			cruise *= 0.5D;
		}
		Vec3 way = steered.glide(body, stands ? wish.multiply(1.0D, 0.0D, 1.0D) : wish, cruise);
		body.setDeltaMovement(stands ? new Vec3(way.x, -GROUND_PRESS_PER_TICK, way.z) : way);
	}

	private static void swim(SteeredMob steered, Mob body, Keys keys) {
		Vec3 wish = steered.withinRange(body, lookWish(steered, keys));
		double cruise = scaled(body.getAttribute(Attributes.MOVEMENT_SPEED), 0.25D, 0.15D, 0.3D)
				* (keys.sprint() ? SPRINT_SHARE : 1.0D);
		Vec3 way = steered.glide(body, wish, cruise);
		if (body.horizontalCollision && wish.horizontalDistanceSqr() > 0.0D
				&& body.isFree(way.x, way.y + 0.6D, way.z)) {
			way = new Vec3(way.x, SHORE_HOP_PER_TICK, way.z);
		}
		body.setDeltaMovement(way);
	}

	private static void hop(SteeredMob steered, Mob body, Keys keys) {
		Vec3 wish = steered.withinRange(body, flatWish(steered.yRot(), keys));
		if (!body.onGround()) {
			push(steered, body, keys, 0.0F);
			return;
		}
		if (!steered.restsBetweenHops() && (keys.jump() || wish.lengthSqr() > 1.0E-4D)) {
			double launch = scaled(body.getAttribute(Attributes.MOVEMENT_SPEED), 0.8D, 0.2D, 0.45D)
					* (keys.sprint() ? SPRINT_SHARE : 1.0D);
			steered.restBetweenHops(body instanceof Rabbit ? RABBIT_REST_TICKS : SLIME_REST_TICKS);
			body.setDeltaMovement(wish.x * launch, body.getDeltaMovement().y, wish.z * launch);
			body.jumpFromGround();
			Vec3 motion = body.getDeltaMovement();
			if (keys.jump() && motion.y < HIGH_HOP_PER_TICK) {
				body.setDeltaMovement(motion.x, HIGH_HOP_PER_TICK, motion.z);
			}
			// the ground would brake the leap in its first tick
			body.setOnGround(false);
		}
	}

	private static void sprint(Mob body, boolean sprints) {
		if (body.isSprinting() != sprints) {
			body.setSprinting(sprints);
		}
	}

	/** Where vanilla would let it swim up instead of jumping. */
	private static boolean isAfloat(Mob body) {
		FluidType fluid = body.getMaxHeightFluidType();
		double depth = fluid.isAir() ? 0.0D : body.getFluidTypeHeight(fluid);
		return depth > 0.0D && (!body.onGround() || depth > body.getFluidJumpThreshold());
	}

	// a share of what its species has, held to what a player can steer; haste, slowness and the like count in full
	private static double scaled(AttributeInstance pace, double share, double least, double most) {
		double base = pace.getBaseValue();
		return base > 0.0D ? Mth.clamp(share * base, least, most) * pace.getValue() / base : pace.getValue() * share;
	}

	private static Vec3 forward(float yRotDegrees) {
		return Vec3.directionFromRotation(0.0F, yRotDegrees);
	}

	private static Vec3 left(float yRotDegrees) {
		return Vec3.directionFromRotation(0.0F, yRotDegrees - 90.0F);
	}

	private static Vec3 flatWish(float yRotDegrees, Keys keys) {
		return limited(forward(yRotDegrees).scale(keys.forward()).add(left(yRotDegrees).scale(keys.left())));
	}

	/** Forward is where it looks; jump and sneak are up and down. */
	private static Vec3 lookWish(SteeredMob steered, Keys keys) {
		double rise = (keys.jump() ? 1.0D : 0.0D) - (keys.sneak() ? 1.0D : 0.0D);
		return limited(Vec3.directionFromRotation(steered.xRot(), steered.yRot()).scale(keys.forward())
				.add(left(steered.yRot()).scale(keys.left())).add(0.0D, rise, 0.0D));
	}

	private static Vec3 limited(Vec3 wish) {
		return wish.lengthSqr() > 1.0D ? wish.normalize() : wish;
	}
}
