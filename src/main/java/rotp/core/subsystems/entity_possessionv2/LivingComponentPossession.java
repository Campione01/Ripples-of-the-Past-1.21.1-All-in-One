package rotp.core.subsystems.entity_possessionv2;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.core.JojoMod;
import rotp.core.entityattachment.SynchronizableEntityData;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.impl.powers.pillarman.PillarmanPowerType;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public class LivingComponentPossession implements TickingEntityData, SynchronizableEntityData {
	public static final String PILLARMAN_HIDE_IN_ENTITY = "pillarman_hide_in_entity";
	public static final String ANGELO_ROCK = "angelo_rock";
	// A rock that was only unloaded may be loaded back within this many ticks (a chunk's entities are read after the chunk);
	// past that the player is let out rather than kept in a rock that is nowhere.
	private static final int ROCK_RELOAD_WAIT_TICKS = 200;
	// 1.16 broke the player as soon as the rock's UUID found nothing; here its chunk must also have shown nothing this long.
	private static final int ROCK_ABSENT_GRACE_TICKS = 10;
	// 1.16 PlayerEntityMixin saved the possessed UUID and the game mode before it, and the context of the possession
	private static final String TAG_POSSESSED = "Possessed";
	private static final String TAG_PREV_GAME_MODE = "PossessPrevMode";
	private static final String TAG_TYPE = "PossessType";

	/**
	 * A player saved while possessing is saved with the UUID of what holds him and loads waiting for it. Nothing else is
	 * saved; an attachment copy gives a player cloned from another no possession, and {@link CloneEvents} hands the seal on
	 * to the new object of a player the game replaces. A load onto an entity that is in a level already (a snapshot put
	 * back, a rewind) leaves its possession as it is: it is a live link to its target, not state to put back, and a second
	 * instance would leave the first one in the target's list.
	 */
	public static final IAttachmentSerializer<CompoundTag, LivingComponentPossession> SERIALIZER = new IAttachmentSerializer<>() {
		@Override
		public LivingComponentPossession read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider provider) {
			if (!(holder instanceof Entity entity)) {
				throw new IllegalArgumentException("A possession belongs to an entity, not " + holder);
			}
			if (entity.isAddedToLevel()) {
				LivingComponentPossession live = entity.getExistingDataOrNull(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
				return live != null ? live : new LivingComponentPossession(entity);
			}
			LivingComponentPossession possession = new LivingComponentPossession(entity);
			possession.loadPossessed(tag);
			return possession;
		}

		@Nullable
		@Override
		public CompoundTag write(LivingComponentPossession possession, HolderLookup.Provider provider) {
			return possession.savePossessed();
		}
	};

	private final Entity thisEntity;
	private Set<LivingComponentPossession> possessingEntities = new HashSet<>();
	private Entity possessTarget = null;
	private Optional<GameType> prePossessGameMode = Optional.empty();
	public String possessionType;
	private boolean standPossession;
	// Only a new Variation press leaves the possession.
	private boolean variationWasDown;
	// server: death type when a player leaves an Angelo rock (null = rock_broken)
	@Nullable private ResourceKey<DamageType> rockReleaseDeath;
	// server: ticks the player's Angelo rock has been out of the level without being broken
	private int rockMissingTicks;
	// server: leave an Angelo rock without dying, because the rock is gone and nothing broke it
	private boolean spareOnRockRelease;
	// server: the target of a player who was saved possessing, until the level has it again after he is loaded
	@Nullable private UUID awaitedTarget;
	// server: where such a player is held while he waits, which is where he was saved
	@Nullable private Vec3 awaitedAt;

	public LivingComponentPossession(Entity entity) {
		this.thisEntity = entity;
		addTicking(entity);
		addSynchronization(entity);
	}

	private void loadPossessed(CompoundTag tag) {
		if (!(thisEntity instanceof ServerPlayer) || !tag.hasUUID(TAG_POSSESSED)) {
			return;
		}
		Optional<GameType> preGameMode = Optional.ofNullable(GameType.byName(tag.getString(TAG_PREV_GAME_MODE), null));
		if (preGameMode.isEmpty()) {
			return;
		}
		awaitedTarget = tag.getUUID(TAG_POSSESSED);
		prePossessGameMode = preGameMode;
		possessionType = tag.contains(TAG_TYPE, Tag.TAG_STRING) ? tag.getString(TAG_TYPE) : null;
	}

	@Nullable
	private CompoundTag savePossessed() {
		UUID target = possessTarget != null ? possessTarget.getUUID() : awaitedTarget;
		if (target == null || !(thisEntity instanceof ServerPlayer) || prePossessGameMode.isEmpty()) {
			return null;
		}
		CompoundTag tag = new CompoundTag();
		tag.putUUID(TAG_POSSESSED, target);
		tag.putString(TAG_PREV_GAME_MODE, prePossessGameMode.get().getName());
		if (possessionType != null) {
			tag.putString(TAG_TYPE, possessionType);
		}
		return tag;
	}


	@Nullable
	public static Entity getEntityPossessedBy(Entity possessing) {
		AttachmentType<LivingComponentPossession> type = ModDataAttachmentTypes.ENTITY_POSSESSION.get();
		if (!possessing.hasData(type)) return null;
		
		LivingComponentPossession possessing_ = possessing.getData(type);
		return possessing_.possessTarget;
	}
	
	public static boolean isPossessingSomeone(Entity entity) {
		return getEntityPossessedBy(entity) != null;
	}

	/** Possessing someone, or loaded as saved while possessing and still waiting for the level to have the target again. */
	public static boolean isHeldByPossession(Entity entity) {
		AttachmentType<LivingComponentPossession> type = ModDataAttachmentTypes.ENTITY_POSSESSION.get();
		if (!entity.hasData(type)) return false;

		return entity.getData(type).isHeld();
	}

	private boolean isHeld() {
		return possessTarget != null || awaitedTarget != null;
	}

	public static Optional<GameType> getActualGameModeWhilePossessing(Player player) {
		AttachmentType<LivingComponentPossession> type = ModDataAttachmentTypes.ENTITY_POSSESSION.get();
		if (!player.hasData(type)) {
			return Optional.empty();
		}
		LivingComponentPossession data = player.getData(type);
		return data.possessTarget != null ? data.prePossessGameMode : Optional.empty();
	}
	
	@Nullable
	public static Set<LivingComponentPossession> getEntitiesPossessing(Entity target) {
		AttachmentType<LivingComponentPossession> type = ModDataAttachmentTypes.ENTITY_POSSESSION.get();
		if (!target.hasData(type)) return null;
		
		LivingComponentPossession target_ = target.getData(type);
		return target_.possessingEntities;
	}
	
	
	@Override
	public void tick() {
		// 1.16 followed the possessed entity in ServerPlayer.tick, which a player stopped in time skipped
		if (TimeStopState.shouldFreezeOnServer(thisEntity)) {
			return;
		}
		if (possessTarget != null) {
			if (!possessTarget.isAlive()) {
				RemovedTarget verdict = judgeRemovedTarget();
				if (verdict == RemovedTarget.BROKEN) {
					this.setPossessionTarget(null, null);
				}
				else if (verdict == RemovedTarget.SPARE) {
					releaseSpared();
				}
			}
			else if (!thisEntity.level().isClientSide() && thisEntity instanceof ServerPlayer serverPlayer) {
				keepServerPlayerInPossessionGameMode(serverPlayer);
				if (variationPressed(serverPlayer) && PILLARMAN_HIDE_IN_ENTITY.equals(possessionType)) {
					stopPossession();
				}
			}
		}
		else if (awaitedTarget != null) {
			tickAwaitedTarget();
		}

		updatePosition();
	}
	
	public void updatePosition() {
		if (possessTarget != null) {
			thisEntity.noPhysics = true;
			thisEntity.setOnGround(false);
			thisEntity.fallDistance = 0;
			
			thisEntity.absMoveTo(
					possessTarget.getX(), 
					possessTarget.getY(), 
					possessTarget.getZ(), 
					possessTarget.getYRot(), 
					possessTarget.getXRot());
			thisEntity.xRotO = possessTarget.xRotO;
			thisEntity.yRotO = possessTarget.yRotO;
			LivingEntity thisAsLiving = (LivingEntity) thisEntity;
			if (possessTarget instanceof LivingEntity livingTarget) {
				thisAsLiving.yHeadRot = livingTarget.yHeadRot;
				thisAsLiving.yBodyRot = livingTarget.yBodyRot;
				thisAsLiving.yHeadRotO = livingTarget.yHeadRotO;
				thisAsLiving.yBodyRotO = livingTarget.yBodyRotO;
			}
			else {
				thisAsLiving.yHeadRot = thisAsLiving.getYRot();
				thisAsLiving.yBodyRot = thisAsLiving.getYRot();
			}
			
			if (thisEntity instanceof ServerPlayer serverPlayer) {
				serverPlayer.serverLevel().getChunkSource().move(serverPlayer);
			}
		}
	}
	
	private enum RemovedTarget { BROKEN, HOLD, SPARE }

	// UC-D26: a removed Angelo rock breaks its player only if it was killed or discarded. One that was merely unloaded comes
	// back under its UUID as another instance (1.16 looked the rock up by UUID on every tick), so the seal follows it, or
	// waits for the level to load it; 1.16 had no wait and killed the player at the first miss.
	private RemovedTarget judgeRemovedTarget() {
		if (!(possessTarget instanceof AngeloRockEntity rock) || !(thisEntity instanceof ServerPlayer player)
				|| !player.isAlive()) {
			AngeloRockExitLog.instanceGone(thisEntity, possessTarget);
			return RemovedTarget.BROKEN;
		}
		ServerLevel level = player.serverLevel();
		if (rockMissingTicks == 0) {
			AngeloRockExitLog.instanceGone(player, rock);
		}
		if (level.getEntity(rock.getUUID()) instanceof AngeloRockEntity next && next.isAlive()) {
			carryOverTo(player, rock, next);
			return RemovedTarget.HOLD;
		}
		return judgeAbsence(level, rock.getRemovalReason(), rock.chunkPosition());
	}

	// What an absent target means: for a rock removed under its player, and for one a loaded player has not found yet
	private RemovedTarget judgeAbsence(ServerLevel level, @Nullable Entity.RemovalReason reason, ChunkPos stood) {
		if (reason == null || reason.shouldDestroy()) {
			return RemovedTarget.BROKEN;
		}
		// a rock that went to another level cannot be followed
		if (reason == Entity.RemovalReason.CHANGED_DIMENSION || rockMissingTicks >= ROCK_RELOAD_WAIT_TICKS) {
			return RemovedTarget.SPARE;
		}
		if (rockMissingTicks >= ROCK_ABSENT_GRACE_TICKS && entitiesLoadedAt(level, stood)) {
			return RemovedTarget.BROKEN;
		}
		rockMissingTicks++;
		return RemovedTarget.HOLD;
	}

	// only non-loading queries: the rock is believed gone where the level has the chunk and has read its entities
	private static boolean entitiesLoadedAt(ServerLevel level, ChunkPos chunk) {
		return level.getChunkSource().hasChunk(chunk.x, chunk.z) && level.areEntitiesLoaded(chunk.toLong());
	}

	// The seal itself stays as it was (game mode, type, Stand flag); only the entity it points at changes. The player is
	// at the rock already and updatePosition keeps him there, so no teleport.
	private void carryOverTo(ServerPlayer player, AngeloRockEntity gone, AngeloRockEntity next) {
		AngeloRockExitLog.rebound(player, gone, next, rockMissingTicks);
		moveSealTo(player, gone, next);
	}

	// A player loaded as saved possessing has his target again: the seal is back as it was saved. What he gets back on
	// leaving is the game mode saved with it, also where the login forced another one.
	private void bindAwaitedTarget(ServerPlayer player, Entity target) {
		if (target instanceof AngeloRockEntity rock) {
			AngeloRockExitLog.rebound(player, null, rock, rockMissingTicks);
		}
		awaitedTarget = null;
		awaitedAt = null;
		startServerPlayerPossessionGameMode(player);
		variationWasDown = StandManualInput.isShiftHeld(player);
		moveSealTo(player, null, target);
	}

	private void moveSealTo(ServerPlayer player, @Nullable Entity gone, Entity next) {
		if (gone != null) {
			gone.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).possessingEntities.remove(this);
		}
		next.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).possessingEntities.add(this);
		this.possessTarget = next;
		this.rockMissingTicks = 0;
		broadcastPossessionUpdate(next, player.getId(), next.getId(), possessionType, prePossessGameMode);
		PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
				new TrPossessEntityPacket(player.getId(), next.getId(), possessionType, prePossessGameMode));
		player.connection.send(new ClientboundSetCameraPacket(next));
	}

	// A player is saved with the UUID of what holds him, and the level has it again some ticks after he is loaded (a chunk's
	// entities are read after the chunk). Until then he is held where he was saved, as a rock removed under its player is
	// waited for, and what the absence means is the same.
	private void tickAwaitedTarget() {
		if (!(thisEntity instanceof ServerPlayer player)) {
			awaitedTarget = null;
			return;
		}
		if (!player.isAlive()) {
			stopPossession();
			return;
		}
		if (awaitedAt == null) {
			awaitedAt = player.position();
			AngeloRockExitLog.awaited(player, awaitedTarget, possessionType, prePossessGameMode);
		}
		if (player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
			player.setGameMode(GameType.SPECTATOR);
		}
		player.absMoveTo(awaitedAt.x, awaitedAt.y, awaitedAt.z, player.getYRot(), player.getXRot());
		ServerLevel level = player.serverLevel();
		Entity target = level.getEntity(awaitedTarget);
		if (target != null && target != player && target.isAlive()) {
			bindAwaitedTarget(player, target);
			return;
		}
		RemovedTarget verdict = judgeAbsence(level, Entity.RemovalReason.UNLOADED_WITH_PLAYER, player.chunkPosition());
		if (verdict == RemovedTarget.BROKEN) {
			stopPossession();
		}
		else if (verdict == RemovedTarget.SPARE) {
			releaseSpared();
		}
	}

	private void releaseSpared() {
		spareOnRockRelease = true;
		try {
			stopPossession();
		}
		finally {
			spareOnRockRelease = false;
		}
	}

	// His object is replaced by a new one, and the target no longer lists the old one. The new object in the level he was in
	// is held by the target as a player loaded as sealed is, looked up by its UUID; one made after a death or in another
	// level cannot be, and gets the game mode he had before the seal, so that nobody is left a spectator without a seal.
	private void passOn(ServerPlayer fresh, boolean wasDeath) {
		UUID target = possessTarget != null ? possessTarget.getUUID() : awaitedTarget;
		if (possessTarget != null) {
			LivingComponentPossession listed = possessTarget.getExistingDataOrNull(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
			if (listed != null) {
				listed.possessingEntities.remove(this);
			}
		}
		LivingComponentPossession kept = fresh.getExistingDataOrNull(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
		if (kept != null && kept.isHeld()) {
			return;
		}
		if (!wasDeath && prePossessGameMode.isPresent() && fresh.level().dimension().equals(thisEntity.level().dimension())) {
			LivingComponentPossession next = new LivingComponentPossession(fresh);
			next.awaitedTarget = target;
			next.prePossessGameMode = prePossessGameMode;
			next.possessionType = possessionType;
			next.standPossession = standPossession;
			fresh.setData(ModDataAttachmentTypes.ENTITY_POSSESSION.get(), next);
		}
		else {
			prePossessGameMode.ifPresent(fresh::setGameMode);
		}
	}

	public static void setPossessionTarget(LivingEntity possessing, @Nullable Entity target, @Nullable String possessionType) {
		LivingComponentPossession data =  possessing.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
		data.setPossessionTarget(target, possessionType);
	}

	public static void setPossessionTargetFromPacket(LivingEntity possessing, @Nullable Entity target,
			@Nullable String possessionType, Optional<GameType> prePossessGameMode) {
		LivingComponentPossession data = possessing.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
		data.setPossessionTarget(target, possessionType, prePossessGameMode);
	}
	
	public void stopPossession() {
		setPossessionTarget(null, null);
	}

	public Entity getPossessor() {
		return thisEntity;
	}

	public boolean isStandPossession() {
		return standPossession;
	}

	private boolean refusesPossession(Entity target, @Nullable String possessionType) {
		LivingEntity user = StandNullificationEvent.standUserOf(thisEntity);
		var scope = PowerAbilityScope.current();
		if (scope != null && (user == null || scope.user() == user)) {
			return PowerEffectImmunity.resolve(new Query(target, scope.user(), scope.powerClass(), scope.sourceId(),
					Kind.CONTROL, PowerEffectImmunity.Intent.HARMFUL, false, thisEntity)) != PowerEffectImmunity.Verdict.PASS;
		}
		if (thisEntity instanceof StandEntity stand) {
			return PowerEffectImmunity.resolve(new Query(target, user, PowerClass.STAND, stand.getStandType(),
					Kind.CONTROL, PowerEffectImmunity.Intent.HARMFUL, false, stand)) != PowerEffectImmunity.Verdict.PASS;
		}
		if (user != null && PILLARMAN_HIDE_IN_ENTITY.equals(possessionType)) {
			return PowerEffectImmunity.resolve(new Query(target, user, PowerClass.PLAYER_POWER,
					PillarmanPowerType.PILLAR_MAN_HIDE_IN_ENTITY.getId(), Kind.CONTROL,
					PowerEffectImmunity.Intent.HARMFUL, false, thisEntity)) != PowerEffectImmunity.Verdict.PASS;
		}
		return user != null && PowerEffectImmunity.isImmune(target, user, Kind.CONTROL);
	}

	// Angelo rock Respawn button: leave the rock and die as rock_respawn instead of rock_broken
	public static void respawnFromAngeloRock(ServerPlayer player) {
		LivingComponentPossession data = player.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
		data.rockReleaseDeath = ModDamageTypes.ROCK_RESPAWN;
		try {
			data.stopPossession();
		}
		finally {
			data.rockReleaseDeath = null;
		}
	}

	private boolean variationPressed(ServerPlayer player) {
		boolean down = StandManualInput.isShiftHeld(player);
		boolean pressed = down && !variationWasDown;
		variationWasDown = down;
		return pressed;
	}
	
	public void setPossessionTarget(@Nullable Entity target, @Nullable String possessionType) {
		setPossessionTarget(target, possessionType, null);
	}

	/**
	 * Goes into the target, or says that it was refused: the target is immune. Refused, nothing has changed. Server thread.
	 */
	public static boolean tryPossess(LivingEntity possessing, Entity target, String possessionType) {
		return possessing.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get())
				.setPossessionTarget(target, possessionType, null);
	}

	private boolean setPossessionTarget(@Nullable Entity target, @Nullable String possessionType,
			@Nullable Optional<GameType> syncedPrePossessGameMode) {
		while (target instanceof PartEntity<?> partEntity) target = partEntity.getParent();
		if (!thisEntity.level().isClientSide() && target != null
				&& PowerEffectImmunity.isProtected(target) && refusesPossession(target, possessionType)) {
			return false;
		}
		Entity prevTarget = this.possessTarget;
		UUID awaited = this.awaitedTarget;
		String prevType = this.possessionType;
		int waitedForRock = this.rockMissingTicks;
		this.rockMissingTicks = 0;
		this.awaitedTarget = null;
		this.awaitedAt = null;
		if (thisEntity.level().isClientSide()) {
			this.prePossessGameMode = syncedPrePossessGameMode != null ? syncedPrePossessGameMode : Optional.empty();
		}
		else if (thisEntity instanceof ServerPlayer serverPlayer) {
			if (target != null) {
				startServerPlayerPossessionGameMode(serverPlayer);
				variationWasDown = StandManualInput.isShiftHeld(serverPlayer);
			}
			else if (this.possessTarget != null || awaited != null) {
				restoreServerPlayerGameMode(serverPlayer);
			}
		}

		if (this.possessTarget != target) {
			if (this.possessTarget != null) {
				LivingComponentPossession oldTargetData = this.possessTarget.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
				oldTargetData.possessingEntities.remove(this);
				broadcastPossessionUpdate(this.possessTarget, this.thisEntity.getId(), 0, possessionType, Optional.empty());
			}

			if (target != null) {
				LivingComponentPossession newTargetData = target.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
				newTargetData.possessingEntities.add(this);
				broadcastPossessionUpdate(target, this.thisEntity.getId(), target.getId(), possessionType, prePossessGameMode);
			}
		}
		
		this.possessTarget = target;
		this.possessionType = possessionType;
		if (target == null) {
			standPossession = false;
		}
		else if (target != prevTarget) {
			var scope = PowerAbilityScope.current();
			standPossession = !PILLARMAN_HIDE_IN_ENTITY.equals(possessionType)
					&& (scope != null && scope.user() == StandNullificationEvent.standUserOf(thisEntity)
							? scope.powerClass() == PowerClass.STAND : thisEntity instanceof StandEntity);
		}
		if (!thisEntity.level().isClientSide()) {
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(thisEntity, new TrPossessEntityPacket(
					thisEntity.getId(), possessTarget != null ? possessTarget.getId() : 0, possessionType, prePossessGameMode));
		}
		
		if (target != null) {
			thisEntity.stopRiding();
			
			if (thisEntity.level() instanceof ServerLevel serverLevel) {
				thisEntity.teleportTo(serverLevel, 
						target.getX(), target.getY(), target.getZ(), 
						Set.of(), target.getYRot(), target.getXRot());
				if (thisEntity instanceof ServerPlayer serverPlayer) {
					serverLevel.getChunkSource().move(serverPlayer);
					serverPlayer.connection.send(new ClientboundSetCameraPacket(target));
					serverPlayer.connection.resetPosition();
				}
			}
		}
		else {
			thisEntity.noPhysics = false;
			if (thisEntity instanceof ServerPlayer serverPlayer) {
				serverPlayer.connection.send(new ClientboundSetCameraPacket(serverPlayer));
				if (prevTarget instanceof AngeloRockEntity rock) {
					releaseFromRock(serverPlayer, rock.getUUID(), rock, waitedForRock);
				}
				else if (awaited != null && ANGELO_ROCK.equals(prevType)) {
					releaseFromRock(serverPlayer, awaited, null, waitedForRock);
				}
			}
		}
		return true;
	}

	// 1.16 PlayerEntityMixin: leaving an Angelo rock kills a still-alive player (game mode already restored); the rock
	// is not known for a player who was loaded as sealed and whose rock never came
	private void releaseFromRock(ServerPlayer player, UUID rockId, @Nullable AngeloRockEntity rock, int waitedTicks) {
		ResourceKey<DamageType> death = null;
		if (!spareOnRockRelease) {
			death = rockReleaseDeath != null ? rockReleaseDeath : ModDamageTypes.ROCK_BROKEN;
		}
		AngeloRockExitLog.released(player, rockId, rock, death, waitedTicks);
		if (death != null && player.isAlive()) {
			player.invulnerableTime = 0;
			player.hurt(DamageUtil.make(player.level(), death), Float.MAX_VALUE);
		}
	}

	private void startServerPlayerPossessionGameMode(ServerPlayer serverPlayer) {
		if (prePossessGameMode.isEmpty()) {
			prePossessGameMode = Optional.of(serverPlayer.gameMode.getGameModeForPlayer());
		}
		if (serverPlayer.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
			serverPlayer.setGameMode(GameType.SPECTATOR);
		}
	}

	private void keepServerPlayerInPossessionGameMode(ServerPlayer serverPlayer) {
		GameType currentGameMode = serverPlayer.gameMode.getGameModeForPlayer();
		if (currentGameMode != GameType.SPECTATOR) {
			prePossessGameMode = Optional.of(currentGameMode);
			serverPlayer.setGameMode(GameType.SPECTATOR);
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(thisEntity, new TrPossessEntityPacket(
					thisEntity.getId(), possessTarget.getId(), possessionType, prePossessGameMode));
		}
	}

	private void restoreServerPlayerGameMode(ServerPlayer serverPlayer) {
		prePossessGameMode.ifPresent(serverPlayer::setGameMode);
		prePossessGameMode = Optional.empty();
	}
	
	@Override
	public void syncToTracking(ServerPlayer trackingPlayer) {
		if (possessTarget != null) {
			PacketDistributor.sendToPlayer(trackingPlayer, new TrPossessEntityPacket(
					thisEntity.getId(), possessTarget.getId(), possessionType, prePossessGameMode));
		}
		for (LivingComponentPossession possessor : possessingEntities) {
			if (possessor.thisEntity != null && possessor.thisEntity.isAlive()) {
				PacketDistributor.sendToPlayer(trackingPlayer, new TrPossessEntityPacket(
						possessor.thisEntity.getId(), thisEntity.getId(), possessor.possessionType,
						possessor.prePossessGameMode));
				// a player who logged in possessing may have been bound before his client had this entity,
				// which then ignored the camera packet
				if (possessor.thisEntity == trackingPlayer) {
					trackingPlayer.connection.send(new ClientboundSetCameraPacket(thisEntity));
				}
			}
		}
	}

	// 1.16 beforeLivingDeath (jojoOnPossessingDead): a dying possessor leaves its target, so the restored game mode
	// is what respawn copies. LOWEST and not receiveCanceled: cheat death / Angelo rock sealing keep the possession.
	@EventBusSubscriber(modid = JojoMod.MOD_ID)
	public static final class DeathEvents {
		private DeathEvents() {}

		// In an Angelo Rock the sealed player is the possessor. Undoing the seal must not count as breaking it.
		@SubscribeEvent
		static void onStandHarm(StandNullificationEvent.Others event) {
			if (event.sparesHelp() && event.getTarget() instanceof ServerPlayer player) {
				var held = player.getExistingDataOrNull(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
				if (held != null && ANGELO_ROCK.equals(held.possessionType)) {
					held.releaseSpared();
				}
			}
		}

		@SubscribeEvent(priority = EventPriority.LOWEST)
		public static void onPossessorDeath(LivingDeathEvent event) {
			LivingEntity dead = event.getEntity();
			if (!dead.level().isClientSide() && isHeldByPossession(dead)) {
				// a rock possessor is no longer alive here, so releaseFromRock does not hit it again
				dead.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).stopPossession();
			}
		}
	}

	// A player the game replaces by a new object (a rewind of history, the way back from the End) keeps his seal. LOWEST: after
	// the attachment copy and every other clone listener, so that what the new object has by then is what is judged.
	@EventBusSubscriber(modid = JojoMod.MOD_ID)
	public static final class CloneEvents {
		private CloneEvents() {}

		@SubscribeEvent(priority = EventPriority.LOWEST)
		public static void onPlayerClone(PlayerEvent.Clone event) {
			if (event.getOriginal() instanceof ServerPlayer old && event.getEntity() instanceof ServerPlayer fresh) {
				LivingComponentPossession held = old.getExistingDataOrNull(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
				if (held != null && held.isHeld()) {
					held.passOn(fresh, event.isWasDeath());
				}
			}
		}
	}

	private static void broadcastPossessionUpdate(Entity target, int possessorId, int targetIdOrZero,
			@Nullable String possessionType, Optional<GameType> prePossessGameMode) {
		if (target.level().isClientSide()) return;
		PacketDistributor.sendToPlayersTrackingEntityAndSelf(target,
				new TrPossessEntityPacket(possessorId, targetIdOrZero, possessionType, prePossessGameMode));
	}

}
