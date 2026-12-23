package rotp.core.subsystems.playersteering;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering.Aim;
import rotp.core.api.control.PlayerSteering.Wish;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.playersteering.HarmfulSteps.Gait;

import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * How the side that moves a player's body does what the mind in it wants: the player's own client, or what stands in for it
 * in a GameTest. So nothing of a client is used here. A body that glides on wings is left to its player.
 */
public final class SteeredSteps {
	/** The turn slows down over so many ticks before the aim, so that wishes that come once a tick do not make it jerk. */
	private static final float EASE_TICKS = 1.0F;
	/** What {@link Entity#turn} multiplies by. */
	private static final double DEGREES_PER_TURN_UNIT = 0.15D;
	private static final float RUNNING_FORWARD = 0.8F;
	private static final int RUNNING_FOOD = 6;

	private SteeredSteps() {}

	/**
	 * What a body does with its legs in one tick.
	 *
	 * @param forward 1 forward to -1 back, seen from where it looks
	 * @param left    1 left to -1 right
	 */
	public record Walk(float forward, float left, boolean jump, boolean sneak, boolean sprint) {}

	/**
	 * Turns the body's view toward the aim for a part of a tick, by the wish's share.
	 *
	 * @param ticks       how much time has passed since the last turn
	 * @param partialTick how far between two ticks the level is seen
	 */
	public static void turn(Player body, Wish wish, float ticks, float partialTick) {
		if (wish.lookShare() == 0.0F || ticks <= 0.0F || body.isFallFlying() || ModStatusEffects.isStunned(body)) {
			return;
		}
		Aim aim = aimNow(body, wish.aim(), partialTick);
		float yaw = Mth.wrapDegrees(aim.yawDegrees() - body.getYRot());
		float pitch = aim.pitchDegrees() - body.getXRot();
		float way = Mth.sqrt(yaw * yaw + pitch * pitch);
		if (way == 0.0F) {
			return;
		}
		float eased = way * (1.0F - (float) Math.exp(-ticks / EASE_TICKS));
		float share = Math.min(eased, wish.maxTurnDegreesPerTick() * ticks) * wish.lookShare() / way;
		body.turn(yaw * share / DEGREES_PER_TURN_UNIT, pitch * share / DEGREES_PER_TURN_UNIT);
	}

	/**
	 * What the body does this tick instead of what its player wants alone. A harmful step ({@link HarmfulSteps}) is left out;
	 * one that is only bent is taken as its player makes it.
	 *
	 * @param own what its player's keys give, as strong as they count now (sneaking and the like)
	 */
	public static Walk walk(Player body, Wish wish, boolean avoidsWater, Walk own) {
		float share = wish.walkShare();
		if (share == 0.0F || body.isFallFlying()) {
			return own;
		}
		Aim aim = aimNow(body, wish.aim(), 1.0F);
		float ahead = wish.forward();
		if (ahead > 0.0F && hasArrived(body, wish)) {
			ahead = 0.0F;
		}
		float turned = (aim.yawDegrees() - body.getYRot()) * Mth.DEG_TO_RAD;
		float forward = wish.left() * Mth.sin(turned) + ahead * Mth.cos(turned);
		float left = wish.left() * Mth.cos(turned) - ahead * Mth.sin(turned);
		return share == 1.0F ? alone(body, wish, avoidsWater, forward, left) : bent(body, avoidsWater, own, share, forward, left);
	}

	private static Walk alone(Player body, Wish wish, boolean avoidsWater, float forward, float left) {
		Vec3 way = wayOf(body, forward, left);
		if (HarmfulSteps.isHarmful(body, way, Gait.STEP, avoidsWater)) {
			return new Walk(0.0F, 0.0F, false, wish.sneak(), false);
		}
		// jump and sneak together are the key of the body's own leap
		boolean sneak = wish.sneak() && !wish.jump();
		boolean sprint = wish.sprint() && !sneak && forward >= RUNNING_FORWARD && canRun(body);
		// with its sprint key locked down the body runs on while its guide only walks
		Gait leap = sprint || body.isSprinting() ? Gait.RUNNING_JUMP : Gait.JUMP;
		// in mid-air the key would open the body's wings
		boolean jump = wish.jump() && (body.isInWater() || body.isInLava() || body.onClimbable() || body.onGround()
				&& !HarmfulSteps.isHarmful(body, way, leap, avoidsWater));
		float slowed = body.isCrouching() || body.isVisuallyCrawling() ? (float) body.getAttributeValue(Attributes.SNEAKING_SPEED) : 1.0F;
		return new Walk(forward * slowed, left * slowed, jump, sneak, sprint);
	}

	private static Walk bent(Player body, boolean avoidsWater, Walk own, float share, float forward, float left) {
		float strength = share * Math.min(1.0F, Mth.sqrt(own.forward * own.forward + own.left * own.left));
		if (strength == 0.0F) {
			return own;
		}
		Walk bent = new Walk(own.forward * (1.0F - share) + forward * strength, own.left * (1.0F - share) + left * strength,
				own.jump, own.sneak, own.sprint);
		Gait gait = !own.jump ? Gait.STEP : own.sprint ? Gait.RUNNING_JUMP : Gait.JUMP;
		return HarmfulSteps.isHarmful(body, wayOf(body, bent.forward, bent.left), gait, avoidsWater) ? own : bent;
	}

	private static boolean canRun(Player body) {
		return (body.getFoodData().getFoodLevel() > RUNNING_FOOD || body.mayFly()) && !body.isUsingItem()
				&& !body.hasEffect(MobEffects.BLINDNESS);
	}

	/** The way of these steps over the ground, as {@code Entity.getInputVector} makes it. */
	private static Vec3 wayOf(Player body, float forward, float left) {
		float yaw = body.getYRot() * Mth.DEG_TO_RAD;
		return new Vec3(left * Mth.cos(yaw) - forward * Mth.sin(yaw), 0.0D, forward * Mth.cos(yaw) + left * Mth.sin(yaw));
	}

	private static boolean hasArrived(Player body, Wish wish) {
		Entity being = beingOf(body, wish.aim());
		if (being == null) {
			return false;
		}
		AABB here = body.getBoundingBox();
		AABB there = being.getBoundingBox();
		double x = Math.max(0.0D, Math.max(there.minX - here.maxX, here.minX - there.maxX));
		double z = Math.max(0.0D, Math.max(there.minZ - here.maxZ, here.minZ - there.maxZ));
		return Mth.length(x, z) <= wish.stopAtBlocks();
	}

	/** The aim's angles as they are now, where the aimed being is known here. */
	private static Aim aimNow(Player body, Aim aim, float partialTick) {
		Entity being = beingOf(body, aim);
		return being != null ? Aim.at(body, being, aim.heightShare(), partialTick) : aim;
	}

	@Nullable
	private static Entity beingOf(Player body, Aim aim) {
		return aim.beingId().isPresent() ? body.level().getEntity(aim.beingId().getAsInt()) : null;
	}
}
