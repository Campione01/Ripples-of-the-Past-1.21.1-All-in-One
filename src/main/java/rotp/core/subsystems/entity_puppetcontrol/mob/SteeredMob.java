package rotp.core.subsystems.entity_puppetcontrol.mob;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureTraits;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.init.ModStatusEffects;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.BoatInvoker;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.FoxInvoker;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.MobInvoker;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobSteering.Keys;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * A creature while somebody holds its reins ({@link EntityComponentController} keeps this, for {@link
 * EntityComponentController#TYPE_MOB}), on both sides and never saved. Its own will is silent on the server. The body is
 * simulated where it is given the keys ({@link #drive}): on the client of the one who steers it, whose steps the server
 * judges ({@link MobMoveJudge}).
 */
public final class SteeredMob {

	enum Gait { WALKS, HOPS, SWIMS, FLIES }

	/** From here on the one who steers it no longer sees the body, whatever the range. */
	private static final double UNSEEN_EDGE_BLOCKS = 8.0D;
	private static final double LEAST_RANGE_BLOCKS = 16.0D;
	private static final double RANGE_BRAKE_BLOCKS = 1.0D;
	/** The slowing of a witch who drinks by herself (Witch.aiStep). */
	private static final ResourceLocation WITCH_DRINKS_ID = ResourceLocation.withDefaultNamespace("drinking");

	private final Mob mob;
	private final LivingEntity guide;
	private float yRot;
	private float xRot;

	// where the body is simulated
	@Nullable private Keys drivingKeys;
	private double sightBlocks = Double.MAX_VALUE;
	@Nullable private Mob lastBody;
	private Gait lastGait = Gait.WALKS;
	private boolean lastBodyFloatedBefore;
	private int lastGlideTick = Integer.MIN_VALUE;
	private Vec3 lastGlideFrom = Vec3.ZERO;
	private Vec3 lastGlide = Vec3.ZERO;
	@Nullable private Vec3 shove;
	private int hopRestTicks;

	/** What the client of the one who steers it holds; the server's copy. */
	private Keys reportedKeys = Keys.NONE;
	private final MobMoveJudge judge;
	private final MobCrosshair crosshair;
	@Nullable private final MobButtons buttons;
	@Nullable private final ShownEffects shownEffects;
	private Runnable strikeSign = () -> {};

	public SteeredMob(Mob mob, LivingEntity guide) {
		this.mob = mob;
		this.guide = guide;
		this.judge = new MobMoveJudge(this);
		this.crosshair = new MobCrosshair(this);
		this.buttons = mob.level().isClientSide() ? null : new MobButtons(this);
		this.shownEffects = guide instanceof ServerPlayer player ? new ShownEffects(mob, player) : null;
	}

	/** The steering of this body, or of the creature on its back that guides it; null for any other body. */
	@Nullable
	public static SteeredMob of(Entity body) {
		EntityComponentController reins = EntityComponentController.getCurrentController(body);
		SteeredMob steered = reins != null ? reins.getSteeredMob() : null;
		if (steered == null && body instanceof Mob && body.isVehicle()) {
			LivingEntity rider = body.getControllingPassenger();
			reins = rider != null ? EntityComponentController.getCurrentController(rider) : null;
			steered = reins != null ? reins.getSteeredMob() : null;
		}
		return steered;
	}

	/** Whether the server has to leave this body where the judge puts it. */
	public static boolean isMovedByItsGuide(Entity body) {
		if (body.level().isClientSide()) {
			return false;
		}
		SteeredMob steered = of(body);
		return steered != null && steered.drivingKeys == null;
	}

	public Mob mob() {
		return mob;
	}

	/** Who holds the reins: the user, never their Stand. */
	public LivingEntity guide() {
		return guide;
	}

	/** The body that makes the steps: the creature, or the mount it guides. */
	public Mob movingBody() {
		return mob.getControlledVehicle() instanceof Mob mount ? mount : mob;
	}

	public float yRot() {
		return yRot;
	}

	public float xRot() {
		return xRot;
	}

	MobCrosshair crosshair() {
		return crosshair;
	}

	/** What its guide makes it do besides its steps; null on a client. */
	@Nullable
	public MobButtons buttons() {
		return buttons;
	}

	/** @param sign shown with every blow of the body from now on, by the power that steers it; server */
	public void whenItStrikes(Runnable sign) {
		strikeSign = sign;
	}

	void showItStruck() {
		strikeSign.run();
	}

	/** Tells its guide above the hotbar why the body does not do what they want. */
	void tellGuide(String textKey) {
		if (guide instanceof ServerPlayer player) {
			player.displayClientMessage(Component.translatable("jojo.message.steered_mob." + textKey), true);
		}
	}

	<T extends Goal> List<T> goalsOf(Class<T> kind) {
		return mob.goalSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal)
				.filter(kind::isInstance).map(kind::cast).toList();
	}

	// ---- lifecycle, called by EntityComponentController

	public void begin() {
		lookTo(mob.getYRot(), mob.getXRot());
		if (mob.level() instanceof ServerLevel level) {
			silenceOwnWill(level);
			getUp();
		}
	}

	public void end() {
		if (lastBody != null) {
			setFloating(lastBody, lastBodyFloatedBefore);
			lastBody.setSprinting(false);
		}
		if (shownEffects != null) {
			shownEffects.end();
		}
		if (buttons != null) {
			buttons.end();
			mob.stopUsingItem();
			mob.setAggressive(false);
			mob.setSprinting(false);
			MobAiPause.holdStill(mob);
		}
	}

	/** Every tick of the body, also while it may not act. */
	public void tick() {
		if (buttons != null) {
			getUp();
			judge.tick();
			buttons.tick();
		}
		if (shownEffects != null) {
			shownEffects.tick();
		}
	}

	/** This player's client begins to see the body, perhaps again; server. */
	public void onSeenBy(ServerPlayer player) {
		if (shownEffects != null && player == guide) {
			shownEffects.forget();
		}
	}

	private void silenceOwnWill(ServerLevel level) {
		stopGoals(mob.goalSelector);
		stopGoals(mob.targetSelector);
		mob.getNavigation().stop();
		stopBrain(mob.getBrain(), level, mob);
		mob.setTarget(null);
		mob.stopUsingItem();
		mob.setAggressive(false);
		if (mob instanceof Witch witch && witch.isDrinkingPotion()) {
			leaveDrink(witch);
		}
		MobAiPause.holdStill(mob);
	}

	private static void leaveDrink(Witch witch) {
		witch.setUsingItem(false);
		witch.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		AttributeInstance pace = witch.getAttribute(Attributes.MOVEMENT_SPEED);
		if (pace != null) {
			pace.removeModifier(WITCH_DRINKS_ID);
		}
	}

	private static void stopGoals(GoalSelector selector) {
		selector.getAvailableGoals().stream().filter(WrappedGoal::isRunning).forEach(WrappedGoal::stop);
	}

	@SuppressWarnings("unchecked")
	static <E extends LivingEntity> void stopBrain(Brain<?> brain, ServerLevel level, E owner) {
		((Brain<E>) brain).stopAll(level, owner);
	}

	/** A body that sat, slept, grazed or played dead stands up under the one inside it. */
	private void getUp() {
		if (mob.isSleeping()) {
			mob.stopSleeping();
		}
		switch (mob) {
			case Fox fox -> {
				if (fox.isSleeping() || fox.isSitting() || fox.isCrouching() || fox.isFaceplanted() || fox.isPouncing()) {
					((FoxInvoker) fox).callClearStates();
					fox.setIsPouncing(false);
				}
			}
			case Panda panda -> {
				if (panda.isSitting()) panda.sit(false);
				if (panda.isOnBack()) panda.setOnBack(false);
				if (panda.isEating()) panda.eat(false);
				if (panda.isRolling()) panda.roll(false);
			}
			case Camel camel -> {
				if (camel.isCamelSitting()) camel.standUp();
			}
			case AbstractHorse horse -> {
				if (horse.isEating()) horse.setEating(false);
				if (horse.isStanding()) horse.setStanding(false);
			}
			case Bat bat -> {
				if (bat.isResting()) bat.setResting(false);
			}
			case Armadillo armadillo -> {
				if (armadillo.isScared()) armadillo.rollOut();
			}
			case Axolotl axolotl -> {
				if (axolotl.isPlayingDead()) {
					axolotl.getBrain().eraseMemory(MemoryModuleType.PLAY_DEAD_TICKS);
					axolotl.setPlayingDead(false);
				}
			}
			case TamableAnimal pet -> {
				// what its owner told it stays; it only gets up for as long as it is steered
				if (pet.isInSittingPose()) pet.setInSittingPose(false);
				if (pet instanceof Cat cat && cat.isLying()) cat.setLying(false);
			}
			default -> {}
		}
	}

	// ---- in place of the AI step (MobAIMixin)

	/** Takes the place of the AI step of a steered body; false for a body nobody steers. */
	public static boolean stepInsteadOfAi(Mob body) {
		SteeredMob steered = of(body);
		if (steered == null) {
			return false;
		}
		if (steered.drivingKeys != null) {
			MobSteering.step(steered, body, steered.canAct() ? steered.drivingKeys : Keys.NONE);
		}
		else if (!body.level().isClientSide()) {
			MobAiPause.holdStill(body);
			if (body == steered.mob && !MobAiPause.isPaused(body)) {
				steered.serverStep();
			}
		}
		return true;
	}

	private void serverStep() {
		Vec3 motion = mob.getDeltaMovement();
		mob.getSensing().tick();
		// what a species does with its body rather than with its will goes on: zombifying, stings, wool, spells; but an
		// enderman would flee from daylight and a bat flutter off here
		if (!(mob instanceof EnderMan || mob instanceof Bat)) {
			((MobInvoker) mob).callCustomServerAiStep();
		}
		boolean sprints = reportedKeys.sprint() && movingBody() == mob && !mob.isPassenger()
				&& gaitOf(mob) == Gait.WALKS && !(mob instanceof AbstractHorse);
		if (mob.isSprinting() != sprints) {
			mob.setSprinting(sprints);
		}
		if (mob.getControlledVehicle() instanceof Boat boat) {
			row(boat);
		}
		buttons.act();
		if (buttons.fightsItsOwnWay() && !mob.getDeltaMovement().equals(motion)) {
			// it leapt at them: the client that simulates it has to know
			mob.hurtMarked = true;
		}
	}

	// a boat with a creature at the oars is moved by the server
	private void row(Boat boat) {
		Keys keys = canAct() ? reportedKeys : Keys.NONE;
		boat.setInput(keys.left() > 0.0F, keys.left() < 0.0F, keys.forward() > 0.0F, keys.forward() < 0.0F);
		((BoatInvoker) boat).callControlBoat();
	}

	/** Whether its brain keeps silent (BrainSilenceMixin). */
	public static boolean silencesBrain(LivingEntity owner) {
		SteeredMob steered = owner instanceof Mob && !owner.level().isClientSide() ? of(owner) : null;
		return steered != null && (steered.mob != owner || !steered.buttons.letsBrainThink());
	}

	// ---- where the body is simulated

	/**
	 * Makes this side the one that simulates the body, with these keys from now on.
	 *
	 * @param sightBlocks how far from the guide the body is still seen on this side; it stops before that
	 */
	public void drive(Keys keys, double sightBlocks) {
		this.drivingKeys = keys;
		this.sightBlocks = sightBlocks;
	}

	public void lookTo(float yRotDegrees, float xRotDegrees) {
		this.yRot = yRotDegrees;
		this.xRot = Mth.clamp(xRotDegrees, -90.0F, 90.0F);
	}

	/** Some bodies turn themselves (a squid with its way, a fish on land at random): the one inside looks where they look. */
	public void holdLook(Mob body) {
		mob.setYRot(yRot);
		mob.setXRot(xRot);
		mob.setYHeadRot(yRot);
		if (body != mob) {
			body.setYRot(yRot);
			body.setXRot(xRot * 0.5F);
			body.setYHeadRot(yRot);
		}
	}

	/** Somebody pushed the body: that is its way from now on, until the one inside gets hold of it again. */
	public void shove(Vec3 motionPerTick) {
		shove = motionPerTick;
	}

	/** Stunned or asleep, it does not answer the keys; what else holds a body only the server knows, see {@link #isFree}. */
	boolean canAct() {
		return !ModStatusEffects.isStunned(mob) && !mob.isSleeping();
	}

	/** The body or the one inside it stands in stopped time; server. */
	boolean isStoppedInTime() {
		return TimeStopState.shouldFreezeOnServer(mob)
				|| guide instanceof ServerPlayer player && TimeStopRestrictions.blocksStandInput(player);
	}

	/** Somebody has the body in their grip; server. */
	boolean isGrabbed() {
		return LivingComponentGrab.getEntityGrabbing(mob) != null;
	}

	/** Nothing keeps the body from doing what its guide wants; server. */
	boolean isFree() {
		return mob.isAlive() && canAct() && !MobAiPause.isPaused(mob) && !isGrabbed() && !isStoppedInTime();
	}

	Gait gaitOf(Mob body) {
		if (body != lastBody) {
			if (lastBody != null) {
				setFloating(lastBody, lastBodyFloatedBefore);
			}
			lastBody = body;
			lastBodyFloatedBefore = body.isNoGravity();
			lastGait = readGait(body);
		}
		return lastGait;
	}

	private static Gait readGait(Mob body) {
		long traits = CreatureTraits.of(body);
		if (CreatureTraits.hasAll(traits, CreatureTraits.FLIES) || body.isNoGravity()
				|| body instanceof Blaze || body instanceof Vex) {
			return Gait.FLIES;
		}
		if (body instanceof Slime || body instanceof Rabbit) {
			return Gait.HOPS;
		}
		return CreatureTraits.hasAll(traits, CreatureTraits.SWIMS) || body instanceof Drowned ? Gait.SWIMS : Gait.WALKS;
	}

	void setFloating(Mob body, boolean floats) {
		if (body.isNoGravity() != floats) {
			body.setNoGravity(floats);
		}
	}

	/**
	 * The next step of a body that flies or swims: from the step it really made last towards the wished one. The heavier the
	 * body, the slower it answers.
	 *
	 * @param wish the direction, its length the share of the full speed
	 */
	Vec3 glide(Mob body, Vec3 wish, double fullSpeedPerTick) {
		double grip = Mth.clamp(0.35D - 0.06D * Math.max(body.getBbWidth(), body.getBbHeight()), 0.1D, 0.3D);
		Vec3 way = lastWay(body).lerp(wish.scale(fullSpeedPerTick), grip);
		lastGlideTick = body.tickCount;
		lastGlideFrom = body.position();
		lastGlide = way;
		return way;
	}

	private Vec3 lastWay(Mob body) {
		if (shove != null) {
			Vec3 pushed = shove;
			shove = null;
			return pushed;
		}
		if (body.tickCount - lastGlideTick != 1) {
			return body.getDeltaMovement();
		}
		Vec3 made = body.position().subtract(lastGlideFrom);
		// put somewhere else in between, it did not go there by itself
		return made.lengthSqr() <= lastGlide.lengthSqr() + 0.01D ? made : Vec3.ZERO;
	}

	boolean restsBetweenHops() {
		return hopRestTicks > 0 && hopRestTicks-- > 0;
	}

	void restBetweenHops(int ticksOnTheGround) {
		hopRestTicks = ticksOnTheGround;
	}

	// ---- how far it may go

	/** How far from its guide the body may go, in blocks: the reach of the Stand inside it, and not out of the guide's sight. */
	double rangeBlocks() {
		StandEntity stand = StandUtil.getSummonedStand(guide);
		double range = stand != null && LivingComponentPossession.getEntityPossessedBy(stand) == mob
				? stand.getMaxRangeForMovement(guide) : Double.MAX_VALUE;
		return Math.min(range, Math.max(sightBlocks(), LEAST_RANGE_BLOCKS));
	}

	private double sightBlocks() {
		if (!(guide instanceof ServerPlayer player)) {
			return sightBlocks;
		}
		int viewChunks = Math.min(player.requestedViewDistance(), player.server.getPlayerList().getViewDistance());
		int trackedBlocks = player.server.getScaledTrackingDistance(mob.getType().clientTrackingRange() * 16);
		return seenBlocks(Math.min(viewChunks * 16, trackedBlocks));
	}

	/** What is left of a view distance once the body must not get lost at its edge. */
	public static double seenBlocks(int viewBlocks) {
		return viewBlocks - UNSEEN_EDGE_BLOCKS;
	}

	/** The wish without what leads out of the range. */
	Vec3 withinRange(Mob body, Vec3 wish) {
		Vec3 out = outward(body);
		double outwards = out != null ? wish.dot(out) : 0.0D;
		return outwards > 0.0D ? wish.subtract(out.scale(outwards)) : wish;
	}

	/** What still carries the body out of the range is braked; a fall is not. */
	void stopAtRange(Mob body) {
		Vec3 out = outward(body);
		if (out != null) {
			Vec3 flat = new Vec3(out.x, 0.0D, out.z);
			Vec3 motion = body.getDeltaMovement();
			double outwards = motion.dot(flat);
			if (outwards > 0.0D) {
				body.setDeltaMovement(motion.subtract(flat.scale(outwards)));
			}
		}
	}

	@Nullable
	private Vec3 outward(Mob body) {
		Vec3 out = body.position().subtract(guide.position());
		double edge = rangeBlocks() - RANGE_BRAKE_BLOCKS;
		return out.lengthSqr() > edge * edge ? out.normalize() : null;
	}

	// ---- what the steering client says; server

	public MobMoveJudge judge() {
		return judge;
	}

	void report(Keys keys) {
		boolean getsOff = keys.sneak() && !reportedKeys.sneak() && mob.isPassenger() && canAct();
		reportedKeys = keys;
		if (getsOff) {
			mob.stopRiding();
		}
	}
}
