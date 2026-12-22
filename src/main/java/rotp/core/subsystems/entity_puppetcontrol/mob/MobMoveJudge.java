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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The server's judgement of the steps the client of the one who steers a body reports. A step is taken as it is, or the
 * body stays where it was and that client is told where that is. Server thread.
 */
public final class MobMoveJudge {
	/** The longest step of its own on top of the way it was already making; a gallop with haste is about one block. */
	private static final double LONGEST_STEP_BLOCKS = 4.0D;
	private static final double LONGEST_SHOVED_STEP_BLOCKS = 10.0D;
	private static final int SHOVE_TICKS = 40;
	// as vanilla judges the steps of a ridden vehicle, but not blind to walking up through a ceiling
	private static final double TOUCH_SLACK_BLOCKS = 0.0625D;
	private static final double SIDEWAYS_SLACK_BLOCKS = 0.25D;
	private static final double UPRIGHT_SLACK_BLOCKS = 0.5D;
	private static final double RANGE_SLACK_BLOCKS = 0.5D;
	private static final double CARRIED_SLACK_BLOCKS = 0.05D;
	/** Found further than this from where the last step left it, the server has put the body somewhere else. */
	private static final double PUT_ELSEWHERE_BLOCKS = 1.0D;

	private final SteeredMob steered;
	private int shovedTicks;
	private int lastBodyId;
	private Vec3 lastPlace;
	private boolean clientKnowsPlace = true;

	MobMoveJudge(SteeredMob steered) {
		this.steered = steered;
		Mob body = steered.movingBody();
		this.lastBodyId = body.getId();
		this.lastPlace = body.position();
	}

	void tick() {
		if (shovedTicks > 0) {
			shovedTicks--;
		}
	}

	/** Somebody pushed the body: for a while its steps may be as long as a hard blow makes them. */
	public void expectShovedSteps() {
		shovedTicks = SHOVE_TICKS;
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
		if (!clientKnowsPlace || lastBodyId != body.getId() || putElsewhere
				|| !mayMake(mob, body, step.position().subtract(body.position())) || !take(body, step)) {
			clientKnowsPlace = true;
			lastBodyId = body.getId();
			tellPlace(player, body);
		}
		lastPlace = body.position();
	}

	private boolean mayMake(Mob mob, Mob body, Vec3 way) {
		return !steered.isGrabbed() && (steered.canAct() && !MobAiPause.isPaused(mob) || onlyCarriesOn(body, way));
	}

	// what cannot act still falls, slides and is knocked about
	private static boolean onlyCarriesOn(Mob body, Vec3 way) {
		Vec3 motion = body.getDeltaMovement();
		return way.horizontalDistance() <= motion.horizontalDistance() + CARRIED_SLACK_BLOCKS
				&& way.y <= Math.max(motion.y, 0.0D) + CARRIED_SLACK_BLOCKS;
	}

	private boolean take(Mob body, ClMobControlMovementPacket step) {
		ServerLevel level = (ServerLevel) body.level();
		Vec3 from = body.position();
		Vec3 to = step.position();
		Vec3 way = to.subtract(from);
		if (isTooFast(way.lengthSqr(), body.getDeltaMovement().lengthSqr(), shovedTicks > 0)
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

	/** Both in blocks squared a tick; what already carried the body does not count against its step. */
	public static boolean isTooFast(double waySq, double motionSq, boolean shoved) {
		double longest = shoved ? LONGEST_SHOVED_STEP_BLOCKS : LONGEST_STEP_BLOCKS;
		return waySq - motionSq > longest * longest;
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
