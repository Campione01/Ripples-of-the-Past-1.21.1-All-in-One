package rotp.core.subsystems.entity_puppetcontrol;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.client.ClientProxy;
import rotp.core.entityattachment.ComponentUtil;
import rotp.core.entityattachment.SynchronizableEntityData;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityController;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayer;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.network.PacketDistributor;

public class EntityComponentController implements TickingEntityData, SynchronizableEntityData {
	/** The client controller of a creature's body, moved, turned and made to act by its user ({@link SteeredMob}). */
	public static final String TYPE_MOB = "mob";
	/**
	 * The client controller of another player's body: its user only looks and presses the buttons ({@link SteeredPlayer}),
	 * that player's own client makes the steps.
	 */
	public static final String TYPE_PLAYER = "player";

	public final Entity thisEntity;
	@Nullable private LivingEntity controllingEntity;
	@Nullable private Entity controlTarget;
	private boolean standControl;
	public String controllerType;
	@Nullable private SteeredMob steeredMob;
	@Nullable private SteeredPlayer steeredPlayer;
	
	public EntityComponentController(Entity entity) {
		this.thisEntity = entity;
		addSynchronization(entity);
		addTicking(entity);
	}
	
	
	@Nullable
	public static Entity getControlTarget(LivingEntity controllerEntity) {
		EntityComponentController component = ComponentUtil.getExistingDataOrNull(controllerEntity, ModDataAttachmentTypes.CONTROLLER);
		return component != null ? component.controlTarget : null;
	}
	
	@Nullable
	public static EntityComponentController getCurrentController(Entity targetEntity) {
		EntityComponentController component = ComponentUtil.getExistingDataOrNull(targetEntity, ModDataAttachmentTypes.CONTROLLER);
		return component != null && component.controllingEntity != null ? component : null;
	}

	public boolean isStandControl() {
		return standControl;
	}

	/** What the steering of this creature keeps while somebody holds its reins; null for any other body. */
	@Nullable
	public SteeredMob getSteeredMob() {
		return steeredMob;
	}

	/** Likewise for a player's body; null for any other, and on a client. */
	@Nullable
	public SteeredPlayer getSteeredPlayer() {
		return steeredPlayer;
	}
		

	@Override
	public void tick() {
		if (steeredMob != null) {
			steeredMob.tick();
		}
		if (steeredPlayer != null) {
			steeredPlayer.tick();
		}

		if (controlTarget != null) {
			// the reins do not reach into another world
			if (!controlTarget.isAlive() || controlTarget.level() != thisEntity.level()) {
				this.stopControlling();
				if (thisEntity.level().isClientSide() && thisEntity == ClientProxy.getClientPlayer()) {
					ClientEntityController.setInstance(null);
				}
			}
		}
		
		if (controllingEntity != null) {
			if (!controllingEntity.isAlive()) {
				EntityComponentController controllerComponent = controllingEntity.getData(ModDataAttachmentTypes.CONTROLLER);
				controllerComponent.stopControlling();
			}
		}
	}
	
	
	// TODO sync when the target entity is being newly tracked by another player
	public void setControlTarget(@Nullable Entity controlTarget, @Nullable String clientControllerType) {
		assignControlTarget(controlTarget, clientControllerType);
	}

	/**
	 * Takes the reins of a body, or says that they were refused: the body is immune, stands in another world, or another
	 * living being steers it. Refused, nothing has changed. Server thread.
	 *
	 * @param clientControllerType which controller the controller's client gets, {@link #TYPE_MOB} for a creature, {@link
	 *                             #TYPE_PLAYER} for a player
	 */
	public static boolean tryControl(LivingEntity controller, Entity target, String clientControllerType) {
		EntityComponentController current = getCurrentController(target);
		LivingEntity holder = current != null ? current.controllingEntity : null;
		if (target.level() != controller.level() || holder != null && holder != controller && holder.isAlive()) {
			return false;
		}
		return controller.getData(ModDataAttachmentTypes.CONTROLLER.get()).assignControlTarget(target, clientControllerType);
	}

	private boolean assignControlTarget(@Nullable Entity controlTarget, @Nullable String clientControllerType) {
		if (thisEntity instanceof LivingEntity controllingEntity) {
			if (!thisEntity.level().isClientSide() && controlTarget != null && PowerEffectImmunity.isProtected(controlTarget)
					&& refusesControl(controlTarget, controllingEntity)) {
				return false;
			}
			EntityComponentController previous = this.controlTarget == controlTarget && controlTarget != null
					? getCurrentController(controlTarget) : null;
			boolean previousStandControl = previous != null && previous.controllingEntity == controllingEntity && previous.standControl;
			if (this.controlTarget != null) {
				EntityComponentController prevTargetComponent = this.controlTarget.getData(ModDataAttachmentTypes.CONTROLLER.get());
				prevTargetComponent.clearControllingEntity();
				if (!thisEntity.level().isClientSide()) {
					PacketDistributor.sendToPlayersTrackingEntityAndSelf(this.controlTarget, new SetClientControllerPacket(
							this.controlTarget.getId(), -1, Optional.empty()));
				}
			}
			
			if (controlTarget != null) {
				EntityComponentController newTargetComponent = controlTarget.getData(ModDataAttachmentTypes.CONTROLLER.get());
				newTargetComponent.controllingEntity = controllingEntity;
				newTargetComponent.controllerType = clientControllerType;
				var scope = PowerAbilityScope.current();
				newTargetComponent.standControl = scope != null && scope.user() == StandUtil.getStandUser(controllingEntity)
						? scope.powerClass() == PowerClass.STAND : previousStandControl || controllingEntity instanceof StandEntity;
				newTargetComponent.beginSteering(controllingEntity);
				if (!thisEntity.level().isClientSide()) {
					PacketDistributor.sendToPlayersTrackingEntityAndSelf(controlTarget, new SetClientControllerPacket(
							controlTarget.getId(), thisEntity.getId(), Optional.ofNullable(clientControllerType)));
				}
			}
			else if (thisEntity instanceof ServerPlayer thisPlayer) {
				PacketDistributor.sendToPlayer(thisPlayer, new SetClientControllerPacket(
						-1, thisEntity.getId(), Optional.ofNullable(clientControllerType)));
			}
			
			
			this.controlTarget = controlTarget;
			this.controllerType = clientControllerType;
			return true;
		}
		return false;
	}

	private void beginSteering(LivingEntity steering) {
		endSteering();
		if (TYPE_MOB.equals(controllerType) && thisEntity instanceof Mob mob) {
			steeredMob = new SteeredMob(mob, steering);
			steeredMob.begin();
		}
		else if (TYPE_PLAYER.equals(controllerType) && thisEntity instanceof ServerPlayer body && steering instanceof ServerPlayer guide) {
			steeredPlayer = new SteeredPlayer(body, guide);
		}
	}

	private void endSteering() {
		SteeredMob endedMob = steeredMob;
		SteeredPlayer endedPlayer = steeredPlayer;
		steeredMob = null;
		steeredPlayer = null;
		if (endedMob != null) {
			endedMob.end();
		}
		if (endedPlayer != null) {
			endedPlayer.end();
		}
	}
	
	public void stopControlling() {
		setControlTarget(null, null);
	}

	private static boolean refusesControl(Entity target, LivingEntity controller) {
		LivingEntity user = StandUtil.getStandUser(controller);
		var scope = PowerAbilityScope.current();
		if (controller instanceof StandEntity stand && (scope == null || scope.user() != user)) {
			return PowerEffectImmunity.resolve(new Query(target, user, PowerClass.STAND, stand.getStandType(),
					Kind.CONTROL, PowerEffectImmunity.Intent.HARMFUL, false, stand)) != PowerEffectImmunity.Verdict.PASS;
		}
		return PowerEffectImmunity.isImmune(target, user, Kind.CONTROL);
	}

	public void clearControllingEntity() {
		endSteering();
		this.controllingEntity = null;
		this.controllerType = null;
		this.standControl = false;
	}

	public static void clearControllerForTarget(@Nullable Entity targetEntity) {
		if (targetEntity == null) {
			return;
		}
		EntityComponentController component = ComponentUtil.getExistingDataOrNull(targetEntity, ModDataAttachmentTypes.CONTROLLER);
		if (component != null) {
			component.clearControllingEntity();
		}
		if (targetEntity.level().isClientSide() && ClientEntityController.isBeingControlledByClient(targetEntity)) {
			ClientEntityController.setInstance(null);
		}
	}

	@Override
	public void syncToTracking(ServerPlayer trackingPlayer) {
		if (!thisEntity.level().isClientSide() && controllingEntity != null) {
			PacketDistributor.sendToPlayer(trackingPlayer, new SetClientControllerPacket(
					thisEntity.getId(), controllingEntity.getId(), Optional.ofNullable(controllerType)));
			if (steeredMob != null) {
				steeredMob.onSeenBy(trackingPlayer);
			}
			if (steeredPlayer != null) {
				steeredPlayer.onSeenBy(trackingPlayer);
			}
		}
	}
	
	
	public static void setControlTarget(LivingEntity controllingEntity, @Nullable Entity targetEntity, @Nullable String setOnClientType) {
		if (targetEntity != null) {
			EntityComponentController component = controllingEntity.getData(ModDataAttachmentTypes.CONTROLLER.get());
			component.setControlTarget(targetEntity, setOnClientType);
		}
		else {
			EntityComponentController component = ComponentUtil.getExistingDataOrNull(controllingEntity, ModDataAttachmentTypes.CONTROLLER);
			if (component != null) {
				component.stopControlling();
			}
		}
	}
	
	
	@Nullable
	public LivingEntity getControllingEntity() {
		return controllingEntity;
	}
	
	@Nullable
	public Entity getControlTarget() {
		return controlTarget;
	}
	
	/** Whether the body neither thinks nor moves by itself meanwhile; a player's goes on by its own player's client. */
	public boolean suppressControlledEntity() {
		return !TYPE_PLAYER.equals(controllerType);
	}

}
