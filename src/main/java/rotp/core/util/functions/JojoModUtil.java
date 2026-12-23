package rotp.core.util.functions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.apache.commons.lang3.tuple.Pair;

import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.config.client.StandToggle;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.entityattachment.PlayerVoiceLineData;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModGamerules;
import rotp.core.mechanics.voiceline.VoiceLineSpeaker;
import rotp.core.network.s2c.BrokenBlocksParticlesAndSoundsPacket;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.network.s2c.TrResetDeathTimePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.impl.stands._entitybase.StandEntityBlockAbility;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.util.sound.MultiSoundEventResolver;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public class JojoModUtil {

	public static boolean canEntityDestroy(ServerLevel level, BlockPos blockPos, BlockState blockState, LivingEntity entity) {
		if (breakingBlocksEnabled(level, entity)
				&& blockState.canEntityDestroy(level, blockPos, entity)
				&& EventHooks.onEntityDestroyBlock(entity, blockPos, blockState)) {
			Player player = null;
			if (entity instanceof Player) {
				player = (Player) entity;
			}
			else if (entity instanceof StandEntity) {
				LivingEntity standUser = ((StandEntity) entity).getUser();
				if (standUser instanceof Player) {
					player = (Player) standUser;
				}
			}
			return player == null || level.mayInteract(player, blockPos);
		}
		return false;
	}

	/**
	 * The jojoAbilitiesBreakBlocks game rule; inside the tick of a Stand ability's action, its user's "breaks blocks"
	 * toggle too, for an ability that names no breaker. With a breaker to name, use {@link #breakingBlocksEnabled(Level, LivingEntity)}.
	 */
	public static boolean breakingBlocksEnabled(Level level) {
		return level.getGameRules().getBoolean(ModGamerules.BREAK_BLOCKS) && !runningStandActionHasBreakingOff();
	}

	/** {@link #breakingBlocksEnabled(Level)}, and the toggle of the player whose Stand, or whose own hands as a Stand user, break the block. */
	public static boolean breakingBlocksEnabled(Level level, @Nullable LivingEntity breaker) {
		return breakingBlocksEnabled(level) && (breaker == null || !hasStandBreakingOff(breaker));
	}

	private static boolean runningStandActionHasBreakingOff() {
		EntityActionInstance running = EntityActionInstance._runningOwnTick();
		return running != null && running.ability instanceof Ability ability && ability.abilityId.powerClass() == PowerClass.STAND
				&& !PlayerClientBroadcastedSettings.isStandToggleOn(StandToggle.BREAK_BLOCKS, running.getPowerUser());
	}

	private static boolean hasStandBreakingOff(LivingEntity breaker) {
		LivingEntity user = StandUtil.getStandUser(breaker);
		if (PlayerClientBroadcastedSettings.isStandToggleOn(StandToggle.BREAK_BLOCKS, user)) {
			return false;
		}
		if (breaker != user) {
			return true;
		}
		// a user's own break: the toggle is about the Stand, so it leaves a Hamon, vampire or Pillar Man move alone
		EntityActionInstance own = LivingComponentAction.getCurEntityAction(user);
		boolean ownPowerMove = own != null && !own.isOver() && own.ability instanceof Ability ability
				&& ability.abilityId.powerClass() == PowerClass.PLAYER_POWER;
		return StandUtil.isEntityStandUser(user) && !ownPowerMove;
	}

	public static void blockCatchFire(Level level, BlockPos blockPos, BlockState blockState, @Nullable Direction face, @Nullable LivingEntity igniter) {
		blockState.onCaughtFire(level, blockPos, face, igniter);
		boolean blockGotRemoved = blockState.getBlock() instanceof TntBlock;
		if (blockGotRemoved) {
			CrazyDRestoreTerrainAbility.rememberBrokenBlock(level, blockPos, blockState, 
					Optional.ofNullable(level.getBlockEntity(blockPos)), Collections.emptyList());
			level.removeBlock(blockPos, false);
		}
	}

	@Deprecated
	public static boolean destroyBlock(Level level, BlockPos blockPos, boolean dropBlock, @Nullable Entity entity) {
//		BlockState oldState = dropBlock ? null /*no need to call it in this case*/ : level.getBlockState(blockPos);
//		boolean res = level.destroyBlock(blockPos, dropBlock, entity);
////		if (res && !dropBlock) {
////			CrazyDRestoreTerrainAbility.rememberBrokenBlock(level, blockPos, oldState, 
////					Optional.ofNullable(level.getBlockEntity(blockPos)), 
////					Collections.emptyList());
////		}
//		return res;
		BlockState blockState = level.getBlockState(blockPos);
		boolean destroyed = level.destroyBlock(blockPos, dropBlock, entity);
		if (destroyed) {
			rotp.core.mechanics.ScreenSplashes.brokenBlock(level, blockPos, blockState);
		}
		return destroyed;
	}

	public static boolean dropBrokenBlock(LivingEntity entity) {
		return !(entity instanceof Player player && player.getAbilities().instabuild);
	}

	public static void extinguishFieryStandEntity(Entity entity, ServerLevel level) {
		StandUtil.broadcastSound(level, entity.position(), BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.FIRE_EXTINGUISH),
				true, null, entity.getSoundSource(), 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, entity.getX(), entity.getY(), entity.getZ(),
				8, entity.getBbWidth() / 2.0F, entity.getBbHeight() / 2.0F, entity.getBbWidth() / 2.0F, 0.0D);
		entity.discard();
	}

	/**
	 *  Limits the amount of particles and break sounds that the blocks produce, sending it all in one packet
	 */
	public static int destroyBlocksInBulk(Collection<BlockPos> blocks, ServerLevel world, @Nullable LivingEntity entity, boolean dropItems) {
		if (world.isDebug()) {
			return -1;
		}
		if (blocks.size() > 1) {
			LinkedHashSet<BlockPos> uniqueBlocks = new LinkedHashSet<>(blocks);
			if (uniqueBlocks.size() != blocks.size()) {
				blocks.clear();
				blocks.addAll(uniqueBlocks);
			}
		}

		var hits = StandBlockBreaking.areaHits(world, entity instanceof StandEntity ? entity : null);
		Iterator<BlockPos> iter = blocks.iterator();
		while (iter.hasNext()) {
			BlockPos blockPos = iter.next();
			BlockState blockState = world.getBlockState(blockPos);
			if (world.isOutsideBuildHeight(blockPos) || blockState.isAir()
					|| !JojoModUtil.canEntityDestroy(world, blockPos, blockState, entity)
					|| !hits.test(blockPos)) {
				iter.remove();
			}
		}
		if (blocks.isEmpty()) return 0;
		int blocksBroken = 0;

		BrokenBlocksParticlesAndSoundsPacket packet = new BrokenBlocksParticlesAndSoundsPacket();
		int minX = 30000001;
		int minY = 999;
		int minZ = 30000001;
		int maxX = -30000001;
		int maxY = -999;
		int maxZ = -30000001;

		List<Pair<ItemStack, BlockPos>> dropPositions = new ArrayList<>();

		for (BlockPos blockPos : blocks) {
			FluidState fluidState = world.getFluidState(blockPos);
			BlockState newState = fluidState.createLegacyBlock();

			BlockState oldState = world.getBlockState(blockPos);

			if (!(oldState.getBlock() instanceof BaseFireBlock)) {
				minX = Math.min(minX, blockPos.getX());
				minY = Math.min(minY, blockPos.getY());
				minZ = Math.min(minZ, blockPos.getZ());
				maxX = Math.max(maxX, blockPos.getX());
				maxY = Math.max(maxY, blockPos.getY());
				maxZ = Math.max(maxZ, blockPos.getZ());
				packet.addBlock(blockPos, oldState);
			}
			if (dropItems) {
				BlockEntity tileentity = oldState.hasBlockEntity() ? world.getBlockEntity(blockPos) : null;

				Block.getDrops(oldState, world, blockPos, tileentity, entity, ItemStack.EMPTY).forEach(itemStack -> {
					CustomExplosion.addOrAppendStack(dropPositions, itemStack, blockPos);
				});
			}
			else {
				CrazyDRestoreTerrainAbility.rememberBrokenBlock(world, blockPos, oldState, 
						Optional.ofNullable(world.getBlockEntity(blockPos)), 
						Collections.emptyList());
			}

			if (world.setBlock(blockPos, newState, 3)) {
				++blocksBroken;
			}
		}

		for (Pair<ItemStack, BlockPos> pair : dropPositions) {
			Block.popResource(world, pair.getRight(), pair.getLeft());
		}

		packet.sendToPlayers(world, minX, minY, minZ, maxX, maxY, maxZ);

		return blocksBroken;
	}

	public static void iterateOverBlocks(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, Consumer<BlockPos.MutableBlockPos> action) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = minX; x <= maxX; ++x) {
			for (int y = minY; y <= maxY; ++y) {
				for (int z = minZ; z <= maxZ; ++z) {
					pos.set(x, y, z);
					action.accept(pos);
				}
			}
		}
	}

	
	public static boolean canHarm(LivingEntity attacker, Entity target) {
		if (attacker == target) return false;
		Team team = attacker.getTeam();
		Team team1 = target.getTeam();
		if (team != null && team.isAlliedTo(team1) && !team.isAllowFriendlyFire()) {
			return false;
		}
		if (attacker instanceof StandEntity attackerStand) {
			return attackerStand.canAttackEntity(target);
		}
		return target instanceof LivingEntity living && canAttackAsIn116(attacker, living);
	}

	/**
	 * 1.16 attacker.canAttack(target): LivingEntity's was a plain true, where 1.21's also refuses every player on Peaceful
	 * and a target that cannot be seen as an enemy (a Creative or spectator player, an invulnerable or dead entity). Where
	 * only that base refuses, the rule of the attacker's own class is asked as it stood on the plain true: a mob refuses a
	 * player whose abilities make them invulnerable (a Creative or spectator player, 1.16 MobEntity.canAttack), a tamed
	 * animal and a hungry zombie spare their owner, an illager a baby villager; a player or another non-mob attacker takes
	 * the target. An attacker whose class has a rule of its own besides these keeps its answer. A spectator is refused to
	 * every attacker but a Stand.
	 */
	public static boolean canAttackAsIn116(LivingEntity attacker, LivingEntity target) {
		// 1.16's callers never met a spectator: their area gathers and rays left spectators out, unlike the 3-argument
		// getEntities several of the port's callers gather with
		if (target.isSpectator() && !(attacker instanceof StandEntity)) {
			return false;
		}
		if (attacker.canAttack(target)) {
			return true;
		}
		boolean baseRefuses = target instanceof Player && attacker.level().getDifficulty() == Difficulty.PEACEFUL
				|| !target.canBeSeenAsEnemy();
		if (!baseRefuses || attacker instanceof StandEntity || HAS_OWN_ATTACK_RULE.get(attacker.getClass())) {
			return false;
		}
		if (attacker instanceof Mob && target instanceof Player player && player.getAbilities().invulnerable) {
			return false;
		}
		if (attacker instanceof HungryZombieEntity zombie) {
			return !zombie.isEntityOwner(target);
		}
		if (attacker instanceof TamableAnimal tamable) {
			return !tamable.isOwnedBy(target);
		}
		if (attacker instanceof AbstractIllager) {
			return !(target instanceof AbstractVillager && target.isBaby());
		}
		return true;
	}

	// whether a class overrides canAttack(LivingEntity) below the classes canAttackAsIn116 knows
	private static final ClassValue<Boolean> HAS_OWN_ATTACK_RULE = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> type) {
			for (Class<?> c = type; c != null && c != LivingEntity.class; c = c.getSuperclass()) {
				if (c == HungryZombieEntity.class || c == TamableAnimal.class || c == AbstractIllager.class) {
					return false;
				}
				try {
					c.getDeclaredMethod("canAttack", LivingEntity.class);
					return true;
				}
				catch (NoSuchMethodException e) {
					// not overridden here
				}
			}
			return false;
		}
	};

	public static boolean isTargetBlocking(LivingEntity target) {
		ItemStack usedItem = target.getUseItem();
		if (!usedItem.isEmpty() && usedItem.canPerformAction(ItemAbilities.SHIELD_BLOCK)) {
			return true;
		}
		return target instanceof StandEntity stand && stand.isStandBlocking();
	}

	/**
	 * Whether the ability is a Stand's guard. 1.16 StandEntity.isStandBlocking was StandPose.BLOCK, the pose of every
	 * StandEntityBlock whatever its slot; StandEntityBlockAbility is that action, and "guard" is the slot the core
	 * gives it.
	 */
	public static boolean isStandGuardAbility(@Nullable EntityActionType ability) {
		if (ability instanceof StandEntityBlockAbility) {
			return true;
		}
		AbilityId abilityId = ability != null ? ability.getAbilityId() : null;
		return abilityId != null && "guard".equals(abilityId.nameInMoveset());
	}

	public static boolean sayVoiceLine(LivingEntity entity, SoundEvent voiceLine) {
		return sayVoiceLine(entity, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(voiceLine));
	}

	public static boolean sayVoiceLine(LivingEntity entity, Holder<SoundEvent> voiceLine) {
		return sayVoiceLine(entity, voiceLine, 200);
	}

	public static boolean sayVoiceLine(LivingEntity entity, SoundEvent voiceLine, int voiceLineDelay) {
		return sayVoiceLine(entity, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(voiceLine), voiceLineDelay);
	}

	public static boolean sayVoiceLine(LivingEntity entity, Holder<SoundEvent> voiceLine, int voiceLineDelay) {
		return sayVoiceLine(entity, voiceLine, 1.0F, 1.0F, voiceLineDelay, false);
	}

	public static boolean sayVoiceLine(LivingEntity entity, Holder<SoundEvent> sound, float volume, float pitch,
			int voiceLineDelay, boolean interrupt) {
		return sayVoiceLine(entity, sound, null, volume, pitch, voiceLineDelay, interrupt);
	}

	/**
	 * Says the 1.16 line {@code sound}, or a voice pack's line for {@code trigger} instead when the speaker's clothes
	 * make them a character that pack has a line for (VoiceLinePacks, picked on each client). With no 1.16 line, only
	 * a pack line is said, and only by a speaker who counts as a character.
	 */
	public static boolean sayVoiceLine(LivingEntity entity, @Nullable Holder<SoundEvent> sound, @Nullable Holder<SoundEvent> trigger,
			float volume, float pitch, int voiceLineDelay, boolean interrupt) {
		if (entity == null || entity.level().isClientSide() || entity.hasEffect(MobEffects.INVISIBILITY)) {
			return false;
		}
		VoiceLineSpeaker speaker = trigger != null ? VoiceLineSpeaker.of(entity) : VoiceLineSpeaker.NONE;
		if (!speaker.hasCharacter()) {
			trigger = null;
		}
		if (sound == null && trigger == null) {
			return false;
		}
		Level level = entity.level();
		SoundSource source = SoundSource.VOICE;
		if (entity instanceof Player player) {
			PlayVoiceLinePacket packet;
			Holder<SoundEvent> delayed = sound != null ? sound : trigger;
			if (!canPlayVoiceLine(player, delayed, voiceLineDelay)) {
				packet = PlayVoiceLinePacket.notTriggered(entity.getId());
			}
			else {
				PlayLevelSoundEvent.AtPosition event = EventHooks.onPlaySoundAtPosition(level,
						entity.getX(), entity.getY(), entity.getZ(), delayed, source, volume, pitch);
				if (event.isCanceled() || event.getSound() == null) {
					packet = PlayVoiceLinePacket.notTriggered(entity.getId());
				}
				else {
					if (sound != null) {
						sound = MultiSoundEventResolver.resolve(event.getSound());
					}
					source = event.getSource();
					volume = event.getNewVolume();
					pitch = event.getNewPitch();
					packet = new PlayVoiceLinePacket(sound, trigger, speaker, source, entity.getId(), volume, pitch, interrupt);
					player.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get()).setLastSaid(packet);
					sendVoiceLinePacket(level, entity, packet, volume);
					return true;
				}
			}
			sendVoiceLinePacket(level, entity, packet, volume);
			return false;
		}
		if (trigger != null) {
			sendVoiceLinePacket(level, entity, new PlayVoiceLinePacket(sound != null ? MultiSoundEventResolver.resolve(sound) : null,
					trigger, speaker, source, entity.getId(), volume, pitch, interrupt), volume);
			return true;
		}
		level.playSound(null, entity, MultiSoundEventResolver.resolve(sound).value(), source, volume, pitch);
		return true;
	}

	/** Cuts off a line {@link #sayVoiceLine} is saying, for whoever could hear it. The sound must be the resolved one. */
	public static void stopVoiceLine(LivingEntity entity, Holder<SoundEvent> sound) {
		if (!(entity.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		ClientboundStopSoundPacket packet = new ClientboundStopSoundPacket(sound.value().getLocation(), SoundSource.VOICE);
		for (ServerPlayer player : serverLevel.players()) {
			if (player.distanceToSqr(entity) < VOICE_LINE_STOP_RADIUS_SQR) {
				player.connection.send(packet);
			}
		}
	}

	// the line's 16 blocks, and a hearer that has walked out of them meanwhile
	private static final double VOICE_LINE_STOP_RADIUS_SQR = 32.0D * 32.0D;

	private static boolean canPlayVoiceLine(Player entity, Holder<SoundEvent> voiceLine, int voiceLineDelay) {
		PlayerVoiceLineData data = entity.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get());
		return data.checkNotRepeatingVoiceLine(voiceLine, voiceLineDelay);
	}

	private static void sendVoiceLinePacket(Level level, LivingEntity entity, PlayVoiceLinePacket packet, float volume) {
		if (!(level instanceof ServerLevel serverLevel)) {
			return;
		}
		double radius = volume > 1.0F ? 16.0D * volume : 16.0D;
		double radiusSqr = radius * radius;
		Packet<?> vanillaPacket = new ClientboundCustomPayloadPacket(packet);
		PlayerList playerList = serverLevel.getServer().getPlayerList();
		ResourceKey<Level> dimension = serverLevel.dimension();
		for (ServerPlayer player : playerList.getPlayers()) {
			if (player.level().dimension() == dimension && player.distanceToSqr(entity) < radiusSqr) {
				player.connection.send(vanillaPacket);
			}
		}
	}

	public static void onLivingResurrect(LivingEntity entity) {
		entity.deathTime = 0;
		Level level = entity.level();
		if (!entity.level().isClientSide()) {
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, new TrResetDeathTimePacket(entity.getId()));
			if (entity instanceof ServerPlayer player) {
				if (!level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY) && !player.isSpectator()) {
					player.setExperienceLevels(0);
					player.setExperiencePoints(0);
				}
			}
		}
	}

	/**
	 * Returns the player's real game mode when possession temporarily puts them into
	 * spectator mode for camera control.
	 */
	public static Optional<GameType> getActualGameModeWhilePossessing(Player player) {
		return LivingComponentPossession.getActualGameModeWhilePossessing(player);
	}

	public static GameType getGameModeConsiderPossessing(Player player) {
		return getActualGameModeWhilePossessing(player).orElseGet(() -> {
			if (player instanceof ServerPlayer serverPlayer) {
				return serverPlayer.gameMode.getGameModeForPlayer();
			}
			if (player.isCreative()) {
				return GameType.CREATIVE;
			}
			return player.isSpectator() ? GameType.SPECTATOR : GameType.SURVIVAL;
		});
	}

	/** Whether the player's real game mode lets them build, also while possession makes them a spectator. */
	public static boolean mayBuildConsiderPossessing(Player player) {
		return getActualGameModeWhilePossessing(player)
				.map(gameMode -> !gameMode.isBlockPlacingRestricted())
				.orElseGet(player::mayBuild);
	}

	public static boolean seesInvisibleAsSpectator(Player player) {
		return getActualGameModeWhilePossessing(player)
				.map(gameMode -> gameMode == GameType.SPECTATOR)
				.orElse(player.isSpectator());
	}

	/** One line above the hotbar for the player this entity is; nothing for any other entity. Server side. */
	public static void sendOverlayMsg(LivingEntity entity, Component message) {
		if (entity instanceof ServerPlayer player) {
			player.displayClientMessage(message, true);
		}
	}

}
