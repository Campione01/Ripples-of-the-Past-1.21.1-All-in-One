package rotp.core.subsystems.entity_grab;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.entity.HeldInPlace;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.client.entityrender.ModelUtil;
import rotp.core.core.JojoMod;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.apply.HeldByTimeStop;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.MathUtil;
import rotp.core.util.functions.UtilFunctions;

import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public class LivingComponentGrab implements TickingEntityData {
	static final AttributeModifier GRABBED_NO_ATTACK_POWER = new AttributeModifier(
			JojoMod.resLoc("grabbed_no_attack"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	static final AttributeModifier GRABBED_NO_GRAVITY = new AttributeModifier(
			JojoMod.resLoc("grabbed_no_gravity"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	/** How long a grabbed player is held at most, in the ticks they live through; a creature is held without limit. */
	public static final int PLAYER_GRAB_LIMIT_TICKS = 100;
	// Only targets with an active stopped-time hold or a throw waiting to resume.
	private static final Set<LivingComponentGrab> STOPPED_GRAB_TARGETS = ConcurrentHashMap.newKeySet();

	private final LivingEntity thisEntity;
	private LivingEntity grabbingEntity;
	private LivingEntity grabbedTarget;
	private boolean standGrab;
	private long grabRevision;
	private int playerGrabbedTicks;
	@Nullable private StoppedCarry stoppedCarry;
	@Nullable private PendingThrow pendingThrow;

	public float xRotWhenGrabbed;
	public float yRotDiffWhenGrabbed;
	public float yHeadRotDiffWhenGrabbed;
	public float yBodyRotDiffWhenGrabbed;

	public LivingComponentGrab(LivingEntity entity) {
		this.thisEntity = entity;
		addTicking(entity);
	}

	@Nullable
	public static LivingEntity getEntityGrabbedBy(LivingEntity grabbing) {
		if (!grabbing.hasData(ModDataAttachmentTypes.LIVING_GRAB.get())) return null;
		LivingComponentGrab grabbingData = grabbing.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
		return grabbingData != null ? grabbingData.grabbedTarget : null;
	}

	@Nullable
	public static LivingEntity getEntityGrabbing(LivingEntity target) {
		if (!target.hasData(ModDataAttachmentTypes.LIVING_GRAB.get())) return null;
		LivingComponentGrab targetData = target.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
		return targetData != null ? targetData.grabbingEntity : null;
	}

	@Override
	public void tick() {
		if (grabbedTarget != null) {
			if (!grabbedTarget.isAlive()) {
				setGrabTarget(null);
			}
			else if (thisEntity instanceof StandEntity stand) {
				LivingEntity user = stand.getUser();
				if (user != null && grabbedTarget.isPassengerOfSameVehicle(user)) {
					setGrabTarget(null);
				}
			}
		}

		if (grabbingEntity != null) {
			if (!grabbingEntity.isAlive()) {
				LivingComponentGrab grabbingData = grabbingEntity.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
				if (grabbingData != null) {
					grabbingData.setGrabTarget(null);
				}
			}
			else {
				thisEntity.fallDistance = 0;
				if (thisEntity instanceof Player && !thisEntity.level().isClientSide()) {
					tickPlayerGrabLimit();
				}
			}
		}
	}

	// Whoever is held can do nothing about it, so a player is let go after a while. What a stop of time takes is not counted.
	private void tickPlayerGrabLimit() {
		TimeStopState timeStop = getTimeStopState();
		if (timeStop != null && timeStop.shouldFreeze(thisEntity)) {
			return;
		}
		if (++playerGrabbedTicks >= PLAYER_GRAB_LIMIT_TICKS) {
			grabbingEntity.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null);
		}
	}

	public void setGrabTarget(@Nullable LivingEntity target) {
		setGrabTarget(target, true);
	}

	public boolean isStandGrab() {
		return standGrab;
	}

	private void setGrabTarget(@Nullable LivingEntity target, boolean updateReleasePosition) {
		if (grabbedTarget == target) {
			return;
		}
		boolean validTarget = target != null && target != thisEntity && target.isAlive()
				&& target.level() == thisEntity.level();
		if (validTarget && PowerEffectImmunity.isProtected(target)
				&& PowerEffectImmunity.resolve(grabQuery(target, Kind.CONTROL)) != PowerEffectImmunity.Verdict.PASS) {
			return;
		}
		LivingEntity previousTarget = grabbedTarget;
		grabbedTarget = null;
		standGrab = false;
		if (previousTarget != null) {
			LivingComponentGrab oldTargetData = previousTarget.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
			if (oldTargetData != null && oldTargetData.grabbingEntity == thisEntity) {
				oldTargetData.setGrabbedBy(null, updateReleasePosition);
			}
		}
		if (validTarget) {
			LivingComponentGrab targetData = target.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
			if (targetData != null && targetData.grabbingEntity == null) {
				grabbedTarget = target;
				standGrab = grabQuery(target, Kind.CONTROL).sourceClass() == PowerClass.STAND;
				targetData.setGrabbedBy(thisEntity);
			}
		}

		if (!thisEntity.level().isClientSide()) {
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(thisEntity,
					new TrSetGrabbedEntityPacket(thisEntity.getId(), grabbedTarget != null ? grabbedTarget.getId() : -1));
		}
	}

	private Query grabQuery(LivingEntity target, Kind kind) {
		LivingEntity user = GrabContext.carrierOf(thisEntity);
		var scope = PowerAbilityScope.current();
		if (scope != null && scope.user() == user) {
			return new Query(target, user, scope.powerClass(), scope.sourceId(), kind,
					PowerEffectImmunity.Intent.HARMFUL, false, thisEntity);
		}
		if (thisEntity instanceof StandEntity stand) {
			return new Query(target, user, PowerClass.STAND, stand.getStandType(), kind,
					PowerEffectImmunity.Intent.HARMFUL, false, stand);
		}
		return new Query(target, user, null, null, kind, PowerEffectImmunity.Intent.HARMFUL, false, thisEntity);
	}

	@ApiStatus.Internal
	public void setGrabbedBy(@Nullable LivingEntity grabbing) {
		setGrabbedBy(grabbing, true);
	}

	private void setGrabbedBy(@Nullable LivingEntity grabbing, boolean updateReleasePosition) {
		boolean clientSide = thisEntity.level().isClientSide();
		TimeStopState timeStop = getTimeStopState();
		if (this.grabbingEntity != grabbing) {
			if (updateReleasePosition && this.grabbingEntity != null && thisEntity.isAlive()
					&& this.grabbingEntity.level() == thisEntity.level() && timeStop != null
					&& timeStop.shouldFreeze(thisEntity) && isStoppedCarryValid(timeStop)) {
				positionInGrip(timeStop, true);
			}
			forgetStoppedGrab();
			grabRevision++;
			playerGrabbedTicks = 0;
		}
		if (!clientSide) {
			Optional.ofNullable(thisEntity.getAttribute(Attributes.ATTACK_DAMAGE)).ifPresent(attackDamage -> {
				attackDamage.removeModifier(GRABBED_NO_ATTACK_POWER.id());
				if (grabbing != null) {
					attackDamage.addTransientModifier(GRABBED_NO_ATTACK_POWER);
				}
			});
			Optional.ofNullable(thisEntity.getAttribute(Attributes.GRAVITY)).ifPresent(gravity -> {
				gravity.removeModifier(GRABBED_NO_GRAVITY.id());
				if (grabbing != null) {
					gravity.addTransientModifier(GRABBED_NO_GRAVITY);
				}
			});
		}

		if (grabbing != null) {
			if (!clientSide && thisEntity.isPassenger()) {
				thisEntity.stopRiding();
			}
			saveRotationDiff(grabbing);
		}

		this.grabbingEntity = grabbing;
		if (grabbing != null) {
			beginStoppedCarry(timeStop);
		}
	}

	public long getGrabRevision() {
		return grabRevision;
	}

	public boolean isGrabbed() {
		return grabbingEntity != null && grabbingEntity.isAlive();
	}

	@Nullable
	public LivingEntity getGrabbedEntity() {
		return grabbedTarget;
	}

	protected void saveRotationDiff(LivingEntity grabbing) {
		this.xRotWhenGrabbed = thisEntity.getXRot();
		float yRot = thisEntity.getYRot();
		this.yRotDiffWhenGrabbed = yRot - grabbing.yBodyRot;
		this.yHeadRotDiffWhenGrabbed = thisEntity.getYHeadRot() - yRot;
		this.yBodyRotDiffWhenGrabbed = thisEntity.yBodyRot - yRot;
	}

	protected static Vec3 armChokeOffset = new Vec3(0, -0.125, 0);

	@ApiStatus.Internal
	public void setGrabbedPos() {
		if (grabbingEntity == null || grabbingEntity.level() != thisEntity.level()) {
			return;
		}
		TimeStopState timeStop = getTimeStopState();
		if (!isStoppedCarryValid(timeStop)) {
			cancelStoppedGrab();
			return;
		}
		beginStoppedCarry(timeStop);
		boolean frozen = timeStop != null ? timeStop.shouldFreeze(thisEntity)
				: thisEntity.level().isClientSide() && TimeStopState.shouldFreezeClientEntity(thisEntity);
		positionInGrip(timeStop, frozen);
	}

	private void positionInGrip(@Nullable TimeStopState timeStop, boolean frozen) {
		if (thisEntity instanceof HeldInPlace held && held.holderPlace() != null) {
			return;
		}

		HumanoidArm grabbingArm = HumanoidArm.LEFT;
		double gripScale = grabbingEntity.getScale();
		double neckY = -thisEntity.getBbHeight() * 0.8 - 0.125 * gripScale;
		Vec3 grabOffset = new Vec3(0, neckY, 0);

		boolean useModelArmPos = grabbingEntity.level().isClientSide();
		float yRot = -grabbingEntity.yBodyRot * MathUtil.DEG_TO_RAD;
		if (useModelArmPos) {
			Vec3 animOffset = ModelUtil.getModelPartPos(grabbingEntity,
					grabbingArm == HumanoidArm.LEFT ? "left_item" : "right_item", armChokeOffset);
			if (animOffset != null) {
				grabOffset = grabOffset.add(animOffset.yRot(yRot));
			}
			else {
				useModelArmPos = false;
			}
		}

		if (!useModelArmPos) {
			// The client model returns a scaled hand position. Only the fallback uses this fixed arm vector.
			grabOffset = grabOffset.add(new Vec3(grabbingArm == HumanoidArm.LEFT ? 0.2 : -0.2, 1.5, 0.875)
					.scale(gripScale).yRot(yRot));
		}

		Vec3 grabbedPos = grabbingEntity.position().add(grabOffset);
		if (frozen || stoppedCarry != null || thisEntity.level().isClientSide()
				&& TimeStopState.hasTimeStopMovement(GrabContext.carrierOf(grabbingEntity))) {
			// Sweep stopped-time grips even when their target can move in stopped time.
			Vec3 from = thisEntity.position();
			Vec3 motion = grabbedPos.subtract(from);
			AABB box = thisEntity.getBoundingBox();
			Level level = thisEntity.level();
			Vec3 allowed = Entity.collideBoundingBox(thisEntity, motion, box, level,
					level.getEntityCollisions(thisEntity, box.expandTowards(motion)));
			grabbedPos = from.add(allowed);
		}
		thisEntity.setPos(grabbedPos);
		if (!frozen) {
			thisEntity.setDeltaMovement(Vec3.ZERO);
		}
		for (Entity passenger : thisEntity.getPassengers()) {
			thisEntity.positionRider(passenger);
		}

		if (!thisEntity.level().isClientSide()) {
			applyRotationDiff();
			if (timeStop != null) {
				if (frozen && !timeStop.shouldFreeze(thisEntity)) {
					timeStop.repinOrRelease(thisEntity);
				}
				else {
					timeStop.updateGrabbedEntityPosition(thisEntity);
				}
			}
		}
	}

	private void beginStoppedCarry(@Nullable TimeStopState timeStop) {
		if (stoppedCarry != null || timeStop == null) {
			return;
		}
		GrabContext context = new GrabContext((ServerLevel) thisEntity.level(), grabbingEntity);
		TimeStopState.Instance segment = TimeStopState.getMovementStop(context.carrier());
		if (segment != null && context.isValid(thisEntity)) {
			stoppedCarry = new StoppedCarry(context, timeStop.getMovementSegmentToken(segment));
			STOPPED_GRAB_TARGETS.add(this);
		}
	}

	private boolean isStoppedCarryValid(@Nullable TimeStopState timeStop) {
		if (stoppedCarry == null) {
			return true;
		}
		GrabContext context = stoppedCarry.context();
		TimeStopState.Instance segment = TimeStopState.getMovementStop(context.carrier());
		return timeStop != null && segment != null && timeStop.getMovementSegmentToken(segment) == stoppedCarry.segment()
				&& context.isValid(thisEntity);
	}

	/** Releases at the last reachable grip position and waits for a frozen target's own resume. */
	@ApiStatus.Internal
	public void throwGrabbedTarget(Consumer<LivingEntity> applyThrow) {
		LivingEntity target = grabbedTarget;
		if (target == null) {
			return;
		}
		LivingComponentGrab targetData = target.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
		TimeStopState timeStop = targetData.getTimeStopState();
		if (!targetData.isStoppedCarryValid(timeStop)) {
			targetData.cancelStoppedGrab();
			return;
		}
		boolean frozen = timeStop != null && timeStop.shouldFreeze(target);
		Query query = frozen || PowerEffectImmunity.isProtected(target) ? grabQuery(target, Kind.DISPLACEMENT) : null;
		if (query != null && PowerEffectImmunity.resolve(query) != PowerEffectImmunity.Verdict.PASS) {
			if (grabbedTarget == target) {
				setGrabTarget(null, false);
			}
			return;
		}
		if (grabbedTarget != target) {
			return;
		}
		PowerEffectImmunity.runAfterPass(target, Kind.DISPLACEMENT, () -> setGrabTarget(null));
		if (frozen) {
			targetData.queueFrozenThrow(timeStop, new GrabContext((ServerLevel) target.level(), thisEntity), resumed -> {
				if (!PowerEffectImmunity.isProtected(resumed)
						|| PowerEffectImmunity.resolve(query) == PowerEffectImmunity.Verdict.PASS) {
					PowerEffectImmunity.runAfterPass(resumed, Kind.DISPLACEMENT, () -> applyThrow.accept(resumed));
				}
			});
		}
		else {
			PowerEffectImmunity.runAfterPass(target, Kind.DISPLACEMENT, () -> applyThrow.accept(target));
		}
	}

	private void queueFrozenThrow(TimeStopState timeStop, GrabContext context, Consumer<LivingEntity> applyThrow) {
		PendingThrow queued = new PendingThrow(context, thisEntity.position());
		pendingThrow = queued;
		STOPPED_GRAB_TARGETS.add(this);
		timeStop.queueOnTimeResume(thisEntity, () -> {
			if (pendingThrow != queued) {
				return;
			}
			forgetStoppedGrab();
			if (context.isValid(thisEntity) && !isGrabbed()
					&& thisEntity.position().distanceToSqr(queued.releasePosition()) < 1.0E-10) {
				applyThrow.accept(thisEntity);
			}
		});
	}

	private void cancelStoppedGrab() {
		boolean releaseGrip = stoppedCarry != null;
		forgetStoppedGrab();
		if (releaseGrip && grabbingEntity != null) {
			LivingComponentGrab carrierData = grabbingEntity.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
			if (carrierData != null && carrierData.grabbedTarget == thisEntity) {
				carrierData.setGrabTarget(null, false);
			}
			else {
				setGrabbedBy(null, false);
			}
		}
	}

	private void forgetStoppedGrab() {
		if (stoppedCarry != null || pendingThrow != null) {
			stoppedCarry = null;
			pendingThrow = null;
			STOPPED_GRAB_TARGETS.remove(this);
		}
	}

	@Nullable
	private GrabContext stoppedGrabContext() {
		return stoppedCarry != null ? stoppedCarry.context() : pendingThrow != null ? pendingThrow.context() : null;
	}

	private record StoppedCarry(GrabContext context, long segment) {}

	private record PendingThrow(GrabContext context, Vec3 releasePosition) {}

	private record GrabContext(ServerLevel level, LivingEntity grabber, LivingEntity carrier, @Nullable Entity vehicle) {
		private GrabContext(ServerLevel level, LivingEntity grabber) {
			this(level, grabber, carrierOf(grabber));
		}

		private GrabContext(ServerLevel level, LivingEntity grabber, LivingEntity carrier) {
			this(level, grabber, carrier, carrier.getVehicle());
		}

		private static LivingEntity carrierOf(LivingEntity grabber) {
			return grabber instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : grabber;
		}

		private boolean isValid(LivingEntity target) {
			return grabber.isAlive() && carrier.isAlive() && target.isAlive() && grabber.level() == level
					&& carrier.level() == level && target.level() == level && carrier.getVehicle() == vehicle;
		}
	}

	@Nullable
	private TimeStopState getTimeStopState() {
		if (thisEntity.level() instanceof ServerLevel level
				&& level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
			return level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		}
		return null;
	}

	@ApiStatus.Internal
	public void applyRotationDiff() {
		if (grabbingEntity != null) {
			thisEntity.setXRot(this.xRotWhenGrabbed);
			float yRot = grabbingEntity.getYRot() + this.yRotDiffWhenGrabbed;
			thisEntity.setYRot(yRot);
			thisEntity.setYHeadRot(yRot + this.yHeadRotDiffWhenGrabbed);
			thisEntity.setYBodyRot(yRot + this.yBodyRotDiffWhenGrabbed);
		}
	}

	@SubscribeEvent
	public static void onStopAdded(TimeStopLifecycleEvent.Added event) {
		clearGripsWithChangedSegment(event.getLevel(), null);
	}

	@SubscribeEvent
	public static void onStopRemoved(TimeStopLifecycleEvent.Removed event) {
		clearGripsWithChangedSegment(event.getLevel(), null);
	}

	@SubscribeEvent
	public static void onCarrierEnteredSection(EntityEvent.EnteringSection event) {
		if (event.getEntity().level() instanceof ServerLevel level) {
			clearGripsWithChangedSegment(level, event.getEntity());
		}
	}

	private static void clearGripsWithChangedSegment(ServerLevel level, @Nullable Entity carrier) {
		for (LivingComponentGrab target : STOPPED_GRAB_TARGETS) {
			StoppedCarry carry = target.stoppedCarry;
			if (carry != null && carry.context().level() == level && (carrier == null || carry.context().carrier() == carrier)
					&& !target.isStoppedCarryValid(target.getTimeStopState())) {
				target.cancelStoppedGrab();
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onRewindApplied(RewindAppliedEvent event) {
		AABB region = event.getRegion();
		for (LivingComponentGrab target : STOPPED_GRAB_TARGETS) {
			GrabContext context = target.stoppedGrabContext();
			if (context != null && context.level() == event.getLevel()
					&& (region.intersects(target.thisEntity.getBoundingBox()) || region.intersects(context.grabber().getBoundingBox())
							|| region.intersects(context.carrier().getBoundingBox()))
					&& !target.wasLeftInGrip(event, context.carrier())) {
				target.cancelStoppedGrab();
			}
		}
	}

	// A stop that goes on holds the target where the grip had it; any other target the rewind may have put elsewhere.
	private boolean wasLeftInGrip(RewindAppliedEvent event, LivingEntity carrier) {
		return event.sparesTimeAbilityOf(carrier) && HeldByTimeStop.of(event.getLevel(), event.getRewindPoint(),
				event.getRegion(), event::sparesTimeAbilityOf).holds(thisEntity);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onGrabParticipantDeath(LivingDeathEvent event) {
		clearGrabsInvolving(event.getEntity(), event.getEntity().level());
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onGrabParticipantDismount(EntityMountEvent event) {
		if (event.isDismounting()) {
			clearGrabsInvolving(event.getEntityMounting(), event.getLevel());
		}
	}

	@SubscribeEvent
	public static void onGrabParticipantLeftLevel(EntityLeaveLevelEvent event) {
		clearGrabsInvolving(event.getEntity(), event.getLevel());
	}

	private static void clearGrabsInvolving(Entity entity, Level level) {
		if (level.isClientSide()) {
			return;
		}
		for (LivingComponentGrab target : STOPPED_GRAB_TARGETS) {
			GrabContext context = target.stoppedGrabContext();
			if (context != null && context.level() == level
					&& (target.thisEntity == entity || context.grabber() == entity || context.carrier() == entity)) {
				target.cancelStoppedGrab();
			}
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		for (LivingComponentGrab target : STOPPED_GRAB_TARGETS) {
			GrabContext context = target.stoppedGrabContext();
			if (context != null && context.level() == event.getLevel()) {
				target.forgetStoppedGrab();
			}
		}
	}

	@SubscribeEvent
	public static void onLevelTickPost(LevelTickEvent.Post event) {
		Level level = event.getLevel();
		var attachmentType = ModDataAttachmentTypes.LIVING_GRAB.get();
		for (Entity entity : UtilFunctions.getEntities(level)) {
			LivingComponentGrab grabComponent = entity.getData(attachmentType);
			if (grabComponent != null) {
				grabComponent.setGrabbedPos();
			}
		}
	}
}
