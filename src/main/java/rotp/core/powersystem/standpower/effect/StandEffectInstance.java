package rotp.core.powersystem.standpower.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.entityattachment.custom_effect.EntityCustomEffect;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.entityattachment.custom_effect.TrEntityCustomEffectsPacket;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.api.history.MadeOf;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

public abstract class StandEffectInstance extends EntityCustomEffect {
	private static final String FORMER_TARGETS = "FormerTargets";
	protected StandPower userPower;

	private Entity target;
	private LivingEntity targetLiving;
	private UUID targetUUID;
	/** The ids under which the target was another creature, before it turned or after that. */
	private final List<UUID> formerTargets = new ArrayList<>();
	private int targetNetworkId = -1;
	
	public boolean removeOnStandChanged = true;
	public boolean needsTarget = false;

	/** Whether its user's Stand changing (lost, swapped, lent by a Temp Disc or given back) ends it now: the field by default. */
	public boolean removedOnStandChanged() {
		return removeOnStandChanged;
	}

	/** Called after a Stand change when this effect is retained. */
	public void onStandChanged() {}

	/**
	 * Whether a Stand nullification (rotp.core.api.stand.StandNullificationEvent) ends it: true for what lasts only while
	 * its Stand keeps it up, false for a finished result that stands on its own (owner decision 2, R773). It then ends as
	 * at its user's death, through stop().
	 */
	public boolean endsOnNullification() {
		return true;
	}

	/** Whether the affected body benefits from keeping this effect. */
	public boolean helpsTarget() {
		return false;
	}

	public boolean isFromStandAction = false;
	public EntityActionInstance standAction;
	public boolean isFromUserAction = false;
	public EntityActionInstance userAction;


	public StandEffectInstance(@Nonnull EntityCustomEffectType<?> effectType) {
		super(effectType);
	}
	
	protected void initStandPower(StandPower userPower) {
		this.userPower = userPower;
		// on its action once, as 1.16's task kept its modifiers in a set: a client initializes an effect from its add
		// packet twice (withEntity, then addEffect)
		if (isFromStandAction) {
			StandEntity standEntity = userPower.getSummonedStandEntity();
			if (standEntity != null) standAction = LivingComponentAction.getCurEntityAction(standEntity);
			if (standAction != null && !standAction.getPunchModifiers().contains(this)) standAction.getPunchModifiers().add(this);
		}
		if (isFromUserAction) {
			LivingEntity user = userPower.getUser();
			if (user != null) userAction = LivingComponentAction.getCurEntityAction(user, PowerClass.STAND);
			if (userAction != null && !userAction.getPunchModifiers().contains(this)) userAction.getPunchModifiers().add(this);
		}
	}

	@Override
	public StandEffectInstance withEntity(Entity entity) {
		super.withEntity(entity);
		initStandPower(StandPower.get((LivingEntity) entity));
		return this;
	}

	public StandEffectInstance withStand(StandPower stand) {
		super.withEntity(stand.getUser());
		initStandPower(stand);
		return this;
	}

	public StandEffectInstance withTarget(Entity target) {
		this.target = target;
		this.targetLiving = target instanceof LivingEntity ? (LivingEntity) target : null;
		this.targetUUID = target != null ? target.getUUID() : null;
		this.targetNetworkId = target.getId();
		return this;
	}

	public StandEffectInstance withTargetEntityId(int entityId) {
		this.targetNetworkId = entityId;
		if (target != null && target.getId() != entityId) {
			this.target = null;
			this.targetLiving = null;
		}
		return this;
	}

	public StandPower getUserPower() {
		return userPower;
	}

	public boolean makesAttackNonLethal(LivingEntity target) {
		return false;
	}

	/**
	 * A modifier of the action it attached to as it started (isFromStandAction: the Stand's current action, isFromUserAction:
	 * the user's; EntityActionInstance#getPunchModifiers), as 1.16's StandEntityActionModifier added to the running task
	 * (StandEntityTask.addModifierAction): called once on every tick of that action, on both sides, right after the action's
	 * own tick and, on its PERFORM's first tick, after its perform start, while this effect is not stopped, as 1.16
	 * StandEntityTask.tick ran each modifier's phase hooks (standTickWindup, standPerform, standTickPerform,
	 * standTickRecovery) right after its action's. Also in the tick where the action ended itself (its tick or perform start
	 * stopped it): the action then reads the phase it ended in until this returns, as 1.16's stopped task kept its phase
	 * for the rest of that tick. Nothing by default.
	 */
	@ApiStatus.OverrideOnly
	public void onModifiedActionTick(EntityActionInstance action) {}

	/**
	 * A modifier of the action (see {@link #onModifiedActionTick}) told of the action's phase change, as 1.16's
	 * StandEntityTask.phaseTransition called each modifier's phaseTransition right after the action's own: on both sides,
	 * right after the action's own EntityActionInstance#onSetPhase, with the action already in its new phase, whenever the
	 * action enters a phase with a length (one without is passed over, as 1.16 moveToPhase did; prevPhase is then the last
	 * phase with a length it was in); and with nextPhase null when the action runs out its last phase (1.16 moveToPhase(null)),
	 * still in it, but not when it is stopped or replaced (1.16 stopTask told no modifier). While this effect is not stopped.
	 * Nothing by default.
	 */
	@ApiStatus.OverrideOnly
	public void onModifiedActionPhaseTransition(EntityActionInstance action, @Nullable ActionPhase prevPhase,
			@Nullable ActionPhase nextPhase) {}

	public LivingEntity getStandUser() {
		return (LivingEntity) getEntity();
	}

	public Entity getTarget() {
		return target;
	}

	public LivingEntity getTargetLiving() {
		return targetLiving;
	}

	public UUID getTargetUUID() {
		return targetUUID;
	}

	/**
	 * What its target was made of, while only this effect has it: it would be gone for good if the target vanished without
	 * dying, as when a place goes back to before it was made. Its user is given it then. Server side.
	 *
	 * @return null for none
	 */
	@Nullable
	public MadeOf targetMadeOf() {
		return null;
	}

	private boolean deniedBeforeStart;

	@Override
	public void onStart() {
		if (targetDenied(target)) {
			deniedBeforeStart = true;
			remove();
			return;
		}
		try (var scope = effectScope()) {
			startScoped();
		}
	}

	private void startScoped() {
		if (targetLiving != null) {
			StandEffectsTarget targetEffects = StandEffectsTarget.getList(targetLiving);
			if (targetEffects != null) {
				targetEffects.addEffectTargetedBy(this);
			}
		}
		super.onStart();
	}

	@Override
	public void onTick() {
		try (var scope = effectScope()) {
			tickScoped();
		}
	}

	private void tickScoped() {
		if (!toBeRemoved) {
			updateTarget(level);
			if (targetUUID == null && needsTarget) {
				if (!level.isClientSide()) remove();
				return;
			}
		}
		
		super.onTick();
	}

	public void updateTarget(Level level) {
		if (target == null) {
			if (!level.isClientSide()) {
				if (targetUUID != null) {
					Entity entity = ((ServerLevel) level).getEntity(targetUUID);
					Entity found = entity != null ? entity : findFormerTarget((ServerLevel) level);
					// Looked for every tick: whoever is proof by now is only asked, or they would pay for it again and again.
					if (!isProof(found)) {
						setTargetEntity(found);
					}
				}
			}
			else if (targetNetworkId > -1) {
				Entity entity = level.getEntity(targetNetworkId);
				setTargetEntity(entity);
			}
		}

		if (!level.isClientSide() && targetUUID != null && 
				target != null && shouldClearTarget(target, targetLiving)) {
			clearTarget();
		}

		if (target != null && !target.isAlive()) {
			setTargetEntity(null);
		}
	}

	protected final void clearTarget() {
		targetUUID = null;
		formerTargets.clear();
		setTargetEntity(null);
	}

	/**
	 * Its target goes on as another creature ({@link rotp.core.api.creature.CreatureTurnedEvent}): by default the effect
	 * goes on with it, as in 1.16. Server side.
	 */
	public void onTargetTurned(LivingEntity into) {
		UUID former = targetUUID;
		setTargetEntity(into);
		if (target == into && former != null && !formerTargets.contains(former)) {
			formerTargets.add(former);
		}
	}

	/** Its target under another id that it has had, if that one is in the level: the turn was taken back. Changes nothing. */
	@Nullable
	protected final Entity findFormerTarget(ServerLevel level) {
		for (UUID former : formerTargets) {
			Entity entity = level.getEntity(former);
			if (entity != null && entity.isAlive()) {
				return entity;
			}
		}
		return null;
	}

	public void setTargetEntity(Entity target) {
		if (this.target != target && !targetDenied(target)) {
			if (this.targetLiving != null) {
				StandEffectsTarget oldTargetEffects = StandEffectsTarget.getList(this.targetLiving);
				if (oldTargetEffects != null) {
					oldTargetEffects.removeEffectTargetedBy(this);
				}
			}
			this.target = target;
			if (target != null) {
				UUID previous = targetUUID;
				this.targetUUID = target.getUUID();
				if (formerTargets.remove(targetUUID) && previous != null) {
					// the rewind that took the turn back can be taken back too
					formerTargets.add(previous);
				}
			}
			if (target instanceof LivingEntity newTargetLiving) {
				StandEffectsTarget targetEffects = StandEffectsTarget.getList(newTargetLiving);
				if (targetEffects != null) {
					targetEffects.addEffectTargetedBy(this);
				}
				this.targetLiving = newTargetLiving;
			}
			else {
				this.targetLiving = null;
			}

			if (!level.isClientSide()) {
				PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, TrEntityCustomEffectsPacket.updateTarget(this));
			}
		}
	}
	
	public int getTargetEntityId() {
		return Optional.ofNullable(this.getTarget()).map(Entity::getId).orElse(-1);
	}

	@Override
	public void onStop() {
		if (deniedBeforeStart) {
			return;
		}
		try (var scope = effectScope()) {
			stopScoped();
		}
	}

	private boolean targetDenied(@Nullable Entity candidate) {
		return candidate != null && PowerEffectImmunity.isProtected(candidate)
				&& PowerEffectImmunity.resolve(queryOn(candidate)) != Verdict.PASS;
	}

	private boolean isProof(@Nullable Entity candidate) {
		return candidate != null && PowerEffectImmunity.isProtected(candidate)
				&& PowerEffectImmunity.test(queryOn(candidate)) != Verdict.PASS;
	}

	private Query queryOn(Entity candidate) {
		return new Query(candidate, getStandUser(), PowerClass.STAND, effectType.registryKey, Kind.STATE,
				helpsTarget() ? Intent.BENEFICIAL : Intent.HARMFUL, false, null);
	}

	@Nullable
	private PowerAbilityScope.Scope effectScope() {
		return PowerAbilityScope.open(getStandUser(), PowerClass.STAND, effectType.registryKey, null);
	}

	private void stopScoped() {
		if (targetLiving != null) {
			StandEffectsTarget targetEffects = StandEffectsTarget.getList(targetLiving);
			if (targetEffects != null) {
				targetEffects.removeEffectTargetedBy(this);
			}
		}
		super.onStop();
	}

	protected abstract void start();
	protected abstract void tick();
	protected abstract void stop();
	
	protected boolean shouldClearTarget(Entity target, @Nullable LivingEntity targetLiving) {
		return targetLiving != null && targetLiving.isDeadOrDying();
	}

	@Override
	public void syncWithUserOnly(ServerPlayer user) {
		super.syncWithUserOnly(user);
		updateTarget(user.level());
	}

	@Override
	public void syncWithTrackingOrUser(ServerPlayer user) {
		super.syncWithTrackingOrUser(user);
	}

	@Override
	public void writeAdditionalPacketData(FriendlyByteBuf buf, boolean sendingToUser) {
		buf.writeInt(getTargetEntityId());
	}

	@Override
	public void readAdditionalPacketData(FriendlyByteBuf buf, boolean clientIsUser) {
		int targetEntityId = buf.readInt();
		if (targetEntityId != -1) {
			this.withTargetEntityId(targetEntityId);
			this.updateTarget(entity.level());
		}
	}

	@Override
	protected void writeAdditionalSaveData(CompoundTag nbt) {
		if (targetUUID != null) {
			nbt.putUUID("Target", targetUUID);
		}
		if (!formerTargets.isEmpty()) {
			nbt.put(FORMER_TARGETS, UUIDUtil.CODEC.listOf().encodeStart(NbtOps.INSTANCE, formerTargets).getOrThrow());
		}
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag nbt) {
		if (nbt.hasUUID("Target")) {
			this.targetUUID = nbt.getUUID("Target");
		}
		formerTargets.clear();
		if (nbt.contains(FORMER_TARGETS)) {
			UUIDUtil.CODEC.listOf().parse(NbtOps.INSTANCE, nbt.get(FORMER_TARGETS)).result().ifPresent(formerTargets::addAll);
		}
	}
}
