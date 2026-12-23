package rotp.core.subsystems.entity_puppetcontrol.mob;

import rotp.core.api.entity.MobAiPause;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.EntityFallDamageInvoker;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.SlimeInvoker;
import rotp.core.network.s2c.TrDirectEntityPosPacket;
import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;
import rotp.core.subsystems.entity_puppetcontrol.client.mob.ClMobControlMovementPacket;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob.Gait;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The server's judgement of the steps the client of the one who steers a body reports. A step is taken as it is, or the
 * body stays where it was and that client is told where that is. Server thread.
 */
public final class MobMoveJudge {
	/** A gallop with haste is about one block a step, and nothing falls faster than four. */
	private static final double LONGEST_STEP_BLOCKS = 4.0D;
	private static final double LONGEST_SHOVED_STEP_BLOCKS = 10.0D;
	/** All steps of one tick together, also when several come late: as far as vanilla lets a ridden vehicle go in one. */
	private static final double LONGEST_WAY_PER_TICK_BLOCKS = 10.0D;
	private static final int SHOVE_TICKS = 40;
	// as vanilla judges the steps of a ridden vehicle, but not blind to walking up through a ceiling
	private static final double TOUCH_SLACK_BLOCKS = 0.0625D;
	private static final double SIDEWAYS_SLACK_BLOCKS = 0.25D;
	private static final double UPRIGHT_SLACK_BLOCKS = 0.5D;
	private static final double RANGE_SLACK_BLOCKS = 0.5D;
	private static final double CARRIED_SLACK_BLOCKS = 0.05D;
	/** So many steps of a body that cannot act may come late at once, as many as vanilla allows a player. */
	private static final int MOST_LATE_STEPS = 5;
	// what the air leaves a body of its way from one step to the next; ground, ice and water leave it less
	private static final double SLIDE_KEPT_PER_STEP = 0.91D;
	private static final double RISE_KEPT_PER_STEP = 0.98D;
	// how vanilla sees that a player hovers, and for how long it lets them
	private static final double HOVERS_ABOVE_BLOCKS_PER_TICK = -0.03125D;
	private static final double GROUND_WITHIN_BLOCKS = 0.55D;
	private static final double LONGEST_HOVER_TICKS = 80.0D;
	private static final double PLAYER_GRAVITY = 0.08D;
	private static final double WEIGHTLESS_GRAVITY = 1.0E-5D;
	/** Found further than this from where the last step left it, the server has put the body somewhere else. */
	private static final double PUT_ELSEWHERE_BLOCKS = 1.0D;

	private final SteeredMob steered;
	private int shovedTicks;
	private int lastBodyId;
	private Vec3 lastPlace;
	/** Where the last tick found the body, or where the server put it since then. */
	private Vec3 tickPlace;
	private boolean clientKnowsPlace = true;
	// how fast a body that cannot act still slides and rises: by itself it only gets slower
	private double carriedSlideBlocks;
	private double carriedRiseBlocks;
	private int carriedStepsLeft = MOST_LATE_STEPS;
	private int hoverTicks;

	MobMoveJudge(SteeredMob steered) {
		this.steered = steered;
		Mob body = steered.movingBody();
		this.lastBodyId = body.getId();
		this.lastPlace = body.position();
		this.tickPlace = lastPlace;
	}

	void tick() {
		Mob body = steered.movingBody();
		if (shovedTicks > 0) {
			shovedTicks--;
		}
		hoverTicks = hovers(body) ? hoverTicks + 1 : 0;
		tickPlace = body.position();
		carriedStepsLeft = Math.min(carriedStepsLeft + 1, MOST_LATE_STEPS);
		if (mayAct()) {
			carry(body.getDeltaMovement());
		}
	}

	/** Somebody pushed the body: for a while its steps may be as long as a hard blow makes them. */
	public void expectShovedSteps() {
		shovedTicks = SHOVE_TICKS;
		carry(steered.movingBody().getDeltaMovement());
	}

	private void carry(Vec3 motionPerTick) {
		carriedSlideBlocks = motionPerTick.horizontalDistance();
		carriedRiseBlocks = Math.max(motionPerTick.y, 0.0D);
	}

	/** Whether the body hangs in the air for longer than vanilla lets a player: its client keeps it from falling. */
	boolean hoversTooLong() {
		double gravity = steered.movingBody().getGravity();
		return gravity >= WEIGHTLESS_GRAVITY && hoverTicks > LONGEST_HOVER_TICKS * Math.max(PLAYER_GRAVITY / gravity, 1.0D);
	}

	/**
	 * As vanilla sees it in a player, but in every tick, also while its client says nothing: it did not sink since the last
	 * one, and there is nothing to stand on, to climb or to swim in.
	 */
	private boolean hovers(Mob body) {
		if (body.getY() - tickPlace.y < HOVERS_ABOVE_BLOCKS_PER_TICK || steered.gaitOf(body) == Gait.FLIES || isHeldUp(body)) {
			return false;
		}
		AABB around = body.getBoundingBox().inflate(TOUCH_SLACK_BLOCKS).expandTowards(0.0D, -GROUND_WITHIN_BLOCKS, 0.0D);
		return body.level().getBlockStates(around).allMatch(BlockState::isAir)
				&& body.level().getEntityCollisions(body, around).isEmpty();
	}

	/** Something else than its guide holds it up, or this server lets everybody hang there. */
	private boolean isHeldUp(Mob body) {
		return shovedTicks > 0 || !steered.isFree() || body.isPassenger() || body.hasEffect(MobEffects.LEVITATION)
				|| ((ServerLevel) body.level()).getServer().isFlightAllowed();
	}

	public void judge(ServerPlayer player, ClMobControlMovementPacket step) {
		Mob mob = steered.mob();
		if (!mob.isAlive() || mob.level() != player.level()) {
			return;
		}
		if (steered.isStoppedInTime()) {
			tellPlace(player, steered.movingBody());
			return;
		}
		if (!step.keys().equals(SteeringKeys.NONE)) {
			player.resetLastActionTime();
		}
		steered.lookTo(step.yRot(), step.xRot());
		steered.report(step.keys());
		Mob body = steered.movingBody();
		steered.holdLook(body);
		if (body.isPassenger()) {
			clientKnowsPlace = false;
			return;
		}
		// sent before the client learned that it got on or off something
		if (step.bodyId() != body.getId()) {
			return;
		}
		boolean putElsewhere = body.position().distanceToSqr(lastPlace) > PUT_ELSEWHERE_BLOCKS * PUT_ELSEWHERE_BLOCKS;
		Vec3 way = step.position().subtract(body.position());
		if (!clientKnowsPlace || lastBodyId != body.getId() || putElsewhere) {
			clientKnowsPlace = true;
			lastBodyId = body.getId();
			// only here: after a refused step the way of this tick goes on from where it began
			tickPlace = body.position();
			tellPlace(player, body);
		}
		else if (steered.isGrabbed() || !mayAct() && !isCarried(way) || !take(body, step)) {
			tellPlace(player, body);
		}
		else if (!mayAct()) {
			carriedStepsLeft--;
			carriedSlideBlocks = Math.min(carriedSlideBlocks * SLIDE_KEPT_PER_STEP, way.horizontalDistance());
			carriedRiseBlocks = Math.min(carriedRiseBlocks * RISE_KEPT_PER_STEP, Math.max(way.y, 0.0D));
		}
		lastPlace = body.position();
	}

	private boolean mayAct() {
		return steered.canAct() && !MobAiPause.isPaused(steered.mob());
	}

	// what cannot act still falls, slides and is knocked about
	private boolean isCarried(Vec3 way) {
		return carriedStepsLeft > 0 && way.horizontalDistance() <= carriedSlideBlocks + CARRIED_SLACK_BLOCKS
				&& way.y <= carriedRiseBlocks + CARRIED_SLACK_BLOCKS;
	}

	private boolean take(Mob body, ClMobControlMovementPacket step) {
		ServerLevel level = (ServerLevel) body.level();
		Vec3 from = body.position();
		Vec3 to = step.position();
		Vec3 way = to.subtract(from);
		if (isTooFast(way.lengthSqr(), to.distanceToSqr(tickPlace), shovedTicks > 0)
				|| !level.isPositionEntityTicking(BlockPos.containing(to)) || leadsOutOfRange(from, to)) {
			return false;
		}
		boolean stoodOnGround = body.onGround();
		float fellBlocks = body.fallDistance;
		boolean caught = false;
		if (body.noPhysics || body instanceof Vex) {
			body.absMoveTo(to.x, to.y, to.z);
		}
		else {
			boolean stoodFree = level.noCollision(body, body.getBoundingBox().deflate(TOUCH_SLACK_BLOCKS));
			// move() counts and lands a fall by itself, and the landing below does it again
			body.fallDistance = 0.0F;
			body.move(MoverType.PLAYER, way);
			caught = way.y < 0.0D && !body.onGround() && body.fallDistance == 0.0F;
			boolean blocked = missed(to.subtract(body.position()));
			body.absMoveTo(to.x, to.y, to.z);
			if (stoodFree && (blocked || !level.noCollision(body, body.getBoundingBox().deflate(TOUCH_SLACK_BLOCKS)))) {
				body.absMoveTo(from.x, from.y, from.z);
				body.setOnGround(stoodOnGround);
				body.fallDistance = fellBlocks;
				return false;
			}
		}
		if (stoodOnGround && !step.onGround() && way.y > 0.0D) {
			takeOff(body);
		}
		body.setOnGroundWithMovement(step.onGround(), way);
		// a cobweb or honey caught it on the way, or it has wings
		body.fallDistance = caught || steered.gaitOf(body) == Gait.FLIES ? 0.0F : fellBlocks;
		land(body, way, step.onGround());
		body.setDeltaMovement(way);
		if (way.y > 0.0D || body.onClimbable()) {
			body.resetFallDistance();
		}
		return true;
	}

	/**
	 * What carries the body already gives it no longer steps: each one taken would allow a longer one after it.
	 *
	 * @param stepSq    the step, in blocks squared
	 * @param tickWaySq from where the tick found the body to the end of this step, in blocks squared
	 */
	public static boolean isTooFast(double stepSq, double tickWaySq, boolean shoved) {
		double longest = shoved ? LONGEST_SHOVED_STEP_BLOCKS : LONGEST_STEP_BLOCKS;
		return stepSq > longest * longest || tickWaySq > LONGEST_WAY_PER_TICK_BLOCKS * LONGEST_WAY_PER_TICK_BLOCKS;
	}

	private static boolean missed(Vec3 gap) {
		double upright = Math.abs(gap.y) > UPRIGHT_SLACK_BLOCKS ? gap.y : 0.0D;
		return gap.x * gap.x + upright * upright + gap.z * gap.z > SIDEWAYS_SLACK_BLOCKS * SIDEWAYS_SLACK_BLOCKS;
	}

	// back towards the guide is always allowed, and so is a fall: it ends the hold when it goes too deep
	private boolean leadsOutOfRange(Vec3 from, Vec3 to) {
		Vec3 guide = steered.guide().position();
		double range = steered.rangeBlocks() + RANGE_SLACK_BLOCKS;
		return to.distanceToSqr(guide) > range * range && to.distanceToSqr(guide) > from.distanceToSqr(guide)
				&& (to.y >= from.y || to.subtract(guide).horizontalDistanceSqr() > from.subtract(guide).horizontalDistanceSqr());
	}

	private static void takeOff(Mob body) {
		body.jumpFromGround();
		if (body instanceof Slime slime) {
			SlimeInvoker voice = (SlimeInvoker) slime;
			slime.playSound(voice.callGetJumpSound(), voice.callGetSoundVolume(), voice.callGetSoundPitch());
		}
	}

	private static void land(Entity body, Vec3 way, boolean onGround) {
		if (!body.touchingUnloadedChunk()) {
			EntityFallDamageInvoker falling = (EntityFallDamageInvoker) body;
			falling.invokeCheckSupportingBlock(onGround, way);
			BlockPos below = body.getOnPosLegacy();
			BlockState ground = body.level().getBlockState(below);
			falling.invokeCheckFallDamage(way.y, onGround, ground, below);
		}
	}

	private static void tellPlace(ServerPlayer player, Mob body) {
		PacketDistributor.sendToPlayer(player, new TrDirectEntityPosPacket(body.getId(), body.position()));
	}
}
