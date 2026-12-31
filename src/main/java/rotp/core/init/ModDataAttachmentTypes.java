package rotp.core.init;

import java.util.function.Supplier;

import org.jetbrains.annotations.ApiStatus;

import com.mojang.serialization.Codec;

import rotp.core.JojoModLivingVariables;
import rotp.core.api.interplay.ElementFields;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.ElementCharge;
import rotp.core.api.interplay.MoisturePayload;
import rotp.core.adventure.npc.PowerUserMobEntity;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.gravity.DirectionalGravityData;
import rotp.core.api.power.NativeGiftState;
import rotp.core.core.JojoMod;
import rotp.core.entityattachment.DataEventListeners;
import rotp.core.entityattachment.PlayerOneTimeNotifications;
import rotp.core.entityattachment.PlayerVoiceLineData;
import rotp.core.entityattachment.custom_effect.EntityCustomEffect;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectsClass;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectsMap;
import rotp.core.mechanics.KnockbackCollisionImpact;
import rotp.core.mechanics.clothes.EntityClothesInventory;
import rotp.core.mechanics.coffin.PlayerCoffinSleepData;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectsTarget;
import rotp.core.powersystem.standpower.slots.StandSlotHolder;
import rotp.core.subsystems.ServerBlockDestroyTracker;
import rotp.core.api.creature.FollowerSettings;
import rotp.core.subsystems.creature.CommanderState;
import rotp.core.subsystems.creature.CreatureBackpack;
import rotp.core.subsystems.creature.CreatureHiding;
import rotp.core.subsystems.creature.CreatureMark;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.mobcontrol.MobControlState;
import rotp.core.subsystems.rollback.RollbackTransactionManager;
import rotp.core.subsystems.entity_externalcontainer.PlayerExternalContainers;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;
import rotp.core.subsystems.movement_input_sync.ReceivedPushes;
import rotp.core.subsystems.playersteering.HeldPlayer;
import rotp.core.subsystems.playersteering.HeldPlayerState;
import rotp.core.subsystems.time.TimeFlowBudget;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopRedstoneHold;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.impl.powers.hamon.ChargedHamonEggTracker;
import rotp.core.impl.powers.hamon.EntityHamonChargeState;
import rotp.core.impl.powers.hamon.HamonHypnosisState;
import rotp.core.impl.powers.hamon.ProjectileHamonChargeState;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.impl.stands.goldexperience.GEGrowthSparkles;
import rotp.core.impl.stands.goldexperience.GEProductEffectsState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GEStuckObjectsState;
import rotp.core.impl.stands.goldexperience.GELifeshotState;
import rotp.core.impl.stands.goldexperience.GETreeLeavesDecayState;
import rotp.core.impl.stands.crazydiamond.brokenblocks.BrokenBlocksChunkData;
import rotp.core.impl.stands.hierophant.HGBarriersNet;
import rotp.core.impl.stands.silverchariot.SilverChariotState;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class ModDataAttachmentTypes {
	public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, JojoMod.MOD_ID);
	
	
	public static final Supplier<AttachmentType<ElementFields>> ELEMENT_FIELDS =
			ATTACHMENT_TYPES.register("element_fields", () -> AttachmentType.builder(ElementFields::new).build());
	public static final Supplier<AttachmentType<MoisturePayload>> LOCAL_MOISTURE =
			ATTACHMENT_TYPES.register("local_moisture", () -> AttachmentType.builder(
					() -> new MoisturePayload(net.minecraft.world.level.Level.OVERWORLD, java.util.List.of())).build());

	// Entity

	public static final Supplier<AttachmentType<java.util.Map<Element, ElementCharge>>> ELEMENT_CHARGES =
			ATTACHMENT_TYPES.register("element_charges", () -> AttachmentType.builder(
					() -> java.util.Map.<Element, ElementCharge>of()).sync(ElementCharge.SYNC).build());

	// players saved by earlier builds carry it, and NeoForge logs an error for a type it no longer knows; never saved again
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<CompoundTag>> INTERPLAY_SEEN =
			ATTACHMENT_TYPES.register("interplay_seen",
					() -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC, seen -> false).build());

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<DataEventListeners>> DATA_EVENT_HELPER = ATTACHMENT_TYPES.register("event_listener", 
			() -> AttachmentType.builder(DataEventListeners::new).build());

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<DirectionalGravityData>> DIRECTIONAL_GRAVITY = ATTACHMENT_TYPES.register("directional_gravity",
			() -> AttachmentType.builder(obj -> obj instanceof LivingEntity living ? new DirectionalGravityData(living) : null)
					.sync(DirectionalGravityData.SYNC_HANDLER).build());
	
	public static final Supplier<AttachmentType<JojoModLivingVariables>> LIVING_VARS = ATTACHMENT_TYPES.register("living_vars", 
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity entity ? new JojoModLivingVariables(entity) : null).build());
	 
	public static final Supplier<AttachmentType<StandPower>> STAND_POWER = ATTACHMENT_TYPES.register("stand_power", 
			() -> AttachmentType.serializable(entity -> PowerClass._tryAttach(entity, StandPower::new)).build());

	/** An owner-only, non-persistent spectator input flag derived from a live erasure record. */
	public static final Supplier<AttachmentType<Boolean>> ZEROING_SPECTATOR_ACCESS =
			ATTACHMENT_TYPES.register("zeroing_spectator_access", () -> AttachmentType.builder(() -> false).build());

	public static final Supplier<AttachmentType<PlayerPower>> PLAYER_POWER = ATTACHMENT_TYPES.register("player_power",
			() -> AttachmentType.serializable(entity -> PowerClass._tryAttach(entity, PlayerPower::new)).build());

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<NativeGiftState>> NATIVE_GIFTS = ATTACHMENT_TYPES.register("native_gifts",
			() -> AttachmentType.builder(() -> new NativeGiftState()).build());

	/** What of a being's native gifts a client draws by (NativeGifts), for everybody who sees the being. */
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<Byte>> NATIVE_GIFTS_SEEN = ATTACHMENT_TYPES.register("native_gifts_seen",
			() -> AttachmentType.builder(() -> (byte) 0).sync(ByteBufCodecs.BYTE).build());

	/** The being has been through OldSaveEffects, or was made after R777. */
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<Boolean>> OLD_EFFECTS_TAKEN_OVER = ATTACHMENT_TYPES.register("old_effects_taken_over",
			() -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath().build());

	/** A player's choice to be without the night vision of their own nature (NativeGifts.setNightVisionOn); told to them alone. */
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<Boolean>> NIGHT_VISION_OFF = ATTACHMENT_TYPES.register("night_vision_off",
			() -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath()
					.sync((holder, player) -> holder == player, ByteBufCodecs.BOOL).build());

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<CompoundTag>> WEAKNESS_SUPPRESSIONS =
			ATTACHMENT_TYPES.register("weakness_suppressions",
					() -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC).copyOnDeath().build());

	/** The extra Stand slots an add-on enabled on a mob (StandSlots), saved with it; present only on such a mob. */
	public static final Supplier<AttachmentType<StandSlotHolder>> STAND_SLOTS = ATTACHMENT_TYPES.register("stand_slots",
			() -> AttachmentType.serializable(StandSlotHolder::new).build());
	
	public static final Supplier<AttachmentType<LivingComponentAction>> LIVING_ACTION = ATTACHMENT_TYPES.register("living_action", 
			() -> AttachmentType.serializable(LivingComponentAction::create).build());

	/** The user's slot for the Stand-power actions it performs itself: LivingComponentAction#getComponent(entity, PowerClass). */
	public static final Supplier<AttachmentType<LivingComponentAction>> LIVING_STAND_POWER_ACTION = ATTACHMENT_TYPES.register("living_stand_power_action",
			() -> AttachmentType.builder(LivingComponentAction::createStandPowerSlot).build());

	public static final Supplier<AttachmentType<LivingComponentGrab>> LIVING_GRAB = ATTACHMENT_TYPES.register("living_grab",
			() -> AttachmentType.builder(obj -> obj instanceof LivingEntity entity ? new LivingComponentGrab(entity) : null).build());

	public static final Supplier<AttachmentType<PlayerMovementInputData>> SYNCHED_MOVEMENT_INPUT = ATTACHMENT_TYPES.register("synched_movement_input",
			() -> AttachmentType.builder(entity -> entity instanceof Player || entity instanceof PowerUserMobEntity ? new PlayerMovementInputData() : null).build());

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<EntityActionInputState>> ENTITY_ABILITY_INPUT = ATTACHMENT_TYPES.register("player_ability_input", 
			() -> AttachmentType.builder(obj -> obj instanceof LivingEntity entity ? new EntityActionInputState(entity) : null).build());
	
	public static final Supplier<AttachmentType<EntityClothesInventory>> HUMANOID_CLOTHES = ATTACHMENT_TYPES.register("humanoid_clothes", 
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity entity ? new EntityClothesInventory(entity) : null).build());
	
	
	// saved while armed, as 1.16 EntityUtilCap did
	public static final Supplier<AttachmentType<KnockbackCollisionImpact>> KB_IMPACT = ATTACHMENT_TYPES.register("kb_impact",
			() -> AttachmentType.builder(obj -> obj instanceof Entity entity ? new KnockbackCollisionImpact(entity) : null)
					.serialize(KnockbackCollisionImpact.SERIALIZER).build());

	public static final Supplier<AttachmentType<EntityComponentController>> CONTROLLER = ATTACHMENT_TYPES.register("controller_player", 
			() -> AttachmentType.builder(obj -> obj instanceof Entity entity ? new EntityComponentController(entity) : null).build());

	public static final Supplier<AttachmentType<LivingComponentPossession>> ENTITY_POSSESSION = ATTACHMENT_TYPES.register("possession",
			() -> AttachmentType.builder(obj -> obj instanceof Entity entity ? new LivingComponentPossession(entity) : null)
					.serialize(LivingComponentPossession.SERIALIZER)
					// a possession is a live link to its target, not data to copy; LivingComponentPossession.CloneEvents hands
					// a seal on to the new object of a player the game replaces
					.copyHandler((possession, holder, provider) -> null)
					.build());
	
	public static final Supplier<AttachmentType<EntityCustomEffectsMap<EntityCustomEffect>>> ENTITY_CUSTOM_EFFECTS = ATTACHMENT_TYPES.register("entity_custom_effects", 
			() -> AttachmentType.serializable(obj -> obj instanceof Entity entity ? new EntityCustomEffectsMap<>(EntityCustomEffectsClass.OTHER, entity) : null).build());
	
	
	public static final Supplier<AttachmentType<StandEffectsTarget>> STAND_EFFECTS_TARGET = ATTACHMENT_TYPES.register("stand_effects_target",
			() -> AttachmentType.builder(obj -> obj instanceof LivingEntity entity ? new StandEffectsTarget(entity) : null).build());

	public static final Supplier<AttachmentType<SilverChariotState>> SILVER_CHARIOT_STATE = ATTACHMENT_TYPES.register("silver_chariot_state",
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity ? new SilverChariotState() : null).build());

	public static final Supplier<AttachmentType<HGBarriersNet>> HG_BARRIERS_NET = ATTACHMENT_TYPES.register("hg_barriers_net",
			() -> AttachmentType.builder(() -> new HGBarriersNet()).build());

	public static final Supplier<AttachmentType<VampirismState>> VAMPIRISM_STATE = ATTACHMENT_TYPES.register("vampirism_state",
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity ? new VampirismState() : null)
					.copyOnDeath()
					.build());

	public static final Supplier<AttachmentType<EntityHamonChargeState>> HAMON_CHARGE = ATTACHMENT_TYPES.register("hamon_charge",
			() -> AttachmentType.serializable(obj -> obj instanceof Entity entity ? new EntityHamonChargeState(entity) : null).build());

	public static final Supplier<AttachmentType<ProjectileHamonChargeState>> PROJECTILE_HAMON_CHARGE = ATTACHMENT_TYPES.register("projectile_hamon_charge",
			() -> AttachmentType.serializable(obj -> obj instanceof Projectile projectile ? new ProjectileHamonChargeState(projectile) : null).build());

	public static final Supplier<AttachmentType<HamonHypnosisState>> HAMON_HYPNOSIS_STATE = ATTACHMENT_TYPES.register("hamon_hypnosis_state",
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity entity ? new HamonHypnosisState(entity) : null).build());

	public static final Supplier<AttachmentType<SunburstState>> SUNBURST = ATTACHMENT_TYPES.register("sunburst",
			() -> AttachmentType.builder(obj -> obj instanceof LivingEntity entity ? new SunburstState(entity) : null).build());

	public static final Supplier<AttachmentType<GELifeshotState>> GE_LIFESHOT_STATE = ATTACHMENT_TYPES.register("ge_lifeshot_state",
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity entity ? new GELifeshotState(entity) : null).build());

	public static final Supplier<AttachmentType<GEStuckObjectsState>> GE_STUCK_OBJECTS_STATE = ATTACHMENT_TYPES.register("ge_stuck_objects_state",
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity entity ? new GEStuckObjectsState(entity) : null).build());

	public static final Supplier<AttachmentType<GoldExperienceLifeformState>> GE_LIFEFORM_STATE = ATTACHMENT_TYPES.register("ge_lifeform_state",
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity entity ? new GoldExperienceLifeformState(entity) : null).build());

	public static final Supplier<AttachmentType<GEProductEffectsState>> GE_PRODUCT_EFFECTS = ATTACHMENT_TYPES.register("ge_product_effects",
			() -> AttachmentType.serializable(obj -> obj instanceof LivingEntity entity ? new GEProductEffectsState(entity) : null).build());

	public static final Supplier<AttachmentType<PlayerExternalContainers>> EXTERNAL_CONTAINERS = ATTACHMENT_TYPES.register("external_containers",
			() -> AttachmentType.builder(entity -> entity instanceof Player player ? new PlayerExternalContainers(player) : null).build());

	public static final Supplier<AttachmentType<PlayerClientBroadcastedSettings>> PLAYER_BROADCASTED_SETTINGS = ATTACHMENT_TYPES.register("player_broadcasted_settings",
			() -> AttachmentType.serializable(entity -> entity instanceof Player player ? new PlayerClientBroadcastedSettings(player) : null).build());

	public static final Supplier<AttachmentType<PlayerCoffinSleepData>> PLAYER_COFFIN_SLEEP = ATTACHMENT_TYPES.register("player_coffin_sleep",
			() -> AttachmentType.serializable(entity -> entity instanceof Player player ? new PlayerCoffinSleepData(player) : null).build());

	public static final Supplier<AttachmentType<PlayerVoiceLineData>> PLAYER_VOICE_LINES = ATTACHMENT_TYPES.register("player_voice_lines",
			() -> AttachmentType.builder(entity -> entity instanceof Player player ? new PlayerVoiceLineData(player) : null).build());

	// 1.16 PlayerUtilCap notificationsSent
	public static final Supplier<AttachmentType<PlayerOneTimeNotifications>> PLAYER_ONE_TIME_NOTIFICATIONS = ATTACHMENT_TYPES.register("player_one_time_notifications",
			() -> AttachmentType.serializable(() -> new PlayerOneTimeNotifications()).copyOnDeath().build());

	// 1.16 StandArrowHandler.standsGotFromArrow (Stand Arrow XP cost escalation)
	public static final Supplier<AttachmentType<Integer>> STANDS_GOT_FROM_ARROW = ATTACHMENT_TYPES.register("stands_got_from_arrow",
			() -> AttachmentType.builder(() -> 0).serialize(com.mojang.serialization.Codec.INT).copyOnDeath().build());

	// 1.16 EntityUtilCap PrevNoAi: a stopped mob's own no-AI flag, saved beside the true one the stop gave it
	public static final Supplier<AttachmentType<Boolean>> TIME_STOP_PREV_NO_AI = ATTACHMENT_TYPES.register("time_stop_prev_no_ai",
			() -> AttachmentType.builder(() -> false).serialize(com.mojang.serialization.Codec.BOOL).build());


	// creatures: MobControl's requests and caches (never saved), a creature's orders (saved with it), the player's order
	// cooldowns (kept through death), and what an owner sees of his creature (synced, never saved)
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<MobControlState>> MOB_CONTROL = ATTACHMENT_TYPES.register("mob_control",
			() -> AttachmentType.builder(obj -> obj instanceof Mob mob ? new MobControlState(mob) : null).build());

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<CreatureOrderState>> CREATURE_ORDERS = ATTACHMENT_TYPES.register("creature_orders",
			() -> AttachmentType.serializable(CreatureOrderState::new).build());

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<CommanderState>> CREATURE_COMMANDER = ATTACHMENT_TYPES.register("creature_commander",
			() -> AttachmentType.serializable(() -> new CommanderState()).copyOnDeath().build());

	@ApiStatus.Internal
	/** A follower's standing settings (follow, mode), saved with it. */
	public static final Supplier<AttachmentType<FollowerSettings>> FOLLOWER_SETTINGS = ATTACHMENT_TYPES.register("follower_settings",
			() -> AttachmentType.serializable(() -> new FollowerSettings()).build());

	/** A follower's backpack (CreatureBackpacks), saved with it. */
	public static final Supplier<AttachmentType<CreatureBackpack>> CREATURE_BACKPACK = ATTACHMENT_TYPES.register("creature_backpack",
			() -> AttachmentType.serializable(() -> new CreatureBackpack()).build());

	/** A creature held hidden in a block or an entity (CreatureDisguise.hold), saved with it. */
	public static final Supplier<AttachmentType<CreatureHiding>> CREATURE_HIDING = ATTACHMENT_TYPES.register("creature_hiding",
			() -> AttachmentType.serializable(CreatureHiding::new).sync(CreatureHiding.SYNC).build());

	public static final Supplier<AttachmentType<CreatureMark>> CREATURE_MARK = ATTACHMENT_TYPES.register("creature_mark",
			() -> AttachmentType.builder(() -> CreatureMark.NONE).sync(CreatureMark.SYNC).build());

	public static final Supplier<AttachmentType<PlayerVessels.View>> PLAYER_VESSEL_VIEW = ATTACHMENT_TYPES.register("player_vessel_view",
			() -> AttachmentType.builder(() -> PlayerVessels.View.FREE)
					.sync((holder, recipient) -> holder == recipient, PlayerVessels.View.STREAM_CODEC).build());

	public static final Supplier<AttachmentType<PlayerForms.State>> PLAYER_FORM = ATTACHMENT_TYPES.register("player_form",
			() -> AttachmentType.serializable(PlayerForms.State::new).sync(PlayerForms.State.SYNC).build());

	// the mind that has a player's body, and what the player's own client is told of it (PlayerSteering); never saved
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<HeldPlayer>> HELD_PLAYER = ATTACHMENT_TYPES.register("held_player",
			() -> AttachmentType.builder(() -> new HeldPlayer()).build());

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<HeldPlayerState>> HELD_PLAYER_STATE = ATTACHMENT_TYPES.register("held_player_state",
			() -> AttachmentType.<HeldPlayerState>builder(() -> null)
					.sync((holder, recipient) -> holder == recipient, HeldPlayerState.STREAM_CODEC).build());

	/** On a player's own client: pushes that wait for the ticks they belong to (SteeredMotion.push). */
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<ReceivedPushes>> RECEIVED_PUSHES = ATTACHMENT_TYPES.register("received_pushes",
			() -> AttachmentType.builder(() -> new ReceivedPushes()).build());

	/** Whether a player is proof against being moved by others' powers (OwnMotionProof); told to them alone, never saved. */
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<Boolean>> OWN_MOTION_PROOF = ATTACHMENT_TYPES.register("own_motion_proof",
			() -> AttachmentType.builder(() -> false)
					.sync((holder, recipient) -> holder == recipient, ByteBufCodecs.BOOL).build());

	// Level

	public static final Supplier<AttachmentType<ServerBlockDestroyTracker>> BLOCK_DESTROY = ATTACHMENT_TYPES.register("block_destroy",
			() -> AttachmentType.builder(obj -> obj instanceof ServerLevel level ? new ServerBlockDestroyTracker(level) : null).build());

	public static final Supplier<AttachmentType<GETreeLeavesDecayState>> GE_TREE_DECAY = ATTACHMENT_TYPES.register("ge_tree_decay",
			() -> AttachmentType.builder(obj -> obj instanceof ServerLevel level ? new GETreeLeavesDecayState(level) : null).build());

	public static final Supplier<AttachmentType<GEGrowthSparkles>> GE_GROWTH_SPARKLES = ATTACHMENT_TYPES.register("ge_growth_sparkles",
			() -> AttachmentType.builder(obj -> obj instanceof ServerLevel level ? new GEGrowthSparkles(level) : null).build());

	public static final Supplier<AttachmentType<ChargedHamonEggTracker>> CHARGED_HAMON_EGGS = ATTACHMENT_TYPES.register("charged_hamon_eggs",
			() -> AttachmentType.builder(obj -> obj instanceof ServerLevel ? new ChargedHamonEggTracker() : null).build());

	public static final Supplier<AttachmentType<RollbackTransactionManager>> ROLLBACK_TRANSACTIONS = ATTACHMENT_TYPES.register("rollback_transactions",
			() -> AttachmentType.builder(obj -> obj instanceof ServerLevel level ? new RollbackTransactionManager(level) : null).build());
	
	
	// Chunk
	
	@ApiStatus.Internal
	public static final Supplier<AttachmentType<TimeFlowBudget.Clock<?>>> TIME_FLOW_CLOCK = ATTACHMENT_TYPES.register("time_flow_clock",
			TimeFlowBudget::attachment);

	@ApiStatus.Internal
	public static final Supplier<AttachmentType<TimeStopRedstoneHold.Pending>> STOPPED_UPDATES = ATTACHMENT_TYPES.register("stopped_updates",
			() -> AttachmentType.serializable(TimeStopRedstoneHold.Pending::new).build());

	public static final Supplier<AttachmentType<TimeStopState>> TIME_STOP = ATTACHMENT_TYPES.register("time_stop",
			() -> AttachmentType.builder(obj -> obj instanceof ServerLevel level ? new TimeStopState(level) : null).build());

	public static final Supplier<AttachmentType<BrokenBlocksChunkData>> BROKEN_BLOCKS = ATTACHMENT_TYPES.register("broken_blocks",
			() -> AttachmentType.serializable(obj -> obj instanceof LevelChunk chunk ? new BrokenBlocksChunkData(chunk) : null).build());

	/**
	 * The number of the last pending patch the world-history service applied to a chunk. Saved with the chunk's blocks,
	 * so a patch is never applied twice to the same saved chunk.
	 */
	public static final Supplier<AttachmentType<Long>> HISTORY_PATCH_SEQ = ATTACHMENT_TYPES.register("history_patch_seq",
			() -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());

	/**
	 * The number of the last area write of the world-history service in a chunk. Saved with the chunk's blocks, so after
	 * a crash it tells which writes the chunk was saved with.
	 */
	public static final Supplier<AttachmentType<Long>> HISTORY_AREA_SEQ = ATTACHMENT_TYPES.register("history_area_seq",
			() -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());

}
