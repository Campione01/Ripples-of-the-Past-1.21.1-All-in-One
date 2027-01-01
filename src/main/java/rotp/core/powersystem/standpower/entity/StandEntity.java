package rotp.core.powersystem.standpower.entity;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Predicate;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import com.mojang.datafixers.util.Pair;

import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.JojoModLivingVariables;
import rotp.core.JojoModConfig;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.interplay.InterplayConfig;
import rotp.core.api.interplay.InterplayCue;
import rotp.core.api.interplay.InterplayRules;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.MeleeReachProfile;
import rotp.core.api.stand.StandBlow;
import rotp.core.api.stand.StandDefaultRotationRules;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.stand.StandManualMovementObservers;
import rotp.core.api.stand.StandManualMovementObservers.LogicalSide;
import rotp.core.api.stand.StandManualMovementObservers.MovePath;
import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.api.world.FinishedChunks;
import rotp.core.client.ClientGlobals;
import rotp.core.client.ClientProxy;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.config.client.StandToggle;
import rotp.core.core.JojoMod;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.customobjects.AfterimageEntity;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.entityattachment.PlayerOneTimeNotifications;
import rotp.core.customobjects.EntityStandVisibility;
import rotp.core.customobjects.EntityWithStandSkin;
import rotp.core.customobjects.LivingReactToNewAction;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.item.KnifeItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.mechanics.resolve.ResolveCounter;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.network.s2c.StandEntitySoundPacket;
import rotp.core.network.s2c.TrDirectEntityPosPacket;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.slots.ClientStandSlots;
import rotp.core.powersystem.standpower.slots.StandFormation;
import rotp.core.powersystem.standpower.slots.StandSlotHolder;
import rotp.core.powersystem.standpower.slots.StandSlotScope;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.SummonedStand;
import rotp.core.subsystems.EntityHandItemsAsInventory;
import rotp.core.subsystems.entity_externalcontainer.PlayerExternalContainers;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityController;
import rotp.core.subsystems.history.items.ItemWatcher;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTarget.TargetType;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.util.functions.AttributeUtil;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.CollisionHelper;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.util.functions.MathUtil;
import rotp.core.util.functions.UtilFunctions;
import rotp.core.util.objects_java.Lerp;
import rotp.core.util.objects_mc.PrevRotations;
import rotp.core.util.sound.MultiSoundEventResolver;
import rotp.core.impl.stands._entitybase.StandEntityAutoBlockAction;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.impl.stands._entitybase.StandEntityUnsummonAction;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.impl.stands.silverchariot.SCRapierEntity;
import rotp.core.impl.stands.silverchariot.SilverChariotState;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public class StandEntity extends LivingEntity implements SummonedStand, IEntityWithComplexSpawn, LivingReactToNewAction, EntityStandVisibility, EntityWithStandSkin,
		EntitySimulations.MadeForAnother {
	private static final ResourceLocation SILVER_CHARIOT_ID = JojoMod.resLoc("silver_chariot");
	private static final ResourceLocation THE_WORLD_ID = JojoMod.resLoc("the_world");
	private static final ResourceLocation MAGICIANS_RED_ID = JojoMod.resLoc("magicians_red");
	private static final ResourceLocation BODY_SCALE_MODIFIER = JojoMod.resLoc("stand_body_scale");
	private static final int MAGICIANS_RED_STAND_ATTACK_FIRE_TICKS = 10 * 20;
	private static final double SILVER_CHARIOT_ARMOR = 20.0D;
	private static final double SILVER_CHARIOT_ARMOR_TOUGHNESS = 12.0D;
	private static final StandStatFormulas.BlockMiningTier SILVER_CHARIOT_RAPIER_HARVEST_TIER =
			new StandStatFormulas.BlockMiningTier.VanillaTierWrapper(Tiers.WOOD);
	private static final AttributeModifier SC_NO_ARMOR_MOVEMENT_SPEED_BOOST = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_armor_movement_speed"), 1.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	private static final AttributeModifier SC_NO_ARMOR_ATTACK_SPEED_BOOST = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_armor_attack_speed"), 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	private static final AttributeModifier SC_NO_ARMOR = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_armor"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private static final AttributeModifier SC_NO_ARMOR_TOUGHNESS = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_armor_toughness"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private static final AttributeModifier SC_NO_ARMOR_DURABILITY_DECREASE = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_armor_durability"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private static final AttributeModifier SC_NO_RAPIER_DAMAGE_DECREASE = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_rapier_damage"), -0.25, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	private static final AttributeModifier SC_NO_RAPIER_ATTACK_SPEED_DECREASE = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_rapier_attack_speed"), -0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	private static final double SILVER_CHARIOT_RAPIER_RANGE = 1;
	private static final AttributeModifier SC_NO_RAPIER_BLOCK_RANGE_DECREASE = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_rapier_block_range"), -SILVER_CHARIOT_RAPIER_RANGE, AttributeModifier.Operation.ADD_VALUE);
	private static final AttributeModifier SC_NO_RAPIER_ENTITY_RANGE_DECREASE = new AttributeModifier(
			JojoMod.resLoc("silver_chariot_no_rapier_entity_range"), -SILVER_CHARIOT_RAPIER_RANGE, AttributeModifier.Operation.ADD_VALUE);
	private static final int SILVER_CHARIOT_RAPIER_FIRE_TICKS = 300;
	private static final ResourceLocation RAPIER_DEFLECT = JojoMod.resLoc("rapier_deflect");
	private static final ResourceLocation RAPIER_HIT = JojoMod.resLoc("rapier_hit");
	private static final ResourceLocation RAPIER_PROJECTILE = JojoMod.resLoc("rapier_projectile");
	private static final ResourceLocation RAPIER_BLOCK = JojoMod.resLoc("rapier_block");
	private static final ResourceLocation FLAME_RAPIER = JojoMod.resLoc("flame_rapier");
	private static final ResourceLocation RAPIER_EXTINGUISH = JojoMod.resLoc("rapier_extinguish");
	private static final AttributeModifier ATTACK_DAMAGE_ARMS_ONLY = new AttributeModifier(
			JojoMod.resLoc("stand_arms_only_attack_damage"), -0.25, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private static final AttributeModifier DURABILITY_ARMS_ONLY = new AttributeModifier(
			JojoMod.resLoc("stand_arms_only_durability"), -0.25, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private static final AttributeModifier PRECISION_ARMS_ONLY = new AttributeModifier(
			JojoMod.resLoc("stand_arms_only_precision"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	
	protected ResourceLocation standId;
	protected EntityDimensions standDimensions;
	protected static final EntityDataAccessor<Byte> STAND_FLAGS = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.BYTE);
	protected static final EntityDataAccessor<Byte> ARMS_ONLY_MODE = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.BYTE);
	protected static final EntityDataAccessor<Boolean> SWING_OFF_HAND = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.BOOLEAN);
	protected static final EntityDataAccessor<Integer> USER_ID = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.INT);
	protected static final EntityDataAccessor<Integer> NO_BLOCKING_TICKS = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.INT);
	protected static final EntityDataAccessor<Integer> BARRAGE_CLASH_OPPONENT_ID = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.INT);
	static final EntityDataAccessor<Byte> MANUAL_MOVEMENT_LOCK = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.BYTE);
	protected WeakReference<LivingEntity> userRef = new WeakReference<>(null);
	// set only by a summon for a simulated user (EntitySimulations.madeFor); read from the super constructors on
	@Nullable
	private WeakReference<Entity> simulationMaker;
	protected StandPower userPower;
	// the user's Stand slot this Stand is of (StandSlots): 0 for its ordinary Stand power; in the spawn data
	private int standSlot;
	// client: between the add packet and the spawn data the slot is not known, so the Stand binds to its power after both
	private boolean awaitingSpawnData;
	private Optional<PlayerClientBroadcastedSettings> playerSettings = Optional.empty();
	protected final LivingComponentAction standAction;
	private final ManualStandMovementLock manualMovementLocks = new ManualStandMovementLock(this);
	
	protected static final EntityDataAccessor<Float> FINISHER_VALUE = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.FLOAT);
	protected static final EntityDataAccessor<Float> LAST_HEAVY_FINISHER_VALUE = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.FLOAT);
	/** Another number each time the meter's hold begins anew, which its value alone does not tell a client. */
	private static final EntityDataAccessor<Byte> FINISHER_HOLDS = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Byte> HELD_ITEM_LOCKS = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.BYTE);
	// the lane width of its user's formation, set on a Stand of an extra slot (StandSlotHolder#refreshFormation)
	private static final EntityDataAccessor<Float> FORMATION_WIDTH = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> OWNER_ACTION_RATE = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> OWNER_MOTION_RATE = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.FLOAT);
	// a Stand of a Stand-only mob (MobStandAI) aims on its own at the mob's Stand AI target, which clients need to place it
	private static final EntityDataAccessor<Boolean> AIMED_BY_MOB_AI = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> MOB_AI_TARGET_ID = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> DATA_BABY_ID = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Float> DATA_VISUAL_SCALE = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> DATA_STAT_SCALE = SynchedEntityData.defineId(StandEntity.class, EntityDataSerializers.FLOAT);
	
	public double Y_OFFSET = 0.2;
	public StandOffsetFromUser offsetFromUser;
    public double rangeEfficiency = 1;
    public double staminaCondition = 1;
	private boolean distanceStrengthDecayEnabled = true;
	@Nullable
	private StandControlType standTypeControl;
    public Lerp.FloatValue modelAlpha = new Lerp.FloatValue(1);
	public int summonLockTicks;
	public int gradualSummonWeaknessTicks;
	private boolean summonLockCountedThisTick;
	private int summonPoseRandomByte;
	private int alphaTicks;
	public int overlayTickCount;
	private boolean noFireAnimFrame;
	private int silverChariotRapierFireTicks;
	private float blockDamage = 0;
	private float prevBlockDamage = 0;
	private boolean wasDamageBlocked;
	public int barrageHits;
	private boolean barrageParryAccumulating;
	private int barrageParryCount;
	private Optional<Entity> barrageClashOpponent = Optional.empty();
	private int lastStandSwingTick;
	private boolean alternateAdditionalSwing;
	// Per light punch, the punch of its combo this Stand played last. Neither saved nor synced: the server and the
	// user's client both run every punch action, and each fills it from those.
	private final Map<String, String> lastComboPunch = new HashMap<>();
	private static final Map<LivingEntity, StandAttackInvulState> STAND_ATTACK_INVUL = Collections.synchronizedMap(new WeakHashMap<>());
	
	public ClientStandEntityStuff clientStuff;

	private static final class StandAttackInvulState {
		private float lastStandDamage;
		private int expiresAtTick;
	}

	public StandEntity(EntityType<? extends StandEntity> type, Level level) {
		super(type, level);
		this.standAction = LivingComponentAction.getComponent(this);
		this.offsetFromUser = StandOffsetFromUser.createDefault(this);
		if (level.isClientSide()) {
			this.clientStuff = new ClientStandEntityStuff();
		}
		if (!level.isClientSide()) {
			this.summonPoseRandomByte = random.nextInt(128);
		}
	}
	
	@Override
	@Nullable
	public Entity simulationMaker() {
		WeakReference<Entity> maker = simulationMaker;
		return maker != null ? maker.get() : null;
	}

	@Override
	public void setSimulationMaker(@Nullable Entity maker) {
		simulationMaker = new WeakReference<>(maker);
	}

	public StandEntity withStandType(StandType standType) {
		if (isAddedToLevel()) throw new IllegalStateException();
		initStandTypeState(standType);
		return this;
	}

	private void initStandTypeState(StandType standType) {
		this.standId = standType.getId();
		this.standTypeControl = standType.getStandControlType();
		initStandStatsValues(standType.getStandStats());
		if (standType instanceof EntityStandType entityStandType) {
			standDimensions = entityStandType.standDimensions;
			distanceStrengthDecayEnabled = entityStandType.usesDistanceStrengthDecay();
			this.refreshDimensions();
		}
		initSilverChariotArmorAttributes();
		initSummonAlphaTicks(standType.getStandStats().speed());
	}

	public EntityDimensions getStandDimensions() {
		return standDimensions;
	}

	/** Whether this Stand weakens with its distance from its user under remote control (its type's setting). */
	public boolean usesDistanceStrengthDecay() {
		return distanceStrengthDecayEnabled;
	}

	/** The control type of the Stand type this entity was made for, also one the registries do not hold. */
	@Nullable
	public StandControlType getStandTypeControl() {
		return standTypeControl;
	}

	/**
	 * This Stand's own melee rule now (StandMeleeReach), or null for the core's: its type's row, else its control type's.
	 * Asked often and on both logical sides, so answer from synced state.
	 */
	@Nullable
	public MeleeReachProfile getMeleeReachProfile() {
		return null;
	}

	@Override
	public EntityDimensions getDefaultDimensions(Pose pose) {
		return standDimensions != null ? standDimensions : super.getDefaultDimensions(pose);
	}

	@Override
	public boolean isBaby() {
		return entityData.get(DATA_BABY_ID);
	}

	// The user's age is already part of SCALE, including the intermediate growth stages.
	@Override
	public float getAgeScale() {
		return 1.0F;
	}

	float userVisualScale() {
		return entityData.get(DATA_VISUAL_SCALE);
	}

	private void initSilverChariotArmorAttributes() {
		if (!isSilverChariotStand()) {
			return;
		}
		if (getAttribute(Attributes.ARMOR) != null) {
			getAttribute(Attributes.ARMOR).setBaseValue(SILVER_CHARIOT_ARMOR);
		}
		if (getAttribute(Attributes.ARMOR_TOUGHNESS) != null) {
			getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(SILVER_CHARIOT_ARMOR_TOUGHNESS);
		}
		if (getAttribute(Attributes.BLOCK_INTERACTION_RANGE) != null) {
			getAttribute(Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(DEFAULT_ATTACK_RANGE + SILVER_CHARIOT_RAPIER_RANGE);
		}
		if (getAttribute(Attributes.ENTITY_INTERACTION_RANGE) != null) {
			getAttribute(Attributes.ENTITY_INTERACTION_RANGE).setBaseValue(DEFAULT_ATTACK_RANGE + SILVER_CHARIOT_RAPIER_RANGE);
		}
	}

	private void initSummonAlphaTicks(double speed) {
		if (isArmsOnlyMode()) {
			this.summonLockTicks = 0;
			this.gradualSummonWeaknessTicks = 0;
			this.alphaTicks = 0;
			return;
		}
		this.summonLockTicks = StandStatFormulas.getSummonLockTicks(speed);
		this.gradualSummonWeaknessTicks = 0;
		this.alphaTicks = this.summonLockTicks;
	}

	public int getSummonPoseRandomByte() {
		return summonPoseRandomByte;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(USER_ID, -1);
		builder.define(STAND_FLAGS, defaultStandFlags());
		builder.define(ARMS_ONLY_MODE, (byte) 0);
		builder.define(SWING_OFF_HAND, false);
		builder.define(FINISHER_VALUE, 0f);
		builder.define(LAST_HEAVY_FINISHER_VALUE, 0f);
		builder.define(FINISHER_HOLDS, (byte) 0);
		builder.define(NO_BLOCKING_TICKS, 0);
		builder.define(BARRAGE_CLASH_OPPONENT_ID, -1);
		builder.define(MANUAL_MOVEMENT_LOCK, (byte) 0);
		builder.define(HELD_ITEM_LOCKS, (byte) 0);
		builder.define(FORMATION_WIDTH, 0.0F);
		builder.define(OWNER_ACTION_RATE, 1.0F);
		builder.define(OWNER_MOTION_RATE, 1.0F);
		builder.define(AIMED_BY_MOB_AI, false);
		builder.define(MOB_AI_TARGET_ID, -1);
		builder.define(DATA_BABY_ID, false);
		builder.define(DATA_VISUAL_SCALE, 1.0F);
		builder.define(DATA_STAT_SCALE, 1.0F);
	}
	
	// it joined its level once: a Stand not in it now (hidden in a section nothing loads) is still in its storage
	private boolean joinedLevel;

	/*
	 * NeoForge marks an entity out of its level when its section is hidden (ServerLevel's onTrackingEnd calls
	 * onRemovedFromLevel) and never back when the section is shown again (onTrackingStart does not call
	 * onAddedToLevel). A Stand that ticks again in its level is in it: its held sounds and summon checks ask.
	 */
	private void markInLevelAgain() {
		if (joinedLevel && !isAddedToLevel() && !isRemoved() && level() instanceof ServerLevel serverLevel
				&& serverLevel.isPositionEntityTicking(blockPosition())) {
			onAddedToLevel();
		}
	}

	@Override
	public void onAddedToLevel() {
		super.onAddedToLevel();
		joinedLevel = true;
		if (standHasNoGravity) {
			setNoGravity(true);
		}
		if (standCanHaveNoPhysics) {
			noPhysics = true;
		}
	}
	

	public PrevRotations rotO = new PrevRotations();
	private boolean headTurnedToTaskTarget;
	private boolean summonPoseEnded;
	@Override
	public void tick() {
		if (standId == null && !level().isClientSide()) {
			discard();
			return;
		}
		StandPower slotPower = getSlotPower();
		LivingEntity host = slotPower != null ? slotPower.getUser() : null;
		if (host != null) {
			StandSlotScope.run(host, slotPower, this::tickStandEntity);
		}
		else {
			tickStandEntity();
		}
	}

	private void tickStandEntity() {
		try (var scope = PowerAbilityScope.open(getUser(), PowerClass.STAND, getStandType(), this)) {
			tickPowerStand();
			if (!level().isClientSide() && !isRemoved()) syncHandItems();
		}
	}

	private void tickPowerStand() {
		fallDistance = 0;
		modelAlpha.set(1, true);
		rotO.rememberAngles(this);
		headTurnedToTaskTarget = false;
		LivingEntity user = getUser();
		Level level = level();
		if (!level.isClientSide()) {
			if (requiresUser() && (user == null || user.isRemoved())) {
				this.remove(user != null ? user.getRemovalReason() : RemovalReason.DISCARDED);
				return;
			}
			markInLevelAgain();
			if (user != null && entityData.get(USER_ID) != user.getId()) {
				// PlayerList.respawn changes the new player's id after the clone event.
				entityData.set(USER_ID, user.getId());
				setUserRef(user);
			}
			syncOwnerTimeRates();
			syncMobAIAim(user);
		}
		
		// A fresh summon uses its type's base stats until this first tick. Only size is synced before placement.
		if (standSlot > 0) {
			updateSlotStandStatAttributes();
		}
		else {
			updateStandStatAttributes(this, user);
		}
		if (!level.isClientSide()) {
			syncUserSize();
		}

		super.tick();
		if (!level.isClientSide()) {
			int noBlockingTicks = entityData.get(NO_BLOCKING_TICKS);
			if (noBlockingTicks > 0) {
				entityData.set(NO_BLOCKING_TICKS, noBlockingTicks - 1);
			}
			barrageParryAccumulating = false;
			tickArmsRest();
			// standBodyThroughWalls can change while the server runs
			if (isManuallyControlled() && getCurStandAction() == null) {
				updateNoPhysics();
			}
		}
		
		if (user != null) {
			UtilFunctions.wrapYRotationAngles(user);
			updatePosition(user);
			if (!level.isClientSide()) {
				tickHealth(user);
				syncSilverChariotState(user);
				holdWithinMeleeMovementRange(user);
			}
			updateUserOffset(user);
		}
		// 1.16 checked the reach from where updatePosition put the Stand, before the task's tick (here the action's, after
		// this tick)
		if (!level.isClientSide() && barrageClashOpponentOutOfReach()) {
			setBarrageClashOpponent(null);
		}
		this.xRotO = rotO.xRot;
		this.yRotO = rotO.yRot;
		this.yBodyRotO = rotO.yBodyRot;

		// 1.16 MCUtil.rotateTowards turned the head to the task's target, and an action that then gave the Stand another
		// yaw left the head there; StandEntityAction.rotateStand left the head of a Stand its action moves by itself where
		// it was; otherwise StandEntity.defaultRotation put the head on the yaw
		if (headTurnedToTaskTarget || !isManuallyControlled() && curActionDisablesUserOffset()) {
			yHeadRotO = rotO.yHeadRot;
		}
		else {
			yHeadRot = getYRot();
			yHeadRotO = yRotO;
		}

        updateStrengthMultipliers();
		tickFinisherMeter();
		tickSummonAlpha();
		if (level.isClientSide()) {
			pushOutOfViewBlockingBlock(user);
			tickArmsExtent();
			++overlayTickCount;
			if (user != null) {
				hurtTime = hurtTimeWithUser(hurtTime, user.hurtTime);
			}
		}
	}
	
	/*
	 * 1.16 StandEntity.tickHeadTurn: while the Stand has a task or is in its summon pose its body takes the yaw it starts
	 * the tick with, the yaw an action's tick left it, and that tick's turns leave the body alone (copyRotation,
	 * lookAtPos); otherwise 1.16's LivingEntity.tickHeadTurn, from the Stand's own yaw and movement: the body stays put
	 * within 50 degrees of the yaw, beyond that it closes a fifth of the gap each tick and never trails it by more than
	 * 75 (1.21's turn holds it at 50)
	 */
	@Override
	protected float tickHeadTurn(float yRot, float animStep) {
		// the arms of the arms' mode rest at their user's shoulders, not in a body that turns after them
		if (getCurStandAction() != null || isInSummonPose() || isArmsOfMode()) {
			yBodyRot = getYRot();
			return animStep;
		}
		yBodyRot += Mth.wrapDegrees(yRot - yBodyRot) * 0.3F;
		float bodyToYaw = Mth.wrapDegrees(getYRot() - yBodyRot);
		boolean backwards = bodyToYaw < -90.0F || bodyToYaw >= 90.0F;
		bodyToYaw = Mth.clamp(bodyToYaw, -75.0F, 75.0F);
		yBodyRot = getYRot() - bodyToYaw;
		if (bodyToYaw * bodyToYaw > 2500.0F) {
			yBodyRot += bodyToYaw * 0.2F;
		}
		return backwards ? -animStep : animStep;
	}

	// 1.16 StandPose.SUMMON: on the server until the Stand's first task, on a client until its summon animation ended, at
	// once for an arms-only Stand (StandEntity.getCurPose)
	private boolean isInSummonPose() {
		return !summonPoseEnded && !(level().isClientSide() && isArmsOnlyMode());
	}

	/** Client: the Stand's summon animation is over or it has none (1.16 StandEntity.onSetPoseAnimEnded). */
	@ApiStatus.Internal
	public void endSummonPose() {
		summonPoseEnded = true;
	}

	/*
	 * 1.16 TimeStop.perform set TimeStop.ANIM on its client Stand (setStandPose), which StandEntity.getCurPose drew before
	 * anything else, its clip's PERFORM section at the Stand's own pace (setPoseTime), until the clip ended
	 * (onSetPoseAnimEnded) or the Stand's task changed.
	 */
	@Nullable private EntityActionInstance performPoseAction;
	private int performPoseStartTick;

	/** An action of its user that poses its Stand leaves its perform pose on the Stand as it performs. */
	@ApiStatus.Internal
	public void setPerformPose(EntityActionInstance action) {
		performPoseAction = action;
		performPoseStartTick = tickCount;
	}

	/**
	 * The action whose perform pose the Stand still plays: none once the client found its clip ended
	 * ({@link #endPerformPose}) or once the Stand's own slot holds an action (1.16: a new task replaced the pose).
	 */
	@ApiStatus.Internal
	@Nullable
	public EntityActionInstance getPerformPose() {
		if (performPoseAction != null) {
			EntityActionInstance ownAction = LivingComponentAction.getCurEntityAction(this);
			if (ownAction != null && !ownAction.isOver()) {
				performPoseAction = null;
			}
		}
		return performPoseAction;
	}

	/** The Stand's ticks since its perform pose was set. */
	@ApiStatus.Internal
	public float getPerformPoseTicks(float partialTick) {
		return tickCount - performPoseStartTick + partialTick;
	}

	/** Client: the perform pose's clip is over (1.16 StandEntity.onSetPoseAnimEnded). */
	@ApiStatus.Internal
	public void endPerformPose() {
		performPoseAction = null;
	}

	/**
	 * The server tells the clients that the action its user's Stand-power slot holds leaves its perform pose now, or, on
	 * the user's own client, the charge that client let go of itself ({@link #awaitPerformPoseEvent}).
	 */
	@ApiStatus.Internal
	public static final byte PERFORM_POSE_EVENT = 100;
	// a round trip of up to 2 s
	private static final int RELEASED_POSE_WAIT_TICKS = 40;
	@Nullable private ReleasedCharge releasedCharge;
	private int releasedPoseTick;

	/**
	 * The charge its user's own client let go of and the frame of its pose as it was let go of (the copy loses its phase as
	 * that client clears its slot).
	 */
	@ApiStatus.Internal
	public record ReleasedCharge(EntityActionInstance action, @Nullable ActionPhase phase, float fullTicks, float phaseTicks,
			float phaseCompletion) {}

	/**
	 * Client: its user's own client let go of this charge before the server decided the release; the Stand takes its pose
	 * only from the server's {@link #PERFORM_POSE_EVENT}, sent if the release started a time stop (1.16 posed only a time
	 * stop that performed), and keeps the charge's pose until then ({@link #getReleasedChargePose}).
	 */
	@ApiStatus.Internal
	public void awaitPerformPoseEvent(EntityActionInstance released) {
		float phaseTicks = released.getAnimPhaseTick(0.0F);
		float phaseLength = released.getAnimPhaseLength();
		releasedCharge = new ReleasedCharge(released, released.getPhase(), released.getAnimFullTicksPassed(0.0F), phaseTicks,
				phaseLength > 0.0F ? Math.min(phaseTicks / phaseLength, 1.0F) : 1.0F);
		releasedPoseTick = tickCount;
	}

	/**
	 * Client: the charge its user's own client let go of, whose pose the Stand keeps while the server has not answered the
	 * release, as the other clients keep their copy of the charge in its slot until then, so no idle shows between the
	 * charge and the release pose: until the server's {@link #PERFORM_POSE_EVENT}, its clearing of the user's Stand-power
	 * slot without one (a refused release: {@link #onUsersStandPowerSlotCleared}), or the end of the wait.
	 */
	@ApiStatus.Internal
	@Nullable
	public ReleasedCharge getReleasedChargePose() {
		if (releasedCharge != null && tickCount - releasedPoseTick > RELEASED_POSE_WAIT_TICKS) {
			releasedCharge = null;
		}
		return releasedCharge;
	}

	/**
	 * Client: the server cleared the user's Stand-power slot. It sends its PERFORM_POSE_EVENT before that, so a charge let
	 * go of that is still waiting was refused: its Stand goes back to its idle.
	 */
	@ApiStatus.Internal
	public static void onUsersStandPowerSlotCleared(LivingEntity user) {
		StandEntity stand = StandUtil.getSummonedStand(user);
		if (stand != null) {
			stand.releasedCharge = null;
		}
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id == PERFORM_POSE_EVENT) {
			LivingEntity user = getUser();
			EntityActionInstance action = user != null ? LivingComponentAction.getCurEntityAction(user, PowerClass.STAND) : null;
			if ((action == null || !action.posesItsStand() || action.getPerformer() != this)
					&& tickCount - releasedPoseTick <= RELEASED_POSE_WAIT_TICKS) {
				action = releasedCharge != null ? releasedCharge.action() : null;
			}
			releasedCharge = null;
			if (action != null && action.posesItsStand() && action.getPerformer() == this && getPerformPose() == null) {
				setPerformPose(action);
			}
			return;
		}
		super.handleEntityEvent(id);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		pickUpItemEntities();
	}
	
	@Override
	public void remove(Entity.RemovalReason reason) {
		// whatever the reason: a Stand is saved nowhere, and neither is what it holds
		if (level() instanceof ServerLevel) {
			dropEquipment(/*level*/);
		}
		super.remove(reason);
	}

	@Override
	public void startSeenByPlayer(ServerPlayer player) {
		super.startSeenByPlayer(player);
		LivingEntity user = getUser();
		if (user != null && player.is(user) && player.isAlive()) {
			StandEntityManualControlToggle.off(level(), this, false);
			// ServerEntity sends the entity's pairing bundle before this callback.
			openStandHandsContainer();
		}
	}

	
	@Override
	public void setUserAndPower(LivingEntity user, StandPower power) {
		if (!level().isClientSide()) {
			entityData.set(USER_ID, user.getId());
			// 1.16 bound the Stand to this user object. The id lookup misses a user that is out of the
			// level (a player being respawned), and a respawned player later reuses that id.
			if (userRef.get() != user) {
				setUserRef(user);
				playerSettings = user instanceof Player player
						? PlayerClientBroadcastedSettings.getPlayerSettings(player)
						: Optional.empty();
			}
			standSlot = power != null ? power.getSlot() : 0;
		}
		this.userPower = power;
		if (!level().isClientSide()) {
			syncOwnerTimeRates();
			// The formation and the first placement both need the Stand's actual width before it joins the level.
			syncUserSize();
		}
	}

	/** Whether body motion is paced separately from the Stand's lifecycle and follow update. */
	public boolean hasOwnerTime() {
		return level().isClientSide() ? hasUser() : EntityTimeRates.timeSubject(this) != this;
	}

	/** The action clock as seen by the server and the tracked client Stand. */
	public float ownerTimeActionRate() {
		return level().isClientSide() && hasUser() ? entityData.get(OWNER_ACTION_RATE)
				: EntityTimeRates.standRate(EntityTimeRates.Channel.STAND_ACTIONS, this);
	}

	/** The multiplier on authored relative movement. World-space owner translation is separate. */
	public float ownerTimeMotionRate() {
		if (!hasOwnerTime()) {
			return 1.0F;
		}
		return level().isClientSide() ? entityData.get(OWNER_MOTION_RATE)
				: EntityTimeRates.standRate(EntityTimeRates.Channel.MOTION, this);
	}

	private void syncOwnerTimeRates() {
		entityData.set(OWNER_ACTION_RATE, ownerTimeActionRate());
		entityData.set(OWNER_MOTION_RATE, ownerTimeMotionRate());
	}

	/** The user's Stand slot this Stand is of (StandSlots): 0 for its ordinary Stand power. */
	public int getStandSlot() {
		return standSlot;
	}

	/** The power of the extra Stand slot this Stand is of; null for an ordinary Stand. */
	@Nullable
	public StandPower getSlotPower() {
		return standSlot > 0 ? getUserPower() : null;
	}

	/** Server: the lane width of the user's formation (StandFormation), for a Stand of an extra slot. */
	@ApiStatus.Internal
	public void setFormationWidth(float width) {
		if (standSlot > 0) {
			entityData.set(FORMATION_WIDTH, width);
		}
	}

	/** Where this Stand's lane puts it from its offset, in the frame the offset turns in; zero for slot 0's Stand. */
	public Vec3 getFormationShift() {
		return standSlot > 0 ? StandFormation.shift(standSlot, entityData.get(FORMATION_WIDTH)) : Vec3.ZERO;
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> dataParameter) {
		super.onSyncedDataUpdated(dataParameter);
		if (STAND_FLAGS.equals(dataParameter)) {
			noPhysics = getStandFlag(StandFlag.NO_PHYSICS);
		}
		else if (USER_ID.equals(dataParameter)) {
			updateUserFromNetwork(entityData.get(USER_ID));
		}
		else if (ARMS_ONLY_MODE.equals(dataParameter)) {
			onArmsOnlyModeUpdated();
		}
		else if (SWING_OFF_HAND.equals(dataParameter)) {
			swingingArm = getCurrentPunchingHand();
		}
		else if (BARRAGE_CLASH_OPPONENT_ID.equals(dataParameter)) {
			barrageClashOpponent = Optional.ofNullable(level().getEntity(entityData.get(BARRAGE_CLASH_OPPONENT_ID)));
		}
		else if (MANUAL_MOVEMENT_LOCK.equals(dataParameter)) {
			manualMovementLocks.onEntityDataUpdated(this);
		}
		else if (DATA_VISUAL_SCALE.equals(dataParameter)) {
			// Pairing sends entity data before the attributes. Set the eye and hitbox for that first frame too.
			setBodyScaleModifier(Attributes.SCALE, userVisualScale());
			appliedScale = getScale();
			refreshDimensions();
			LivingEntity user = !level().isClientSide() ? getUser() : null;
			if (user != null && (isAddedToLevel() || summonPlace != null)) {
				StandSlotHolder.onSummonedStandChanged(user);
			}
		}
		else if (FINISHER_HOLDS.equals(dataParameter)) {
			if (level().isClientSide() && entityData.get(FINISHER_HOLDS) != 0) {
				noFinisherDecayTicks = FINISHER_NO_DECAY_TICKS;
			}
		}
		else if (DATA_STAT_SCALE.equals(dataParameter)) {
			// Vanilla does not sync either of these attributes to observers.
			float scale = entityData.get(DATA_STAT_SCALE);
			setBodyScaleModifier(Attributes.ATTACK_DAMAGE, scale);
			setBodyScaleModifier(Attributes.ATTACK_KNOCKBACK, scale);
		}
	}
	
	@Override
	public void tickStand(LivingEntity user, StandPower userStand) {
		if (!user.level().isClientSide() && this.isRemoved()) {
			userStand.setSummonedStand(null);
			userStand.sendStandEntityLink(0);
		}
	}
	
	@Override
	public StandEntity getStandEntity() {
		return this;
	}
	
	/**
	 * Careful - the user's entity might not always be loaded on client in case of long-ranged Stands.
	 */
	@Nullable
	public LivingEntity getUser() {
		if (hasUser()) {
			LivingEntity user = userRef.get();
			// Only the client looks the user up again by id. On the server a Stand whose user is gone must not
			// pass to another entity with that id (the respawned player), whose StandPower does not own it.
			if (user == null && level().isClientSide()) {
				user = lookupUser(entityData.get(USER_ID));
				if (user != null) {
					setUserRef(user);
				}
			}
			return user;
		}
		return null;
	}

	public Optional<PlayerClientBroadcastedSettings> getUserBroadcastedSettings() {
		return playerSettings;
	}

	@Nullable
	public StandPower getUserPower() {
		if (userPower == null && hasUser()) {
			LivingEntity user = getUser();
			if (user != null) {
				userPower = standSlot > 0 ? StandSlots.power(user, standSlot) : StandPower.get(user);
			}
		}
		return userPower;
	}

	/**
	 * Whether this Stand is gone while its user, alive in its level, still has it: recalled, or otherwise unsummoned. The
	 * owner's rule of 2026-11-05: what it left in the world goes on, and ends by its own rules or with its user's death,
	 * logout or loss of the Stand. A server-side question.
	 */
	public boolean isRecalled() {
		if (isAlive()) {
			return false;
		}
		LivingEntity user = getUser();
		if (user == null || user.isRemoved() || !user.isAlive() || user.level() != level()) {
			return false;
		}
		StandPower power = standSlot > 0 ? getUserPower() : StandPower.get(user);
		return power != null && power.hasPower() && power.getPowerType().getId().equals(standId);
	}

	protected final boolean hasUser() {
		return entityData.get(USER_ID) >= 0;
	}
	
	protected void updateUserFromNetwork(int userId) {
		LivingEntity user = lookupUser(userId);
		setUserRef(user);
		if (user != null) {
			if (user instanceof Player player) {
				playerSettings = PlayerClientBroadcastedSettings.getPlayerSettings(player);
			}
			else {
				playerSettings = Optional.empty();
			}
			if (level().isClientSide() && !awaitingSpawnData) {
				bindToUserPower(user);
			}
		}
		else {
			playerSettings = Optional.empty();
		}
	}

	// client: the Stand is its user's summoned one, in its slot
	private void bindToUserPower(LivingEntity user) {
		StandPower standPower = standSlot > 0 ? ClientStandSlots.getOrCreate(user, standSlot) : StandPower.get(user);
		if (standPower != null && standPower.getSummonedStand() != this) {
			standPower.setSummonedStand(this);
		}
	}

	@Nullable
	protected LivingEntity lookupUser(int userId) {
		Entity user = level().getEntity(userId);
		return user instanceof LivingEntity living ? living : null;
	}
	
	protected void setUserRef(LivingEntity userEntity) {
		this.userRef = new WeakReference<>(userEntity);
	}
	
	
	public void updatePosition(LivingEntity user) {
		if (ModStatusEffects.isStunned(this)) return;
		if (isFollowingUser()) {
			if (user != null) {
				EntityActionInstance curAction = standAction.getAction();
				if (curAction != null && !curAction.isOver()) {
					curAction.updateStandOffset(this);
				}
				Vec3 pos = offsetFromUser.getPosition(user);
				// 1.16 StandEntity.taskOffset: a sneaking user's Stand drops its y only while it has no task
				// (the arms of the arms' mode rest without one between a blow and their way back)
				if (getCurStandAction() == null && user.isShiftKeyDown() && !isArmsOfMode()) {
					pos = new Vec3(pos.x, user.getY(), pos.z);
				}
				if (!isArmsOnlyMode()) {
					pos = collideNextPos(pos);
				}
				pos = limitStrikeFlight(user, pos);
				pos = keepInTickingChunk(user, pos);
				setPos(pos.x, pos.y, pos.z);
				defaultRotation(user);
				curAction = standAction.getAction();
				if (curAction != null) {
					curAction.applyStandUserRotation(this, user);
				}
			}
			lookAtCurTarget(rotO);
		}
		else if (isManuallyControlled()) {
			moveStandManualControl();
		}
		// 1.16 StandEntity.defaultRotation turned any Stand neither manually controlled nor remote-fixed, one being
		// retracted too, unless its task's target turned it or its action moved it by itself (StandEntityAction.rotateStand)
		else if (!lookAtTaskTarget() && user != null && isBeingRetracted() && followingUserIsEnabled()
				&& !curActionDisablesUserOffset()) {
			defaultRotation(user);
		}
		if (isBeingRetracted() && user != null) {
			if (!isCloseToUser()) {
				Vec3 targetPos = offsetFromUser.getPosition(user);
				Vec3 movementVec = targetPos.subtract(position());
				setDeltaMovement(movementVec.normalize().scale(getAttributeValue(Attributes.MOVEMENT_SPEED)));
			}
			else {
				setDeltaMovement(Vec3.ZERO);
				setStandFlag(StandFlag.BEING_RETRACTED, false);
			}
		}
	}
	
	/*
	 * Server, owner 2026-11-01: a Stand that reaches out flies out to strike and back at its own speed (StandMeleeReach), so
	 * while it is going to or coming from a place past its usual ones it moves that far a tick relative to its user; its
	 * clients glide between offsets as before (StandOffsetFromUser.LERP_TIME)
	 */
	private Vec3 limitStrikeFlight(LivingEntity user, Vec3 pos) {
		Vec3 current = _offsetFromUserVec;
		if (level().isClientSide() || current == null || !StandMeleeReach.usesMeleeReach(this)) {
			return pos;
		}
		Vec3 userPos = user.position();
		Vec3 target = pos.subtract(userPos);
		double away = StandMeleeReach.awayDistance(this);
		if (target.lengthSqr() <= away * away && current.lengthSqr() <= away * away) {
			return pos;
		}
		Vec3 step = target.subtract(current);
		double speed = StandMeleeReach.flightSpeed(this);
		if (step.lengthSqr() <= speed * speed) {
			return pos;
		}
		return userPos.add(current.add(step.normalize().scale(speed)));
	}

	/*
	 * At the edge of a lone user's ticking area his place beside him may lie in a chunk that does not tick entities. A
	 * Stand set there never ticks, so it stays his summoned Stand and never acts on a key; bringAlongIfLeftBehind put it
	 * back beside him, into the same chunk. It stands on him instead, where it ticks.
	 */
	private Vec3 keepInTickingChunk(LivingEntity user, Vec3 pos) {
		if (level() instanceof ServerLevel serverLevel && !serverLevel.isPositionEntityTicking(BlockPos.containing(pos))
				&& serverLevel.isPositionEntityTicking(user.blockPosition())) {
			return user.position();
		}
		return pos;
	}

	public Vec3 collideNextPos(Vec3 pos) {
		if (noPhysics) {
			return pos;
		}
		AABB collisionBox = getBoundingBox();
		double height = collisionBox.getYsize();
		double width = collisionBox.getXsize();
		if (height > width) {
			collisionBox = new AABB(
					collisionBox.minX,
					collisionBox.maxY - Math.max(height * 0.5, width),
					collisionBox.minZ,
					collisionBox.maxX,
					collisionBox.maxY,
					collisionBox.maxZ);
		}
		Vec3 movement = pos.subtract(position());
		CollisionHelper.BlockCollisionResult collision = CollisionHelper.collideBoundingBox(
				movement, collisionBox, level(), CollisionContext.of(this));
		return position().add(collision.x, collision.y, collision.z);
	}
	
	// 1.16 StandEntity.defaultRotation, which an add-on could replace for a user that is not a player
	private void defaultRotation(LivingEntity user) {
		if (faceMobAITarget()) {
			return;
		}
		if (user instanceof Player || !StandDefaultRotationRules.rotate(this, user)) {
			copyStandUserRotation(user);
		}
	}

	public void copyStandUserRotation(LivingEntity user) {
		offsetFromUser.copyRotation(user, level().isClientSide());
	}
	
	public boolean lookAtCurTarget(PrevRotations rotO) {
		if (lookAtTaskTarget()) {
			return true;
		}
		EntityActionInstance curAction = standAction.getAction();
		// 1.16 StandEntity.defaultRotation: without an action the Stand looks where its user looks, whatever entity the aim
		// holds
		if (curAction == null) {
			return false;
		}
		ActionTarget lookTarget = curAction.standRotationTarget;
		if (lookTarget == null) {
			lookTarget = ActionTarget.EMPTY;
		}
		else if (lookTarget.isEmpty(level())) {
			curAction.standRotationTarget = null;
			lookTarget = ActionTarget.EMPTY;
		}
		else if (isHeldEntity(lookTarget)) {
			lookTarget = ActionTarget.EMPTY;
		}
		return lookAtTarget(lookTarget, true);
	}

	/**
	 * Whether the target is the entity this Stand holds (LivingComponentGrab), which no look, task turn or strike turn faces:
	 * the held entity hangs from the Stand's own hand and is placed every tick from the Stand's body yaw and pose
	 * (LivingComponentGrab#setGrabbedPos), so each turn to it moved it again and the Stand chased its own hand, its head
	 * twitching. The Stand keeps the rotation it copied from its user instead.
	 */
	public boolean isHeldEntity(@Nullable ActionTarget target) {
		if (target == null || target.getType() != TargetType.ENTITY) {
			return false;
		}
		LivingEntity held = LivingComponentGrab.getEntityGrabbedBy(this);
		return held != null && (target.getMainEntity() == held || target.sameTarget(new ActionTarget(held)));
	}

	/**
	 * 1.16 StandEntityTask.rotateStand: on every tick the current action's task holds a target
	 * ({@link EntityActionInstance#getTaskTarget}) and the Stand is not manually controlled, the action turns the Stand to
	 * it ({@link StandEntityAbility#rotateStandTowardsTarget}), whether the Stand follows its user or moves by itself. Each
	 * side turns by the target it holds, a client by the one its server sent. The head stays where that turn left it for the
	 * rest of the tick, as 1.16's MCUtil.rotateTowards set it, even if the Stand's yaw is turned elsewhere after it. A task
	 * target that is the entity the Stand holds ({@link #isHeldEntity}) turns nothing and counts as none.
	 * @return whether the task held a target
	 */
	public boolean lookAtTaskTarget() {
		EntityActionInstance curAction = standAction.getAction();
		if (curAction == null || isManuallyControlled() || !(curAction.ability instanceof StandEntityAbility standAbility)) {
			return false;
		}
		ActionTarget taskTarget = curAction.getTaskTarget(level());
		if (taskTarget.getType() == TargetType.EMPTY || isHeldEntity(taskTarget)) {
			return false;
		}
		headTurnedToTaskTarget = true;
		standAbility.rotateStandTowardsTarget(this, curAction, taskTarget);
		return true;
	}

	/**
	 * Server: 1.16 StandEntity.setTaskTarget, which server code called on any Stand, another's too (RHCP's counterattack
	 * dropped the target of the Stand it hit with setTaskTarget(new ActionTarget(null))): the task of the current action
	 * holds the target if it keeps it, nothing for null or {@link ActionTarget#EMPTY}; the Stand turns as its task holds,
	 * and tracking clients get the change ({@link EntityActionInstance#setTaskTarget}). Nothing without an action.
	 */
	public void setTaskTarget(@Nullable ActionTarget target) {
		EntityActionInstance curAction = standAction.getAction();
		if (curAction != null) {
			curAction.setTaskTarget(target);
		}
	}

	public Vec3 getPosToLookAt(ActionTarget target) {
		EntityActionInstance curAction = standAction.getAction();
		if (curAction != null) {
			Vec3 targetOverride = curAction.getStandLookTargetPosition(this, target);
			if (targetOverride != null) {
				return targetOverride;
			}
		}
		return switch (target.getType()) {
			case ENTITY -> {
				Entity targetEntity = target.getEntity();
                if (targetEntity != null){
                    // TODO (stand aiming) look closer to where the user is looking (legs/head aiming)
                    double y = targetEntity instanceof LivingEntity ?
                            targetEntity.getEyeY() :
                            (targetEntity.getBoundingBox().minY + targetEntity.getBoundingBox().maxY) / 2.0;
                    yield new Vec3(targetEntity.getX(), y, targetEntity.getZ());
                }
				yield null;
			}
			case BLOCK -> {
				yield Vec3.atCenterOf(target.getBlockPos());
			}
			default -> null;
		};
	}
	
	public boolean lookAtTarget(ActionTarget target, boolean fullyRotateBody) {
		return lookAtPos(getPosToLookAt(target), fullyRotateBody);
	}

	public boolean lookAtPos(@Nullable Vec3 targetPos, boolean fullyRotateBody) {
		if (targetPos != null) {
			Vec2 rotations = MathUtil.lookAnglesTowards(targetPos, this, EntityAnchorArgument.Anchor.EYES);
			if (fullyRotateBody) {
				this.setXRot(rotations.x);
				this.setYRot(rotations.y);

				this.setYHeadRot(this.getYRot());
				// the body is left as 1.16's MCUtil.rotateTowards left it; with a task it takes this yaw as the next tick
				// starts (tickHeadTurn)
			}
			else {
				float maxHeadYRot = 75;
				float f2 = Mth.wrapDegrees(yBodyRot - rotations.y);
				if (Math.abs(f2) < maxHeadYRot) {
					this.setXRot(rotations.x);
					this.setYRot(rotations.y);
					this.setYHeadRot(this.getYRot());
				}
			}
//			this.xRotO = rotO.xRot;
//			this.yRotO = rotO.yRot;
//			this.yHeadRotO = rotO.yHeadRot;
//			this.yBodyRotO = rotO.yBodyRot;
			return true;
		}
		return false;
	}
	
	/**
	 * Server: 1.16 StandEntity.aimWithThisOrUser turned the Stand toward what a punch, a heavy punch or a barrage hit aimed
	 * at, just before the hit (MCUtil.rotateTowards): its yaw and its pitch each by at most attackSpeed / 16 x 18 degrees,
	 * toward an entity's eyes or a block's centre, and its head onto the new yaw; never toward the Stand itself or the entity
	 * it holds ({@link #isHeldEntity}). The Stand keeps that rotation for the rest of the tick, until its next tick turns it
	 * as usual.
	 */
	public void turnTowardsStrike(ActionTarget aimed) {
		if (aimed.getType() == TargetType.EMPTY || aimed.getEntity() == this || isHeldEntity(aimed)) {
			return;
		}
		Vec3 targetPos = StandOffsetFromUser.taskTargetPos(aimed);
		if (targetPos == null) {
			return;
		}
		float maxAngle = (float) getAttackSpeed() / 16.0F * 18.0F;
		Vec3 toTarget = targetPos.subtract(getEyePosition());
		float yRot = getYRot() + Mth.clamp(Mth.degreesDifference(getYRot(), MathUtil.yRotDegFromVec(toTarget)), -maxAngle, maxAngle);
		float xRot = getXRot() + Mth.clamp(Mth.degreesDifference(getXRot(), MathUtil.xRotDegFromVec(toTarget)), -maxAngle, maxAngle);
		setYRot(yRot % 360.0F);
		setXRot(xRot % 360.0F);
		setYHeadRot(yRot);
	}

	protected Vec3 _offsetFromUserVec;
	protected Vec3 _manualControlInput = Vec3.ZERO;
	protected void updateUserOffset(LivingEntity user) {
		if (user != null) {
			this._offsetFromUserVec = this.position().subtract(user.position());
		}
	}
	
	public void manualControlInput(Vec3 motionInput) {
		this._manualControlInput = motionInput;
	}

	// A server position sync (TrDirectEntityPosPacket) re-anchors manual
	// control here; the old offset would pull the Stand back.
	public void resetManualOffset() {
		updateUserOffset(getUser());
	}

	// 1.16 RHCPEntity.moveStandManually: a Stand with gravity walks under manual
	// control (jump key jumps, sneak slows). Other Stands fly.
	public boolean walksUnderManualControl() {
		return false;
	}

	// Up/down part of manual input: flying Stands rise and sink, walking ones
	// leave it to jumps and gravity.
	public double manualControlVerticalInput(boolean jumping, boolean sneaking, double speed) {
		if (walksUnderManualControl()) {
			return 0;
		}
		double y = jumping ? speed : 0;
		if (sneaking) {
			y -= speed;
		}
		return y;
	}

	// 1.16 RHCPEntity: a sneaking walker moves at half speed.
	public double manualControlHorizontalSpeed(double speed, boolean sneaking) {
		return sneaking && walksUnderManualControl() ? speed * 0.5 : speed;
	}

	// A walking Stand jumps through LivingEntity.aiStep while the key is held.
	public boolean manualControlJump(boolean jumping) {
		boolean jump = jumping && walksUnderManualControl();
		setJumping(jump);
		return jump;
	}
	
	/**
	 * 1.16 StandEntity.moveStandManually set the input's motion as the Stand's velocity, which LivingEntity.aiStep scaled
	 * by 0.98 on the controlling client and travel then moved it by, once a tick.
	 */
	public static final double MANUAL_STEP_FACTOR = 0.98D;

	/**
	 * The controlling side moves the Stand by this tick's manual input (times {@link #MANUAL_STEP_FACTOR}) once. The step
	 * is not left as the Stand's velocity: travel, which runs first in the next tick, would move it by it again.
	 */
	protected void moveStandManualControl() {
		LivingEntity user = getUser();
		if (user != null && isControlledByLocalInstance()) {
			if (_offsetFromUserVec == null) {
				updateUserOffset(user);
			}
			Vec3 step = _manualControlInput.scale(MANUAL_STEP_FACTOR * ownerTimeMotionRate());
			_manualControlInput = Vec3.ZERO;

			if (_offsetFromUserVec != null) {
				_offsetFromUserVec = _offsetFromUserVec.add(step);
				Vec3 newPos = user.position().add(_offsetFromUserVec);
				move(MoverType.SELF, newPos.subtract(this.position()));
			}
			else {
				move(MoverType.SELF, step);
			}
		}
	}

	@Override
	public void move(MoverType type, Vec3 vec) {
		boolean observingMovement = StandManualMovementObservers.hasObservers();
		Vec3 prePosition = observingMovement ? position() : Vec3.ZERO;
		super.move(type, vec);
		Vec3 postSuperPosition = observingMovement ? position() : Vec3.ZERO;
		boolean horizontalCollisionAfterSuper = observingMovement
				&& horizontalCollision;
		boolean verticalCollisionAfterSuper = observingMovement
				&& verticalCollision;
		
		LivingEntity user = getUser();
		Level level = this.level();
		double ownerDistanceAfterSuperBeforeClamp = Double.NaN;
		double maxMovementRange = Double.NaN;
		boolean rangeCorrectionApplied = false;
		double rangeCorrectionDeltaSqr = 0.0D;
		if (user != null && user.level() == level) {
			// 1.16 StandEntity.move: the Stand's feet are held within the max range of its user's
			double distanceSqr = distanceToSqr(user);
			double distance = Math.sqrt(distanceSqr);
			double range = getMaxRangeForMovement(user);
			if (observingMovement) {
				ownerDistanceAfterSuperBeforeClamp = distance;
				maxMovementRange = range;
			}
			warnManualControlBeyondViewDistance(user, distanceSqr);
			if (distance > range) {
				Vec3 vecToUser = user.position().subtract(position()).scale(1 - range / distance);
				moveWithoutCollision(vecToUser);
				if (observingMovement) {
					rangeCorrectionApplied = true;
					rangeCorrectionDeltaSqr = vecToUser.lengthSqr();
				}
			}
			if (!vec.equals(Vec3.ZERO)) {
				updateUserOffset(user);
			}
		}
		if (observingMovement) {
			Vec3 postPosition = position();
			double actualX = postPosition.x - prePosition.x;
			double actualY = postPosition.y - prePosition.y;
			double actualZ = postPosition.z - prePosition.z;
			double finalOwnerDistance = user != null
					&& user.level() == level
						? distanceTo(user)
						: Double.NaN;
			LogicalSide logicalSide = level.isClientSide()
					? LogicalSide.CLIENT : LogicalSide.SERVER;
			MovePath movePath = level.isClientSide()
					? type == MoverType.SELF
							? MovePath.CLIENT_SELF : MovePath.CLIENT_OTHER
					: type == MoverType.PLAYER
							? MovePath.SERVER_PLAYER : MovePath.SERVER_OTHER;
			StandManualMovementObservers.publish(
					logicalSide, level,
					new StandManualMovementObservers.StandMoveResult(
							movePath,
							user != null ? user.getUUID() : null,
							getUUID(),
							prePosition.x, prePosition.y, prePosition.z,
							prePosition.x + vec.x,
							prePosition.y + vec.y,
							prePosition.z + vec.z,
							postSuperPosition.x, postSuperPosition.y,
							postSuperPosition.z,
							postPosition.x, postPosition.y, postPosition.z,
							vec.lengthSqr(),
							actualX * actualX + actualY * actualY
									+ actualZ * actualZ,
							horizontalCollisionAfterSuper,
							verticalCollisionAfterSuper,
							ownerDistanceAfterSuperBeforeClamp,
							rangeCorrectionApplied,
							rangeCorrectionDeltaSqr,
							finalOwnerDistance, maxMovementRange));
		}
	}

	/*
	 * owner 2026-10-30: a close-range Stand goes past its base reach by the remote control margin (StandMeleeReach); 2026-12-17:
	 * its strict melee distance and melee reach limit hold here too, and not for a Stand whose profile is not melee
	 */
	public double getMaxRangeForMovement(LivingEntity user) {
		boolean closeRange = StandMeleeReach.isCloseRange(this);
		if (PlayerClientBroadcastedSettings.isStandToggleOn(StandToggle.BEYOND_EFFECTIVE_RANGE, user)) {
			return closeRange ? StandMeleeReach.maxReach(this, user, true) : getMaxRange();
		}
		// where it stops weakening (updateStrengthMultipliers): a close-range Stand's effective range of 1 would pin it to its user
		return closeRange ? StandMeleeReach.baseReach(this, user) : getEffectiveRange();
	}

	/*
	 * Server, 2026-12-17 (coordinator's reading of the owner's settings): a melee range that shrinks while the Stand is
	 * under remote control (the strict melee distance or the melee reach limit turned on, its profile or its user's reach
	 * changed) brings it back within it at once. Its own move holds it there only when it moves, and the client that moves
	 * it does so only on input. Not while an action moves it by itself; a Stand left where it was (not following its user)
	 * stays there, as in 1.16, and only its strikes are held (StandMeleeReach.withinMeleeLimits).
	 */
	private void holdWithinMeleeMovementRange(LivingEntity user) {
		if (!isManuallyControlled() || curActionDisablesUserOffset() || user.level() != level()
				|| !StandMeleeReach.isCloseRange(this)) {
			return;
		}
		double distance = distanceTo(user);
		double range = getMaxRangeForMovement(user);
		if (distance <= range + 1.0E-6D) {
			return;
		}
		moveWithoutCollision(user.position().subtract(position()).scale(1 - range / distance));
		updateUserOffset(user);
		if (user instanceof ServerPlayer player) {
			PacketDistributor.sendToPlayer(player, new TrDirectEntityPosPacket(getId(), position()));
		}
	}

	// 1.16 StandEntity.move: one-time warning when manual control goes past the server view distance
	public boolean warnManualControlBeyondViewDistance(LivingEntity user, double distanceSqr) {
		if (user instanceof ServerPlayer player) {
			var players = player.server.getPlayerList();
			return warnManualControlBeyondViewDistance(user, distanceSqr, players.getViewDistance(), players.getSimulationDistance());
		}
		return false;
	}

	// Distances passed in: the gametest server never sets them on its PlayerList (both stay 0)
	public boolean warnManualControlBeyondViewDistance(LivingEntity user, double distanceSqr, int viewDistance, int simulationDistance) {
		if (!level().isClientSide() && isManuallyControlled() && distanceSqr > 728 && user instanceof ServerPlayer player) {
			double dy = getY() - user.getY();
			if (isBeyondManualControlViewDistance(distanceSqr - dy * dy, viewDistance, simulationDistance)) {
				return PlayerOneTimeNotifications.send(player, PlayerOneTimeNotifications.HIGH_STAND_RANGE,
						Component.translatable("jojo.chat.message.view_distance_stand"));
			}
		}
		return false;
	}

	// 1.21 entities stop ticking past the simulation distance, so the lower limit applies
	public static boolean isBeyondManualControlViewDistance(double horizontalDistSqr, int viewDistance, int simulationDistance) {
		return isBeyondManualControlViewDistance(horizontalDistSqr, Math.min(viewDistance, simulationDistance));
	}

	public static boolean isBeyondManualControlViewDistance(double horizontalDistSqr, int viewDistance) {
		int warningDistance = viewDistance * 16 - 4;
		return horizontalDistSqr > warningDistance * warningDistance;
	}

	protected void moveWithoutCollision(Vec3 moveVec) {
		AABB bb = getBoundingBox().move(moveVec);
		setBoundingBox(bb);
		setPosRaw((bb.minX + bb.maxX) / 2, bb.minY, (bb.minZ + bb.maxZ) / 2);
	}

	@Override
	public boolean isControlledByLocalInstance() {
		if (isManuallyControlled()) {
			Entity user = getUser();
			if (user instanceof Player player) {
				return player.isLocalPlayer();
			}
		}
		return isEffectiveAi();
	}

	
	protected void setStandFlag(StandFlag flag, boolean value) {
		byte i = entityData.get(STAND_FLAGS);
		if (value) {
			i |= flag.bit;
		} else {
			i &= ~flag.bit;
		}
		entityData.set(STAND_FLAGS, i);
	}
	
	protected byte defaultStandFlags() {
		byte i = 0;
		for (StandFlag flag : StandFlag.values()) {
			if (flag.defaultValue) {
				i |= flag.bit;
			}
		}
		
		if (standCanHaveNoPhysics) {
			i |= StandFlag.NO_PHYSICS.bit;
		} else {
			i &= ~StandFlag.NO_PHYSICS.bit;
		}
		
		return i;
	}

	public boolean getStandFlag(StandFlag flag) {
		return (entityData.get(STAND_FLAGS) & flag.bit) != 0;
	}

	public static enum StandFlag {
		MANUAL_CONTROL(false),
		CAN_FOLLOW_USER(true),
		BEING_RETRACTED(false),
		NO_PHYSICS(true),
		ARMS_ONLY_MODE(false),
		SILVER_CHARIOT_ARMOR_VISIBLE(true),
		SILVER_CHARIOT_RAPIER_VISIBLE(true),
		SILVER_CHARIOT_RAPIER_ON_FIRE(false);

		public final byte bit;
		public final boolean defaultValue;
		private StandFlag(boolean defaultValue) {
			this.bit = (byte) (1 << ordinal());
			this.defaultValue = defaultValue;
		}
	}

	public void setArmsOnlyMode() {
		setArmsOnlyMode(true, true);
	}

	public void setArmsOnlyMode(boolean armsOnlyMode) {
		if (armsOnlyMode) {
			setArmsOnlyMode(true, true);
		}
		else {
			entityData.set(ARMS_ONLY_MODE, (byte) 0);
			setStandFlag(StandFlag.ARMS_ONLY_MODE, false);
			removeArmsOnlyModifiers();
		}
	}

	public void addToArmsOnly(InteractionHand arm) {
		if (arm != null && isArmsOnlyMode()) {
			byte b = entityData.get(ARMS_ONLY_MODE);
			switch (arm) {
			case MAIN_HAND:
				b |= 4;
				break;
			case OFF_HAND:
				b |= 8;
				break;
			}
			entityData.set(ARMS_ONLY_MODE, b);
			setStandFlag(StandFlag.ARMS_ONLY_MODE, true);
		}
	}

	// in ARMS_ONLY_MODE beside its other bits: 1 arms alone, 2 came as arms, 4 the main arm, 8 the other
	private static final int ARMS_OF_MODE_BIT = 16;

	/** The arms alone go by the arms' mode from now on ({@link ArmsModeMotion}), until they become the whole Stand or go. Server side. */
	public void markArmsOfMode() {
		if (isArmsOnlyMode()) {
			entityData.set(ARMS_ONLY_MODE, (byte) (entityData.get(ARMS_ONLY_MODE) | ARMS_OF_MODE_BIT));
			finisherMeterGoesWithArms = false;
			StandPower power = getUserPower();
			if (power != null && power.getSummonedStandEntity() == this) {
				power.keptFinisherMeter.giveTo(this);
			}
		}
	}

	/** Whether these are arms alone that a click of the arms' mode brought out. */
	public boolean isArmsOfMode() {
		byte b = entityData.get(ARMS_ONLY_MODE);
		return (b & 1) != 0 && (b & ARMS_OF_MODE_BIT) != 0;
	}

	/**
	 * Whether this comes without its summon sound, which was heard as the user entered the arms' mode. A Stand that plays more
	 * of its own as it comes asks this first; {@link #playStandSummonSound} is called if the whole of it follows.
	 */
	public boolean comesUnheard() {
		return EntityStandType.ARMS_MODE_SOUNDS_ON_ENTERING && isArmsOfMode();
	}

	/** The arms alone as they are, for {@link #restoreArmsState}; 0 for the whole Stand. */
	byte armsState() {
		return isArmsOnlyMode() ? entityData.get(ARMS_ONLY_MODE) : 0;
	}

	/** Back to the arms alone within the tick in which they became the whole Stand: nobody has seen that. They rest, then go. */
	void restoreArmsState(byte state) {
		entityData.set(ARMS_ONLY_MODE, state);
		setStandFlag(StandFlag.ARMS_ONLY_MODE, true);
		keepArmsOfMode();
	}

	public void setArmsOnlyMode(boolean showMainArm, boolean showOffArm) {
		byte b = (byte) (3 | entityData.get(ARMS_ONLY_MODE) & ARMS_OF_MODE_BIT);
		if (showMainArm) {
			b |= 4;
		}
		if (showOffArm) {
			b |= 8;
		}
		entityData.set(ARMS_ONLY_MODE, b);
		setStandFlag(StandFlag.ARMS_ONLY_MODE, true);
		addArmsOnlyModifiers();
	}

	private void onArmsOnlyModeUpdated() {
		resetIdleOffsetForArmsOnlyMode();
		if (isArmsOnlyMode()) {
			summonLockTicks = 0;
			gradualSummonWeaknessTicks = 0;
			addArmsOnlyModifiers();
		}
		else {
			if (level().isClientSide()) {
				overlayTickCount = 0;
			}
			if (wasSummonedAsArms()) {
				summonLockTicks = 0;
				gradualSummonWeaknessTicks = StandStatFormulas.getSummonLockTicks(getAttributeValue(Attributes.ATTACK_SPEED));
				alphaTicks = gradualSummonWeaknessTicks;
				if (gradualSummonWeaknessTicks == 0) {
					removeArmsOnlyModifiers();
				}
			}
			else {
				removeArmsOnlyModifiers();
			}
		}
	}

	private void addArmsOnlyModifiers() {
		updateTransientModifier(Attributes.ATTACK_DAMAGE, ATTACK_DAMAGE_ARMS_ONLY, true);
		updateTransientModifier(ModEntityAttributes.STAND_DURABILITY, DURABILITY_ARMS_ONLY, true);
		updateTransientModifier(ModEntityAttributes.STAND_PRECISION, PRECISION_ARMS_ONLY, true);
	}
	
	private void removeArmsOnlyModifiers() {
		updateTransientModifier(Attributes.ATTACK_DAMAGE, ATTACK_DAMAGE_ARMS_ONLY, false);
		updateTransientModifier(ModEntityAttributes.STAND_DURABILITY, DURABILITY_ARMS_ONLY, false);
		updateTransientModifier(ModEntityAttributes.STAND_PRECISION, PRECISION_ARMS_ONLY, false);
	}
	
	private void resetIdleOffsetForArmsOnlyMode() {
		if (offsetFromUser == null) {
			return;
		}
		if (offsetFromUser.standAbility == null) {
			offsetFromUser.resetToIdle();
		}
		offsetFromUser.startWithoutGlideIfArmsJustCame();
	}

	public boolean wasSummonedAsArms() {
		return (entityData.get(ARMS_ONLY_MODE) & 2) != 0;
	}

	public boolean showArm(InteractionHand hand) {
		switch (hand) {
		case MAIN_HAND:
			return (entityData.get(ARMS_ONLY_MODE) & 4) != 0;
		case OFF_HAND:
			return (entityData.get(ARMS_ONLY_MODE) & 8) != 0;
		default:
			return false;
		}
	}

	public InteractionHand getPunchingHand() {
		if (usesSilverChariotRapierHand()) {
			return InteractionHand.MAIN_HAND;
		}
		return entityData.get(SWING_OFF_HAND) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	public InteractionHand getCurrentPunchingHand() {
		if (usesSilverChariotRapierHand()) {
			return InteractionHand.MAIN_HAND;
		}
		return entityData.get(SWING_OFF_HAND) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
	}

	public boolean canAlternatePunchHands() {
		return !usesSilverChariotRapierHand();
	}

	public void rememberComboPunch(String punchName, String playedName) {
		lastComboPunch.put(punchName, playedName);
	}

	@Nullable
	public String lastComboPunch(String punchName) {
		return lastComboPunch.get(punchName);
	}

	public void applySyncedPunchingHand(InteractionHand hand) {
		if (usesSilverChariotRapierHand()) {
			hand = InteractionHand.MAIN_HAND;
		}
		setCurrentPunchingHand(hand);
		lastStandSwingTick = tickCount;
		alternateAdditionalSwing = false;
	}

	private void setCurrentPunchingHand(InteractionHand hand) {
		swingingArm = hand;
		entityData.set(SWING_OFF_HAND, hand == InteractionHand.MAIN_HAND);
	}

	public InteractionHand alternateHands() {
		if (usesSilverChariotRapierHand()) {
			setCurrentPunchingHand(InteractionHand.MAIN_HAND);
			lastStandSwingTick = tickCount;
			alternateAdditionalSwing = false;
			return InteractionHand.MAIN_HAND;
		}
		InteractionHand hand = InteractionHand.MAIN_HAND;
		if (tickCount - lastStandSwingTick > 1) {
			boolean offHand = entityData.get(SWING_OFF_HAND);
			if (offHand) {
				hand = InteractionHand.OFF_HAND;
			}
			lastStandSwingTick = tickCount;
			alternateAdditionalSwing = false;
		}
		else {
			if (alternateAdditionalSwing) {
				hand = InteractionHand.OFF_HAND;
			}
			alternateAdditionalSwing = !alternateAdditionalSwing;
		}
		setCurrentPunchingHand(hand);
		return hand;
	}

	/**
	 * Takes the hand for a new blow of this kind by the rule of the weapon this Stand holds ({@link StandWeaponProfiles}).
	 * Without a weapon it is {@link #alternateHands()}, on either side. With one whose hands take turns the server
	 * alternates as there, and a client keeps the hand the server took, which it knows from this Stand's synced data.
	 */
	public InteractionHand alternateHands(StandBlow blow) {
		InteractionHand only = StandWeaponHands.onlyHand(this, blow);
		if (only == null) {
			return level().isClientSide() && StandWeaponProfiles.held(this) != null ? getCurrentPunchingHand() : alternateHands();
		}
		setCurrentPunchingHand(only);
		lastStandSwingTick = tickCount;
		alternateAdditionalSwing = false;
		return only;
	}

	/** The arms alone become the whole Stand, which is heard if the arms' mode had brought them out unheard. Server side. */
	public void fullSummonFromArms() {
		boolean unheard = isArmsOfMode();
		joinBodyToArms();
		if (unheard) {
			playSoundOfBodyAtArmsOfMode();
		}
	}

	/** {@link #fullSummonFromArms} without its sound, for a press that may be refused yet and take the body back. */
	void joinBodyToArms() {
		if (isArmsOnlyMode()) {
			entityData.set(ARMS_ONLY_MODE, (byte) 2);
			setStandFlag(StandFlag.ARMS_ONLY_MODE, false);
			EntityActionInstance curAction = getCurStandAction();
			if (curAction != null && curAction.ability == ModSpecialActions.STAND_UNSUMMON.get()) {
				stopRetraction();
			}
		}
	}
	
	
	public boolean isFollowingUser() {
		return !isManuallyControlled()
				&& followingUserIsEnabled()
				&& !isBeingRetracted()
				&& (followCheckLeavesActionOffsetOut || !curActionDisablesUserOffset());
	}

	private boolean followCheckLeavesActionOffsetOut;

	/**
	 * 1.16 StandEntity.isFollowingUser as clearTask and retractStand asked it: this Stand's own {@link #isFollowingUser}
	 * (an add-on's override included, with the action still current), without the current action's
	 * noAdheringToUserOffset, which 1.16's had not, so that a Stand its action moved by itself is still called back.
	 */
	private boolean isFollowingUserForRetractionDecision() {
		boolean leftOut = followCheckLeavesActionOffsetOut;
		followCheckLeavesActionOffsetOut = true;
		try {
			return isFollowingUser();
		}
		finally {
			followCheckLeavesActionOffsetOut = leftOut;
		}
	}
	
	private boolean curActionDisablesUserOffset() {
		EntityActionInstance action = getCurStandAction();
		if (action != null && action.ability instanceof StandEntityAbility standAbility) {
			LivingEntity user = getUser();
			StandPower standPower = user != null ? getUserPower() : null;
			if (standPower != null) {
				return standAbility.noAdheringToUserOffset(standPower, this);
			}
			return level().isClientSide() && standAbility.noAdheringToUserOffsetClientFallback(this);
		}
		return false;
	}

	public boolean canMoveManually() {
		EntityActionInstance action = getCurStandAction();
		if (action != null && action.ability instanceof StandEntityAbility standAbility) {
			LivingEntity user = getUser();
			StandPower standPower = user == null ? null : standSlot > 0 ? getUserPower() : StandPower.get(user);
			return standPower == null || !standAbility.lockStandManualMovement(standPower, this);
		}
		return true;
	}

	public ManualStandMovementLock getManualMovementLocks() {
		return manualMovementLocks;
	}
	
	/** Remote control can move a tool or camera while its user still speaks in person. */
	public boolean speaksForUserWhenManuallyControlled() {
		return true;
	}

	public boolean isManuallyControlled() {
		// makes it smoother if you move as soon as you enter manual control, otherwise there is a little stumble
		if (level().isClientSide() && getUser() == ClientProxy.getClientPlayer()) {
			ClientEntityController ctrl = ClientEntityController.getInstance();
			return ctrl != null && ctrl.entity == this;
		}
		return getStandFlag(StandFlag.MANUAL_CONTROL);
	}
	
	/**
	 * Whether the Stand's attacks take the Stand's own aim instead of its user's crosshair: under manual control, for a
	 * Stand that fights for its mob's Stand AI ({@link #isAimedByMobAI}), and for a Stand that overrides this while it
	 * acts on its own (a Stand that puts a target of its own into its aim and starts its punches itself, as 1.16 gave
	 * such a task its own target).
	 */
	public boolean aimsWithoutUser() {
		return isManuallyControlled() || isAimedByMobAI();
	}

	/**
	 * Whether this Stand fights for the Stand AI of a mob that the AI never turns (MobStandAI STAND_ONLY: a maid at her
	 * work faces where her job says): it aims on its own at the AI's target ({@link #getMobAITarget}, the aim the AI
	 * gives it), faces it, and every action of it puts the Stand toward it from its user (StandOffsetFromUser), so
	 * that it strikes from there what it reaches. Both sides.
	 */
	public boolean isAimedByMobAI() {
		return entityData.get(AIMED_BY_MOB_AI);
	}

	/**
	 * The target of the Stand AI this Stand fights for ({@link #isAimedByMobAI}), which an action under way keeps when
	 * the AI lets it go; null for none. Both sides.
	 */
	@Nullable
	public Entity getMobAITarget() {
		int id = entityData.get(MOB_AI_TARGET_ID);
		Entity target = id >= 0 && isAimedByMobAI() ? level().getEntity(id) : null;
		return target != null && target.isAlive() ? target : null;
	}

	// UF4-CG-D07: the Stands of a Stand-only mob turned with it to where it looked, its owner beside it, not to its target
	private void syncMobAIAim(@Nullable LivingEntity user) {
		boolean aimed = user instanceof Mob mob && MobStandAI.standOnly(mob);
		LivingEntity target = aimed ? MobStandAI.target((Mob) user) : null;
		int targetId = target != null && target.level() == level() ? target.getId() : -1;
		// a blow begun at the AI's target ends toward it when the AI lets it go, not toward where the mob faces
		if (aimed && targetId < 0 && getCurStandAction() != null && getMobAITarget() != null) {
			targetId = entityData.get(MOB_AI_TARGET_ID);
		}
		entityData.set(AIMED_BY_MOB_AI, aimed);
		entityData.set(MOB_AI_TARGET_ID, targetId);
	}

	// a Stand aimed by its mob's AI faces the AI's target, as Mobs with Powers faced a mob's Stand to the mob's target
	private boolean faceMobAITarget() {
		Entity target = getMobAITarget();
		if (target == null) {
			return false;
		}
		double dx = target.getX() - getX();
		double dy = target.getEyeY() - getEyeY();
		double dz = target.getZ() - getZ();
		setYRot((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F);
		setXRot((float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG));
		return true;
	}
	
	public void setManuallyControlled(boolean value) {
		setStandFlag(StandFlag.MANUAL_CONTROL, value);
		if (level().isClientSide()) {
			setDeltaMovement(Vec3.ZERO);
		}

		if (!value && followingUserIsEnabled()) {
			retract();
		}
		else {
			setStandFlag(StandFlag.BEING_RETRACTED, false);
		}
		
		updateNoPhysics();
	}
	
	public void setCanFollowUser(boolean enabled) {
		setStandFlag(StandFlag.CAN_FOLLOW_USER, enabled);
	}
	
	public boolean followingUserIsEnabled() {
		return getStandFlag(StandFlag.CAN_FOLLOW_USER);
	}
	
	public boolean isBeingRetracted() {
		return getStandFlag(StandFlag.BEING_RETRACTED);
	}
	
	public void retract() {
		LivingEntity user = getUser();
		if (user != null) {
			setStandFlag(StandFlag.BEING_RETRACTED, true);
		}
	}

	public void retractAndUnsummon() {
		retractAndUnsummon(false);
	}

	private void retractAndUnsummon(boolean userInput) {
		LivingEntity user = getUser();
		if (user != null) {
			if (!isFollowingUserForRetractionDecision()) {
				setStandFlag(StandFlag.BEING_RETRACTED, true);
			}
			// 1.16 retractStand(true) started no unsummon while the Stand power held an action (userPower.getHeldAction());
			// the other power's hold, a key held past its action's hold and a buffered press held none
			if (AbilityInput.getHeldAction(user, PowerClass.STAND) == null) {
				if (userInput && user instanceof ServerPlayer player) {
					net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
							new rotp.core.api.temporal.TemporalSuspensionInvalidationEvent(player,
									rotp.core.api.temporal.TemporalSuspensionInvalidationEvent.Reason.RECALL));
				}
				startStandUnsummon();
			}
		}
	}
	
	public boolean isCloseToUser() {
		LivingEntity user = getUser();
		if (user == null) {
			return false;
		}
		if (distanceToSqr(user) < 4) {
			return true;
		}
		// A giant's idle place can lie outside the usual two blocks. Finish on the last step back to it.
		if (userVisualScale() > 1.0F) {
			double step = getAttributeValue(Attributes.MOVEMENT_SPEED);
			Vec3 idle = offsetFromUser.idlePosition(user);
			if (distanceToSqr(idle) <= step * step) {
				return true;
			}
			// On the way back, move() can hold the Stand short of its idle place.
			if (isBeingRetracted()) {
				double range = getMaxRangeForMovement(user);
				Vec3 toIdle = idle.subtract(user.position());
				if (toIdle.lengthSqr() > range * range) {
					return distanceToSqr(user.position().add(toIdle.normalize().scale(range))) <= step * step;
				}
			}
		}
		return false;
	}
	
	public void onUnsummonUserInput() {
		if (this.isBeingRetracted() && this.isManuallyControlled()) {
			this.stopRetraction();
		}
		else {
			EntityActionInstance curAction = getCurStandAction();
			// Ordinary return-to-user movement is not an unsummon action.
			if (curAction == null || curAction.ability != ModSpecialActions.STAND_UNSUMMON.get()) {
				retractAndUnsummon(true);
			}
		}
	}

	public void stopRetraction() {
		setStandFlag(StandFlag.BEING_RETRACTED, false);
		
		EntityActionInstance curAction = getCurStandAction();
		if (curAction != null && curAction.ability == ModSpecialActions.STAND_UNSUMMON.get()) {
			standAction.setAction(null, SyncType.TRACKING_AND_SELF);
		}
	}

	protected void startStandUnsummon() {
		if (!level().isClientSide()) {
			var unsummonAction = new StandEntityUnsummonAction.StandUnsummonInstance();
			standAction.setAction(unsummonAction, getUser(), SyncType.TRACKING_AND_SELF);
		}
	}

	public void updateNoPhysics() {
		setNoPhysics(shouldHaveNoPhysics());
	}

	/**
	 * 1.16 StandEntity.shouldHaveNoPhysics, with the server's standBodyThroughWalls on "phasing" for manual control too.
	 * An add-on Stand with a phasing rule of its own overrides this: while it is manually controlled and performs no
	 * action, the server refreshes its physics from here every tick, which undoes a direct {@link #setNoPhysics} call.
	 */
	protected boolean shouldHaveNoPhysics() {
		return standCanHaveNoPhysics && (!isManuallyControlled() || manualControlPassesThroughBlocks())
				&& followingUserIsEnabled();
	}

	private boolean manualControlPassesThroughBlocks() {
		return JojoModConfig.getCommonConfigInstance(level().isClientSide()).manualStandPassesThroughBlocks();
	}

	/**
	 * 1.16 StandEntity.tick on the client: a manually controlled Stand that collides with blocks and is stuck in one
	 * is moved toward its user. With standBodyThroughWalls on "phasing" only a Stand that always collides is moved.
	 */
	private void pushOutOfViewBlockingBlock(@Nullable LivingEntity user) {
		if (user != null && isManuallyControlled() && !noPhysics
				&& (!standCanHaveNoPhysics || !manualControlPassesThroughBlocks())
				&& isInsideViewBlockingBlock(position())) {
			Vec3 vecToUser = user.position().subtract(position());
			if (vecToUser.lengthSqr() > 1) {
				vecToUser = vecToUser.normalize();
			}
			moveWithoutCollision(vecToUser);
		}
	}

	// 1.16 StandEntity.isInsideViewBlockingBlock
	public boolean isInsideViewBlockingBlock(Vec3 pos) {
		BlockPos.MutableBlockPos blockPos = new BlockPos.MutableBlockPos();
		for (int i = 0; i < 8; ++i) {
			double x = pos.x + (double) (((float) ((i >> 0) % 2) - 0.5F) * getBbWidth() * 0.8F);
			double y = pos.y + getEyeHeight() + (double) (((float) ((i >> 1) % 2) - 0.5F) * 0.1F);
			double z = pos.z + (double) (((float) ((i >> 2) % 2) - 0.5F) * getBbWidth() * 0.8F);
			blockPos.set(x, y, z);
			if (!level().isClientSide() && level().getChunkSource().getChunkNow(blockPos.getX() >> 4, blockPos.getZ() >> 4) == null) continue;
			BlockState blockState = level().getBlockState(blockPos);
			if (blockState.getRenderShape() != RenderShape.INVISIBLE && blockState.isSuffocating(level(), blockPos)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Client: whether a view from this Stand (its camera under remote control) is covered with the in-wall texture of the
	 * view-blocking block it is in (StandCameraInWall, a port addition: 1.16 drew none for a Stand camera). A Stand that
	 * travels inside blocks on purpose opts out to keep 1.16's view, for good or while it does: its entity class overrides
	 * this, or its type overrides EntityStandType#coversCameraInsideBlocks, which this asks by default.
	 */
	public boolean coversCameraInsideBlocks() {
		return !(StandType.fromId(standId) instanceof EntityStandType entityStandType)
				|| entityStandType.coversCameraInsideBlocks(this);
	}

	public void setNoPhysics(boolean noPhysics) {
		if (noPhysics || standCanHaveNoPhysics) {
			setStandFlag(StandFlag.NO_PHYSICS, noPhysics);
		}
	}
	
	
	public void multiplyTranslucency(float multiplier) {
		modelAlpha.set(modelAlpha.get() * multiplier, false);
	}

	private void tickSummonAlpha() {
		summonLockCountedThisTick = summonLockTicks > 0;
		if (summonLockCountedThisTick) {
			summonLockTicks--;
		}
		// 1.16 counted the lock through a stun, the gradual summon only while the Stand was not stunned
		else if (gradualSummonWeaknessTicks > 0 && !ModStatusEffects.isStunned(this)) {
			gradualSummonWeaknessTicks--;
			if (gradualSummonWeaknessTicks == 0 && !level().isClientSide()) {
				removeArmsOnlyModifiers();
			}
		}
		float summonAlpha = getSummonAlpha();
		if (level().isClientSide()) {
			summonAlpha = Math.min(summonAlpha, fadeInAlpha(tickCount, isArmsOnlyMode()));
		}
		if (summonAlpha < 1) {
			multiplyTranslucency(summonAlpha);
		}
	}

	// the summon lock's fade above is 1.16's, and a fast Stand has no lock to fade by: this look alone reaches every Stand
	public static final int FADE_IN_TICKS = 6;

	public static float fadeInAlpha(int tickCount, boolean armsOnly) {
		return armsOnly ? 1F : Mth.clamp((float) tickCount / FADE_IN_TICKS, 0F, 1F);
	}

	/** A hit on its user turns the Stand red with him, for as long as he is. A Stand's own hit keeps its own count. */
	public static int hurtTimeWithUser(int ownHurtTime, int userHurtTime) {
		return Math.max(ownHurtTime, userHurtTime);
	}

	/**
	 * Whether the Stand's action waits for its summon lock in this tick. 1.16 StandEntity.tick either counted the lock
	 * down or ticked the task, never both, so a task set with the lock at L first ticked in the Stand's tick L + 1; a
	 * held action, which 1.16's power counted, still counts such a tick (EntityActionInstance#_tickHeldInSummonLock),
	 * and a port of a 1.16 StandAction is not held back (EntityActionInstance#isHeldBackBySummonLock). Asked by the Stand's
	 * action once a tick, after the Stand's own tick has counted the lock.
	 */
	@ApiStatus.Internal
	public boolean takeSummonLockedTick() {
		boolean locked = summonLockTicks > 0 || summonLockCountedThisTick;
		summonLockCountedThisTick = false;
		return locked;
	}

	private float getSummonAlpha() {
		int ticks = summonLockTicks > 0 ? summonLockTicks : gradualSummonWeaknessTicks;
		if (ticks > 0 && alphaTicks > 0) {
			return Mth.clamp((float) (alphaTicks - ticks) / (float) alphaTicks, 0F, 1F);
		}
		return 1F;
	}

	/**
	 * 1.16 StandEntity.playSound: every sound of a Stand that only Stand users see is heard by those who can hear Stands
	 * alone; a Stand seen by all sounds to everybody. At the Stand's place, and nothing on the client, as Entity.playSound.
	 */
	@Override
	public void playSound(SoundEvent sound, float volume, float pitch) {
		if (isVisibleForAll() || !(level() instanceof ServerLevel serverLevel)) {
			super.playSound(sound, volume, pitch);
		}
		else if (!isSilent()) {
			StandUtil.playSoundToStandHearers(serverLevel, this, position(), BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
					getSoundSource(), volume, pitch);
		}
	}

	/** The rest of the Stand has come to the arms of the arms' mode. Server side. */
	void playSoundOfBodyAtArmsOfMode() {
		if (EntityStandType.ARMS_MODE_SOUNDS_ON_ENTERING) {
			playStandSummonSound();
		}
	}

	public void playStandSummonSound() {
		if (level().isClientSide() || isMagiciansRedStand() && isArmsOnlyMode()) {
			return;
		}
		StandType standType = StandType.fromId(standId);
		PacketDistributor.sendToPlayersTrackingEntityAndSelf(this, new StandEntitySoundPacket(
				this, MultiSoundEventResolver.resolve(standType != null ? standType.getSummonSound(getUser()) : ModSoundEvents.STAND_SUMMON), 1.0F, 1.0F));
	}

	public int getUnsummonDuration() {
		if (isArmsOfMode()) {
			return ArmsModeMotion.BACK_TICKS;
		}
		LivingEntity user = getUser();
		boolean resolve = user != null && ResolveModeEffect.getResolveEffectLvl(user) >= 0;
		if (resolve) {
			return isArmsOnlyMode() ? 3 : 5;
		}
		int ticks = isArmsOnlyMode() ? 7 : 10;
		double staminaDebuff = (staminaCondition * 2 + 1) / 3.0;
		if (staminaDebuff < 1) {
			ticks = Mth.ceil((double) ticks / staminaDebuff);
		}
		return ticks;
	}
	
	
	@Nullable
	public EntityActionInstance getCurStandAction() {
		return standAction.getAction();
	}
	
	@Nonnull
	public LivingComponentAction getStandActionComponent() {
		return standAction;
	}
	
	@Override
	public boolean onActionSet(@Nullable EntityActionInstance action) {
		EntityActionInstance curAction = getCurStandAction();
		if (!level().isClientSide() && curAction != null) {
			rollGuardCounterDamage();
			// 1.16 StandEntity.clearTask ran BarrageHandler.reset before the old task's onTaskStopped: this Stand's side of a
			// barrage clash is gone, the opponent is not told and the synced id stays (setBarrageClashOpponent)
			barrageClashOpponent = Optional.empty();
		}
		armsRestTicks = 0;
		if (action != null) {
			summonPoseEnded = true;
			setNoPhysics(false);
			offsetFromUser.resetForNewAction();
		}
		else {
			if (!level().isClientSide() && actionRetractsStandAfterClear(curAction)) {
				// whoever lets go of a guard is not to look guarded on: its arms go back at once
				if (isArmsOfMode() && !JojoModUtil.isStandGuardAbility(curAction.ability)) {
					armsRestTicks = ArmsModeMotion.REST_TICKS;
				}
				else if (isArmsOnlyMode()) {
					startStandUnsummon();
					return true;
				}
				else if (getUser() != null && !isCloseToUser() && isFollowingUserForRetractionDecision()) {
					retract();
				}
			}
			updateNoPhysics();
			boolean leftOffIdle = !level().isClientSide() && curAction != null && !offsetFromUser.isIdle();
			offsetFromUser.resetToIdle();
			// Each client ends its own copy of the action by its own count: one that ended it before the action's last
			// offset packet arrived has no action left to clear that offset.
			if (leftOffIdle) {
				offsetFromUser.syncToTracking();
			}
		}
		return false;
	}

	/** Whether this Stand is being taken back, near its user or still on the way to them. */
	public boolean isOnItsWayBack() {
		EntityActionInstance action = getCurStandAction();
		return isBeingRetracted() || action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
	}

	private int armsRestTicks;

	/**
	 * Lets the arms of the arms' mode rest from now on, for what their user does with them and that is no action of the
	 * Stand: without an action they would never go back. Nothing for any other Stand, or during an action. Server side.
	 */
	public void keepArmsOfMode() {
		if (!level().isClientSide() && isArmsOfMode() && getCurStandAction() == null) {
			armsRestTicks = ArmsModeMotion.REST_TICKS;
		}
	}

	private void tickArmsRest() {
		if (armsRestTicks > 0 && --armsRestTicks == 0 && isArmsOfMode() && getCurStandAction() == null) {
			startStandUnsummon();
		}
	}

	private float armsExtent;
	private float armsExtentO;

	private void tickArmsExtent() {
		armsExtentO = armsExtent;
		EntityActionInstance action = getCurStandAction();
		armsExtent = ArmsModeMotion.next(armsExtent, action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get());
	}

	/** Client: how far the arms of the arms' mode are out ({@link ArmsModeMotion}), 1 for every other Stand. */
	public float getArmsExtent(float partialTick) {
		return isArmsOfMode() ? Mth.lerp(partialTick, armsExtentO, armsExtent) : 1.0F;
	}

	private boolean actionRetractsStandAfterClear(@Nullable EntityActionInstance oldAction) {
		return oldAction != null
				&& oldAction.ability instanceof StandEntityAbility standAbility
				&& standAbility.retractsStandAfterAction(getUserPower(), this, oldAction);
	}

	private void rollGuardCounterDamage() {
		if (blockDamage > 0) {
			prevBlockDamage += blockDamage;
			blockDamage = 0;
		}
		else {
			prevBlockDamage = 0;
		}
	}
	// Entity actions sync through LivingComponentAction and the client action sync queue.
	
	
	protected static final double DEFAULT_ATTACK_RANGE = 2.5D;
	public static AttributeSupplier.Builder createAttributes() {
		return LivingEntity.createLivingAttributes()
			.add(Attributes.ATTACK_DAMAGE, 8)
			.add(Attributes.MOVEMENT_SPEED, 0.5)
			.add(Attributes.ATTACK_SPEED, 8)
			.add(Attributes.BLOCK_INTERACTION_RANGE, DEFAULT_ATTACK_RANGE)
			.add(Attributes.ENTITY_INTERACTION_RANGE, DEFAULT_ATTACK_RANGE)
			.add(ModEntityAttributes.STAND_EFFECTIVE_RANGE, 2)
			.add(ModEntityAttributes.STAND_MAX_RANGE, 4)
			.add(ModEntityAttributes.STAND_DURABILITY, 8)
			.add(ModEntityAttributes.STAND_PRECISION, 8)
			.add(Attributes.LUCK)
			.add(Attributes.BLOCK_BREAK_SPEED)
			.add(Attributes.SUBMERGED_MINING_SPEED)
			.add(Attributes.SNEAKING_SPEED)
			.add(Attributes.MINING_EFFICIENCY)
			.add(Attributes.SWEEPING_DAMAGE_RATIO);
	}

	public void initStandStatsValues(StandStats stats) {
		getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(stats.power());
		getAttribute(Attributes.ATTACK_SPEED).setBaseValue(stats.speed());
		getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(StandStatFormulas.getMovementSpeed(stats.speed()));
		getAttribute(ModEntityAttributes.STAND_EFFECTIVE_RANGE).setBaseValue(stats.rangeEffective());
		getAttribute(ModEntityAttributes.STAND_MAX_RANGE).setBaseValue(stats.rangeMax());
		getAttribute(ModEntityAttributes.STAND_DURABILITY).setBaseValue(stats.durability());
		getAttribute(ModEntityAttributes.STAND_PRECISION).setBaseValue(stats.precision());
	}
	
	/*
	 * The Stand of an extra slot takes its stats from its own Stand and development: the user's STAND_* attributes are its
	 * ordinary Stand's. Server; the values reach the clients as the attributes do.
	 */
	private void updateSlotStandStatAttributes() {
		StandPower power = level().isClientSide() ? null : getUserPower();
		StandType type = power != null ? power.getPowerType() : null;
		if (type == null) {
			return;
		}
		StandStats stats = type.getStandStats();
		float development = power.getStatsDevelopment();
		AttributeMap attributes = getAttributes();
		double speed = stats.speed(development);
		AttributeUtil.setBaseValue(attributes, Attributes.ATTACK_DAMAGE, stats.power(development));
		AttributeUtil.setBaseValue(attributes, Attributes.ATTACK_SPEED, speed);
		AttributeUtil.setBaseValue(attributes, Attributes.MOVEMENT_SPEED, StandStatFormulas.getMovementSpeed(speed));
		AttributeUtil.setBaseValue(attributes, ModEntityAttributes.STAND_EFFECTIVE_RANGE, stats.rangeEffective());
		AttributeUtil.setBaseValue(attributes, ModEntityAttributes.STAND_MAX_RANGE, stats.rangeMax());
		AttributeUtil.setBaseValue(attributes, ModEntityAttributes.STAND_DURABILITY, stats.durability(development));
		AttributeUtil.setBaseValue(attributes, ModEntityAttributes.STAND_PRECISION, stats.precision(development));
	}

	public static void updateStandStatAttributes(LivingEntity stand, @Nullable LivingEntity user) {
		if (user != null) {
			AttributeMap standAttributes = stand.getAttributes();
			AttributeMap userAttributes = user.getAttributes();
			if (userAttributes.hasAttribute(ModEntityAttributes.STAND_STRENGTH)) {
				double strength = userAttributes.getValue(ModEntityAttributes.STAND_STRENGTH);
				AttributeUtil.setBaseValue(standAttributes, Attributes.ATTACK_DAMAGE, strength);
			}
			if (userAttributes.hasAttribute(ModEntityAttributes.STAND_SPEED)) {
				double speed = userAttributes.getValue(ModEntityAttributes.STAND_SPEED);
				AttributeUtil.setBaseValue(standAttributes, Attributes.ATTACK_SPEED, speed);
				AttributeUtil.setBaseValue(standAttributes, Attributes.MOVEMENT_SPEED, StandStatFormulas.getMovementSpeed(speed));
			}
			if (userAttributes.hasAttribute(ModEntityAttributes.STAND_EFFECTIVE_RANGE)) {
				double effectiveRange = userAttributes.getValue(ModEntityAttributes.STAND_EFFECTIVE_RANGE);
				AttributeUtil.setBaseValue(standAttributes, ModEntityAttributes.STAND_EFFECTIVE_RANGE, effectiveRange);
			}
			if (userAttributes.hasAttribute(ModEntityAttributes.STAND_MAX_RANGE)) {
				double maxRange = userAttributes.getValue(ModEntityAttributes.STAND_MAX_RANGE);
				AttributeUtil.setBaseValue(standAttributes, ModEntityAttributes.STAND_MAX_RANGE, maxRange);
			}
			if (userAttributes.hasAttribute(ModEntityAttributes.STAND_DURABILITY)) {
				double durability = userAttributes.getValue(ModEntityAttributes.STAND_DURABILITY);
				AttributeUtil.setBaseValue(standAttributes, ModEntityAttributes.STAND_DURABILITY, durability);
			}
			if (userAttributes.hasAttribute(ModEntityAttributes.STAND_PRECISION)) {
				double precision = userAttributes.getValue(ModEntityAttributes.STAND_PRECISION);
				AttributeUtil.setBaseValue(standAttributes, ModEntityAttributes.STAND_PRECISION, precision);
			}
		}
	}

	/** Server. Keep the user's Stand attributes and the extra slot's own development values unmodified. */
	void syncUserSize() {
		StandUserSize.Snapshot size = StandUserSize.of(this);
		entityData.set(DATA_BABY_ID, size.juvenile());
		entityData.set(DATA_VISUAL_SCALE, size.visualScale());
		entityData.set(DATA_STAT_SCALE, size.statScale());
		setBodyScaleModifier(ModEntityAttributes.STAND_DURABILITY, size.statScale());
		setBodyScaleModifier(Attributes.MOVEMENT_SPEED, size.movementSpeedScale());
		setBodyScaleModifier(Attributes.BLOCK_INTERACTION_RANGE, size.reachScale());
		setBodyScaleModifier(Attributes.ENTITY_INTERACTION_RANGE, size.reachScale());
		setBodyScaleModifier(ModEntityAttributes.STAND_EFFECTIVE_RANGE, size.rangeScale());
		setBodyScaleModifier(ModEntityAttributes.STAND_MAX_RANGE, size.rangeScale());
	}

	private void setBodyScaleModifier(Holder<Attribute> attribute, float scale) {
		AttributeInstance instance = getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (scale == 1.0F) {
			instance.removeModifier(BODY_SCALE_MODIFIER);
			return;
		}
		AttributeModifier previous = instance.getModifier(BODY_SCALE_MODIFIER);
		double amount = scale - 1.0D;
		if (previous == null || previous.amount() != amount) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(BODY_SCALE_MODIFIER, amount,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** Power for effects whose size is scaled separately. Keep the attack's other modifiers and efficiency. */
	public double getUnscaledAttackDamage() {
		AttributeInstance attack = getAttribute(Attributes.ATTACK_DAMAGE);
		return attack.hasModifier(BODY_SCALE_MODIFIER)
				? AttributeUtil.calcValueWithoutModifiers(attack, BODY_SCALE_MODIFIER) * getStandEfficiency() : getAttackDamage();
	}

	public double getAttackDamage() {
		double damage = getAttributeValue(Attributes.ATTACK_DAMAGE);
		return damage * getStandEfficiency();
	}

	public double getAttackSpeed() {
		double speed = getAttributeValue(Attributes.ATTACK_SPEED);
		return speed * getStandEfficiency();
	}

	/** Speed input for punch timing and barrage frequency only. */
	public double getPunchSpeed() {
		return punchSpeed(getUser(), getAttackSpeed());
	}

	public static double punchSpeed(@Nullable LivingEntity user, double speed) {
		return speed * AttributeUtil.getValueOrDefault(user, ModEntityAttributes.STAND_PUNCH_RATE, 1);
	}

	public boolean canAttackMelee() {
		return getAttackSpeed() > 0
				&& getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) > 0
				&& getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) > 0;
	}

	public double getAttackKnockback() {
		double damage = getAttributeValue(Attributes.ATTACK_KNOCKBACK);
		return damage * getStandEfficiency();
	}

	public double getDurability() {
		double durability = getAttributeValue(ModEntityAttributes.STAND_DURABILITY);
		// 1.16: a vampire user high on blood doubles it
		LivingEntity user = getUser();
		if (user != null && ModPlayerPowers.VAMPIRISM.get().isHighOnBlood(user)) {
			durability *= 2;
		}
		return durability * getStandEfficiency();
	}

	public double getPrecision() {
		double precision = getAttributeValue(ModEntityAttributes.STAND_PRECISION);
		return precision * getStandEfficiency();
	}

	/** What a barrage's afterimages spread by: the arms of the arms' mode as little as the whole Stand's, to stay at the crosshair. */
	public double getAfterimagePrecision() {
		AttributeInstance precision = getAttribute(ModEntityAttributes.STAND_PRECISION);
		return isArmsOfMode() && precision != null
				? AttributeUtil.calcValueWithoutModifiers(precision, PRECISION_ARMS_ONLY.id()) * getStandEfficiency() : getPrecision();
	}

	/** The spread of this Stand's shot of the given base spread ({@link StandStatFormulas#standShotInaccuracy}). */
	public float getProjectileInaccuracy(float inaccuracyBase) {
		return StandStatFormulas.standShotInaccuracy(getPrecision(), inaccuracyBase);
	}
	
	public double getEffectiveRange() {
		return getAttributeValue(ModEntityAttributes.STAND_EFFECTIVE_RANGE);
	}
	
	public double getMaxRange() {
		return getAttributeValue(ModEntityAttributes.STAND_MAX_RANGE);
	}

	/** A change in body size must not change which Stands use the close-range rules. */
	public double getUnscaledMaxRange() {
		AttributeInstance range = getAttribute(ModEntityAttributes.STAND_MAX_RANGE);
		return range.hasModifier(BODY_SCALE_MODIFIER)
				? AttributeUtil.calcValueWithoutModifiers(range, BODY_SCALE_MODIFIER) : getMaxRange();
	}
	
	public double getStandEfficiency() {
		return rangeEfficiency * staminaCondition;
	}

	public float getLeapStrength() {
		return StandStatFormulas.getLeapStrength(leapBaseStrength() * getStandEfficiency());
	}

	protected double leapBaseStrength() {
		// 1.16 SilverChariotEntity: the no-rapier damage cut does not weaken the leap
		if (isSilverChariotStand()) {
			return getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
		}
		return getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	public void updateStrengthMultipliers() {
		LivingEntity user = getUser();

		// 1.16 measured it feet to feet (distanceTo(user)); the port decays only under manual control (D-core-03), and a
		// close-range Stand only past its base reach (owner 2026-10-30, StandMeleeReach)
		if (user == null || !distanceStrengthDecayEnabled || !isManuallyControlled()) {
			rangeEfficiency = 1;
		}
		else {
			rangeEfficiency = StandMeleeReach.isCloseRange(this) ? StandMeleeReach.remoteStrengthFactor(this, user)
					: StandStatFormulas.rangeStrengthFactor(getEffectiveRange(), getMaxRange(), distanceTo(user));
		}

		if (user != null && userPower != null) {
			staminaCondition = StandUtil.staminaCondition(userPower);
		}
	}
	
	
	public boolean isArmsOnlyMode() {
		return (entityData.get(ARMS_ONLY_MODE) & 1) != 0;
	}

	private void syncSilverChariotState(LivingEntity user) {
		if (isSilverChariotStand()) {
			SilverChariotState state = SilverChariotState.get(user);
			if (state != null) {
				boolean hasArmor = state.hasArmor();
				boolean hasRapier = state.hasRapier();
				applySilverChariotStateFlagsAndAttributes(hasArmor, hasRapier);
				if (!hasArmor) {
					state.incrementTicksAfterArmorRemoval();
				}
				else {
					state.resetTicksAfterArmorRemoval();
				}
				if (!hasRapier) {
					clearSilverChariotRapierFire();
					recoverSilverChariotRapier();
				}
				else if (silverChariotRapierFireTicks > 0) {
					if (silverChariotRapierWet()) {
						clearSilverChariotRapierFire();
						InterplayCue.send(RAPIER_EXTINGUISH, this, user);
					}
					else if (--silverChariotRapierFireTicks == 0) {
						setSilverChariotRapierOnFire(false);
					}
				}
			}
		}
	}

	/*
	 * A Stand about to be added stands at its place beside its user already, its last position too: its spawn packet, its
	 * first drawn frame and its first tick's glide all start there, not inside its user (seen in first person as a body
	 * over the view for a frame).
	 */
	private static final int SUMMON_PLACE_CHUNK_MARGIN = 4;

	/*
	 * The summon places a fresh Stand before its caller's set-up runs, so a place that set-up gives it (Echoes' new form
	 * where the old one stood) wins; a summon that adds the Stand later (an action's auto-summon, whose action may move
	 * it) places it again then, unless something moved it in between.
	 */
	@Nullable
	private Vec3 summonPlace;

	void placeForFreshSummon(LivingEntity user) {
		placeBesideUserForSummon(user);
		summonPlace = position();
	}

	void placeForSummonUnlessPositioned(LivingEntity user) {
		Vec3 given = summonPlace;
		summonPlace = null;
		if (given != null && !given.equals(position())) {
			setOldPosAndRot();
			return;
		}
		placeBesideUserForSummon(user);
	}

	/**
	 * Brings this Stand to its user when he was moved where its place no longer ticks while his does (a long teleport
	 * in the same level: a command, an ender pearl, a portal, another mod's teleport), or when it was set into a chunk
	 * nothing loads. Left there it would stay his summoned Stand and never act on what it is handed. Its place may be
	 * loaded and not ticking, or hidden: its section is not accessible (its chunk dropped out of the loaded ones or was
	 * never loaded), so the level took it out (onRemovedFromLevel) and keeps it in its entity storage, as it keeps an
	 * entity that is not saved with its chunk. Moving it into its user's section adds it to the level again. A Stand
	 * meant to be away from him (manually controlled, not following him, or moved by its action on its own) stays where
	 * it is while it is in a loaded chunk within the range its movement is held to (getMaxRangeForMovement); past it, it
	 * is brought to that range on the line to him, as its own move would, or to him when that place does not tick either;
	 * a hidden one, which nothing could tick, comes to him. Any other Stand is placed beside him as a summon places it.
	 * A change of level still recalls the Stand (StandPower). Called by the user's power each tick and by a Stand key's
	 * press before the press is handed on.
	 *
	 * @return whether the Stand was moved
	 */
	public boolean bringAlongIfLeftBehind(@Nullable LivingEntity user) {
		if (user == null || isRemoved() || !joinedLevel || user.level() != level()
				|| !(level() instanceof ServerLevel serverLevel)
				|| serverLevel.isPositionEntityTicking(blockPosition())
				|| !serverLevel.isPositionEntityTicking(user.blockPosition())) {
			return false;
		}
		boolean keptAway = isManuallyControlled() || !followingUserIsEnabled() || curActionDisablesUserOffset();
		if (keptAway) {
			double distance = distanceTo(user);
			double range = getMaxRangeForMovement(user);
			boolean hidden = !isAddedToLevel();
			if (distance <= range && !hidden) {
				return false;
			}
			Vec3 place = distance <= range ? user.position()
					: position().add(user.position().subtract(position()).scale(1 - range / distance));
			if (!serverLevel.isPositionEntityTicking(BlockPos.containing(place))) {
				place = user.position();
			}
			setPos(place.x, place.y, place.z);
		}
		else {
			setPos(user.getX(), user.getY(), user.getZ());
			placeBesideUserForSummon(user);
		}
		setDeltaMovement(Vec3.ZERO);
		setOldPosAndRot();
		markInLevelAgain();
		return true;
	}

	void placeBesideUserForSummon(LivingEntity user) {
		// its place's collision check must not load chunks: around an unloaded user its first tick places it as before
		BlockPos at = user != null ? user.blockPosition() : null;
		if (at == null || !isFollowingUser() || !FinishedChunks.areReady(level(), at.offset(-SUMMON_PLACE_CHUNK_MARGIN, -2, -SUMMON_PLACE_CHUNK_MARGIN),
				at.offset(SUMMON_PLACE_CHUNK_MARGIN, 2, SUMMON_PLACE_CHUNK_MARGIN))) {
			return;
		}
		// from its user's place, as the summon copies it: the collision sweep then stays beside the user
		setPos(user.getX(), user.getY(), user.getZ());
		updatePosition(user);
		setOldPosAndRot();
	}

	void prepareFreshSummonState(LivingEntity user) {
		// in its summon pose a Stand's body takes its yaw (1.16 StandEntity.tickHeadTurn), from its spawn on
		yBodyRot = getYRot();
		yBodyRotO = yBodyRot;
		if (!level().isClientSide() && isSilverChariotStand()) {
			SilverChariotState state = SilverChariotState.get(user);
			state.resetEquipmentForSummon();
			applySilverChariotStateFlagsAndAttributes(true, true);
		}
		if (!level().isClientSide()) {
			copySharedEffectsFromUser(user);
		}
	}

	// 1.16 onStandSummonServerSide: a Stand summoned mid-stun is stunned too
	public void copySharedEffectsFromUser(@Nullable LivingEntity user) {
		if (user == null || user == this) return;
		for (Holder<MobEffect> shared : ModStatusEffects.SHARED_EFFECTS_FROM_USER) {
			MobEffectInstance userEffect = user.getEffect(shared);
			if (userEffect != null) {
				StandStatusOrigins.copyMirror(user, this, userEffect);
			}
		}
	}

	public void refreshSilverChariotStateAfterMutation(LivingEntity user) {
		if (!isSilverChariotStand()) {
			return;
		}
		SilverChariotState state = SilverChariotState.get(user);
		if (state == null) {
			return;
		}
		applySilverChariotStateFlagsAndAttributes(state.hasArmor(), state.hasRapier());
	}

	private void applySilverChariotStateFlagsAndAttributes(boolean hasArmor, boolean hasRapier) {
		// the armor's removal leaves afterimages for the Stand's whole life; whatever puts the armor back ends them
		if (hasArmor && !level().isClientSide()) {
			AfterimageEntity.removeAfterimages(this);
		}
		setSilverChariotArmorVisible(hasArmor);
		setSilverChariotRapierVisible(hasRapier);
		updateSilverChariotAttributeModifiers(hasArmor, hasRapier);
		if (!hasRapier) {
			clearSilverChariotRapierFire();
		}
	}

	private void recoverSilverChariotRapier() {
		for (SCRapierEntity rapier : level().getEntitiesOfClass(SCRapierEntity.class, getBoundingBox(), Entity::isAlive)) {
			rapier.takeRapier(this);
			if (rapier.isRemoved()) {
				break;
			}
		}
	}

	private void updateSilverChariotAttributeModifiers(boolean hasArmor, boolean hasRapier) {
		updateTransientModifier(Attributes.MOVEMENT_SPEED, SC_NO_ARMOR_MOVEMENT_SPEED_BOOST, !hasArmor);
		updateTransientModifier(Attributes.ATTACK_SPEED, SC_NO_ARMOR_ATTACK_SPEED_BOOST, !hasArmor);
		updateTransientModifier(Attributes.ARMOR, SC_NO_ARMOR, !hasArmor);
		updateTransientModifier(Attributes.ARMOR_TOUGHNESS, SC_NO_ARMOR_TOUGHNESS, !hasArmor);
		updateTransientModifier(ModEntityAttributes.STAND_DURABILITY, SC_NO_ARMOR_DURABILITY_DECREASE, !hasArmor);
		updateTransientModifier(Attributes.ATTACK_DAMAGE, SC_NO_RAPIER_DAMAGE_DECREASE, !hasRapier);
		updateTransientModifier(Attributes.ATTACK_SPEED, SC_NO_RAPIER_ATTACK_SPEED_DECREASE, !hasRapier);
		updateTransientModifier(Attributes.BLOCK_INTERACTION_RANGE, SC_NO_RAPIER_BLOCK_RANGE_DECREASE, !hasRapier);
		updateTransientModifier(Attributes.ENTITY_INTERACTION_RANGE, SC_NO_RAPIER_ENTITY_RANGE_DECREASE, !hasRapier);
	}

	private void updateTransientModifier(Holder<Attribute> attribute, AttributeModifier modifier, boolean add) {
		AttributeInstance instance = getAttribute(attribute);
		if (instance == null) {
			return;
		}
		instance.removeModifier(modifier.id());
		if (add) {
			instance.addTransientModifier(modifier);
		}
	}

	public void setSilverChariotArmorVisible(boolean visible) {
		setStandFlag(StandFlag.SILVER_CHARIOT_ARMOR_VISIBLE, visible);
	}

	public boolean isSilverChariotArmorVisible() {
		return getStandFlag(StandFlag.SILVER_CHARIOT_ARMOR_VISIBLE);
	}

	public void setSilverChariotRapierVisible(boolean visible) {
		setStandFlag(StandFlag.SILVER_CHARIOT_RAPIER_VISIBLE, visible);
	}

	public boolean isSilverChariotRapierVisible() {
		return getStandFlag(StandFlag.SILVER_CHARIOT_RAPIER_VISIBLE);
	}

	/**
	 * The hand Silver Chariot's rapier is in, the bare guard too once the blade is shot away: the main hand, and the off
	 * hand while a weapon of its own is in {@link StandWeaponProfiles#SILVER_CHARIOT_SECOND_SWORD_HAND}. Both sides.
	 */
	public InteractionHand getSilverChariotRapierHand() {
		InteractionHand swordHand = StandWeaponProfiles.SILVER_CHARIOT_SECOND_SWORD_HAND;
		return isSilverChariotStand() && StandWeaponProfiles.held(this, swordHand) != null
				? StandWeaponHands.otherHand(swordHand) : InteractionHand.MAIN_HAND;
	}

	public boolean isSilverChariotRapierOnFire() {
		return getStandFlag(StandFlag.SILVER_CHARIOT_RAPIER_ON_FIRE);
	}

	private void setSilverChariotRapierOnFire(boolean onFire) {
		setStandFlag(StandFlag.SILVER_CHARIOT_RAPIER_ON_FIRE, onFire);
	}

	private void clearSilverChariotRapierFire() {
		silverChariotRapierFireTicks = 0;
		setSilverChariotRapierOnFire(false);
	}

	public void removeSilverChariotRapierFire() {
		clearSilverChariotRapierFire();
	}

	private boolean silverChariotRapierWet() {
		return isInWaterOrRain() || level().getFluidState(blockPosition()).is(FluidTags.WATER)
				|| Interplay.fieldAt(level(), blockPosition(), Element.WATER);
	}

	public boolean canCatchSilverChariotFire() {
		return !level().isClientSide() && isSilverChariotRapierOut() && !isSilverChariotRapierOnFire()
				&& (userPower != null ? userPower.getResolveLevel() : 0) >= InterplayConfig.rapierResolve();
	}

	/** A projectile can touch the blade without being deflected, including a teammate's flame. */
	public boolean catchSilverChariotProjectileFire(Projectile projectile) {
		if (!canCatchSilverChariotFire() || !projectile.isAlive() || projectile.getOwner() == this
				|| projectile.getOwner() != null && projectile.getOwner() == getUser()
				|| !Interplay.elementsOf(projectile).contains(Element.FIRE)) {
			return false;
		}
		return igniteSilverChariotRapier(RAPIER_PROJECTILE, projectile, projectile.blockPosition());
	}

	/** Called for an exposed fire source inside the sweep's arc. */
	public boolean catchSilverChariotBlockFire(BlockPos pos) {
		return canCatchSilverChariotFire() && igniteSilverChariotRapier(RAPIER_BLOCK, null, pos.immutable());
	}

	private void catchSilverChariotTargetFire(Entity target) {
		if (canCatchSilverChariotFire() && (target.isOnFire()
				|| target instanceof StandEntity red && red.isMagiciansRedStand())) {
			igniteSilverChariotRapier(RAPIER_HIT, target, target.blockPosition());
		}
	}

	private boolean igniteSilverChariotRapier(ResourceLocation rule, @Nullable Entity source, BlockPos pos) {
		if (level().isClientSide() || silverChariotRapierWet()) {
			return false;
		}
		return InterplayRules.trigger(rule, Element.FIRE, this, source, pos, () -> {
			// A second fiery deflection still refreshes the donor's timer, without a second ignition cue.
			silverChariotRapierFireTicks = SILVER_CHARIOT_RAPIER_FIRE_TICKS;
			if (!isSilverChariotRapierOnFire()) {
				setSilverChariotRapierOnFire(true);
				Entity participant = source instanceof Projectile shot ? shot.getOwner() : source;
				LivingEntity user = getUser();
				if (participant != null && user != null) {
					InterplayCue.send(FLAME_RAPIER, this, user, participant);
				}
				else if (user != null) {
					InterplayCue.send(FLAME_RAPIER, this, user);
				}
				else {
					InterplayCue.send(FLAME_RAPIER, this);
				}
			}
		});
	}

	public boolean deflectSilverChariotTargetProjectile(@Nullable Entity target) {
		if (!isSilverChariotRapierOut() || !(target instanceof Projectile projectile)) {
			return false;
		}
		LivingEntity user = getUser();
		Entity owner = projectile.getOwner();
		if (owner != null && user != null && owner.is(user)) {
			return false;
		}
		if (canDeflectSilverChariotProjectiles() && deflectSilverChariotProjectile(projectile)) {
			return true;
		}
		catchSilverChariotProjectileFire(projectile);
		return false;
	}

	public void deflectSilverChariotNearbyProjectiles() {
		if (!canDeflectSilverChariotProjectiles()) {
			return;
		}
		double reach = getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
		double minDot = Mth.cos((float) ((30.0 + Mth.clamp(getPrecision(), 0, 16) * 30.0 / 16.0) * MathUtil.DEG_TO_RAD));
		Vec3 lookVec = getLookAngle().normalize();
		for (Projectile projectile : level().getEntitiesOfClass(Projectile.class, getBoundingBox().inflate(reach),
				entity -> entity.isAlive() && !entity.isPickable())) {
			Vec3 reverseMotion = projectile.getDeltaMovement().reverse();
			if (reverseMotion.lengthSqr() > 1.0E-7 && lookVec.dot(reverseMotion.normalize()) >= minDot) {
				deflectSilverChariotProjectile(projectile);
			}
		}
	}

	private boolean canDeflectSilverChariotProjectiles() {
		if (!isSilverChariotStand() || !isSilverChariotRapierVisible()) {
			return false;
		}
		// 1.16 SilverChariotEntity.canDeflectProjectiles: the stored Resolve level
		return userPower == null || userPower.getResolveLevel() >= 4;
	}

	private boolean deflectSilverChariotProjectile(Projectile projectile) {
		if (projectile instanceof ModdedProjectileEntity moddedProjectile && !moddedProjectile.canBeDeflected(this)) {
			return false;
		}
		Vec3 deflectedPos = projectile.position();
		Vec3 deflectVec = getLookAngle().normalize().scale(projectile.getDeltaMovement().length());
		projectile.setDeltaMovement(deflectVec);
		projectile.move(MoverType.SELF, projectile.getDeltaMovement());
		projectile.hasImpulse = true;
		if (projectile instanceof ModdedProjectileEntity moddedProjectile) {
			moddedProjectile.setIsDeflected(projectile.getDeltaMovement(), deflectedPos);
		}
		if (!level().isClientSide() && Interplay.elementsOf(projectile).contains(Element.FIRE)) {
			igniteSilverChariotRapier(RAPIER_DEFLECT, projectile, BlockPos.containing(deflectedPos));
		}
		return true;
	}

	/** The source for this Stand's normal and charged heavy punches when they blast a block. */
	public DamageSource blockBlastSource(DamageSource original) {
		return original;
	}

	public boolean hurtWithStandAttack(Entity contact, DamageSource dmgSource, float dmgAmount) {
		Entity target = TargetContacts.owner(contact);
		float damageMultiplier = dmgSource instanceof DamageSourceModified fixed && fixed.jojo_ripples$isFixedDamage()
				? 1.0F : JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get().floatValue();
		if (target instanceof LivingEntity targetLiving) {
			float finalDamage = DefencePiercing.piercesInvulnerability(dmgSource) ? dmgAmount
					: applyStandInvulDamage(targetLiving, dmgAmount);
			if (finalDamage <= 0) {
				return false;
			}
			if (targetLiving instanceof StandEntity targetStand && dmgSource instanceof DamageSourceModified modified
					&& modified.jojo_ripples$breaksStandGuard()) {
				targetStand.breakStandBlocking(StandStatFormulas.getGuardBreakTicks(targetStand.getDurability()));
			}
			float scaledDamage = finalDamage * damageMultiplier;
			if (dmgSource instanceof DamageSourceModified modified && modified.jojo_ripples$isNonLethal()) {
				scaledDamage = DamageUtil.amountLeavingHealth(targetLiving, dmgSource, scaledDamage, 0.0001F);
			}
			// Keep raw Stand invulnerability bookkeeping separate from the actual hurt amount.
			final float actualDamage = scaledDamage;
			boolean hurt;
			if (isMagiciansRedStand()) {
				hurt = DamageUtil.dealDamageAndSetOnFire(target, ignored -> DamageUtil.hurtThroughInvulTicks(contact, dmgSource, actualDamage), MAGICIANS_RED_STAND_ATTACK_FIRE_TICKS, true);
			}
			else if (isSilverChariotStand() && isSilverChariotRapierVisible() && isSilverChariotRapierOnFire()) {
				hurt = DamageUtil.dealDamageAndSetOnFire(target, ignored -> DamageUtil.hurtThroughInvulTicks(contact, dmgSource, actualDamage), 80, true);
			}
			else {
				hurt = DamageUtil.hurtThroughInvulTicks(contact, dmgSource, actualDamage);
			}
			if (hurt) {
				setStandInvulAfterHit(targetLiving, dmgSource, finalDamage);
				catchSilverChariotTargetFire(targetLiving);
			}
			return hurt;
		}
		float actualDamage = dmgAmount * damageMultiplier;
		if (isMagiciansRedStand()) {
			return DamageUtil.dealDamageAndSetOnFire(target, ignored -> DamageUtil.hurtThroughInvulTicks(contact, dmgSource, actualDamage), MAGICIANS_RED_STAND_ATTACK_FIRE_TICKS, true);
		}
		if (isSilverChariotStand() && isSilverChariotRapierVisible() && isSilverChariotRapierOnFire()) {
			return DamageUtil.dealDamageAndSetOnFire(target, ignored -> DamageUtil.hurtThroughInvulTicks(contact, dmgSource, actualDamage), 80, true);
		}
		boolean hurt = DamageUtil.hurtThroughInvulTicks(contact, dmgSource, actualDamage);
		if (hurt && !(target instanceof Projectile)) {
			catchSilverChariotTargetFire(target);
		}
		return hurt;
	}

	public float getBlockHardnessForStandBreak(BlockState blockState, Level level, BlockPos blockPos) {
		if (isSilverChariotStand() && isSilverChariotRapierVisible()
				&& !canSilverChariotRapierBreakBlock(blockState, level, blockPos)) {
			return -1.0F;
		}
		return StandStatFormulas.getBlockHardness(getAttackDamage(), blockState, level, blockPos);
	}

	/**
	 * Whether this Stand's own block rule replaces the 1.16 strength rule (an override of 1.16 StandEntity.canBreakBlock):
	 * the Stand then breaks any block getBlockHardnessForStandBreak gives a hardness of 0 or more. Silver Chariot's
	 * visible rapier has such a rule (1.16 SilverChariotEntity.canBreakBlock).
	 */
	public boolean replacesStandBreakStrengthRule(BlockState blockState, Level level, BlockPos blockPos) {
		return isSilverChariotStand() && isSilverChariotRapierVisible();
	}

	private static boolean canSilverChariotRapierBreakBlock(BlockState blockState, Level level, BlockPos blockPos) {
		float blockHardness = getSilverChariotRapierBreakHardness(blockState, level, blockPos);
		return blockHardness >= 0 && blockHardness <= 1.0F && SILVER_CHARIOT_RAPIER_HARVEST_TIER.canMine(blockState);
	}

	private static float getSilverChariotRapierBreakHardness(BlockState blockState, Level level, BlockPos blockPos) {
		float hardness = blockState.getDestroySpeed(level, blockPos);
		if (!blockState.requiresCorrectToolForDrops()) {
			hardness *= 0.6F;
		}
		return hardness;
	}

	/** Reads the pre-hurt Stand immunity without updating its raw damage history. */
	public static boolean isStandAttackInvulnerable(LivingEntity target) {
		StandAttackInvulState state = STAND_ATTACK_INVUL.get(target);
		return state != null && state.expiresAtTick > target.tickCount;
	}

	private static float applyStandInvulDamage(LivingEntity target, float damage) {
		StandAttackInvulState state = STAND_ATTACK_INVUL.get(target);
		if (state != null && state.expiresAtTick > target.tickCount) {
			state.lastStandDamage = damage;
			return Math.max(damage - state.lastStandDamage, 0);
		}
		return damage;
	}

	private static void setStandInvulAfterHit(LivingEntity target, DamageSource dmgSource, float damage) {
		if (dmgSource instanceof DamageSourceModified) {
			int standInvulTicks = ((DamageSourceModified) dmgSource).jojo_ripples$standInvulTicks();
			if (standInvulTicks > 0) {
				StandAttackInvulState state = STAND_ATTACK_INVUL.computeIfAbsent(target, ignored -> new StandAttackInvulState());
				state.lastStandDamage = damage;
				state.expiresAtTick = target.tickCount + standInvulTicks;
			}
		}
	}

	boolean isSilverChariotStand() {
		return standId != null && SILVER_CHARIOT_ID.equals(standId);
	}

	private boolean isSilverChariotRapierOut() {
		return isSilverChariotStand() && isSilverChariotRapierVisible();
	}

	// the rapier's hand strikes every blow, unless a second blade takes its turn
	private boolean usesSilverChariotRapierHand() {
		return isSilverChariotRapierOut() && StandWeaponProfiles.held(this) == null;
	}

	private boolean isTheWorldStand() {
		return standId != null && THE_WORLD_ID.equals(standId);
	}

	private boolean isMagiciansRedStand() {
		return standId != null && MAGICIANS_RED_ID.equals(standId);
	}

	public void onKnivesThrow(Level level, Player playerUser, ItemStack knivesStack, int knivesThrown) {
		if (level.isClientSide()) {
			return;
		}
		if (!isTheWorldStand()) {
			return;
		}
		if (!(level instanceof ServerLevel serverLevel)) {
			return;
		}
		StandPower power = getUserPower();
		if (power == null) {
			return;
		}
		JojoModLivingVariables vars = JojoModLivingVariables.get(playerUser);

		if (knivesThrown == 1 && vars.knivesThrewTicks > 0) {
			JojoModUtil.sayVoiceLine(playerUser, ModSoundEvents.DIO_ONE_MORE);
			vars.knivesThrewTicks = 0;
		}

		TimeStopState timeStopState = serverLevel.getData(ModDataAttachmentTypes.TIME_STOP.get());
		if (knivesThrown > 1 && timeStopState.isTimeStopped(playerUser)) {
			vars.knivesThrewTicks = 80;
		}

		if (StandManualInput.isShiftHeld(playerUser) || knivesStack.getCount() <= 0) {
			return;
		}

		LivingEntity looker = ActionTargetRange.standLooker(this, playerUser);
		int standKnives = Math.min(knivesStack.getCount(), KnifeItem.MAX_KNIVES_THROW);
		for (int i = 0; i < standKnives; i++) {
			ItemStack projectileStack = knivesStack.copy();
			projectileStack.setCount(1);
			KnifeEntity knife = new KnifeEntity(level, playerUser, projectileStack);
			knife.setPos(this.getX(), this.getEyeY() - 0.1, this.getZ());
			knife.setTimeStopFlightTicks(5);
			knife.shootFromRotation(looker, looker.getXRot(), looker.getYRot(), 0.0F, 1.5F, i == 0 ? 1.0F : 16.0F);
			level.addFreshEntity(knife);
		}

		level.playSound(null, this.getX(), this.getY(), this.getZ(),
				standKnives == 1 ? ModSoundEvents.KNIFE_THROW.get() : ModSoundEvents.KNIVES_THROW.get(),
				SoundSource.PLAYERS, 0.5F, 0.4F / (random.nextFloat() * 0.4F + 0.8F));

		if (!playerUser.getAbilities().instabuild) {
			knivesStack.shrink(standKnives);
		}

		timeStopState.getInstance(playerUser.getId())
				.filter(instance -> instance.totalTicks() == TimeStopLearning.HUMAN_MAX_TIME_STOP_TICKS)
				.filter(instance -> instance.ticksLeft() > 50 && instance.ticksLeft() <= 80)
				.ifPresent(instance -> JojoModUtil.sayVoiceLine(playerUser, ModSoundEvents.DIO_5_SECONDS));
	}

	
	@Override
	public ResourceLocation getStandType() {
		return standId;
	}

	public float getUserWalkSpeed(float baseWalkSpeed) {
		// 1.16 SilverChariotEntity.getUserWalkSpeed: the stored Resolve level
		if (isSilverChariotStand() && getUserPower() != null && getUserPower().getResolveLevel() >= 4) {
			LivingEntity user = getUser();
			if (user != null) {
				SilverChariotState state = SilverChariotState.get(user);
				boolean hasArmor = state == null || state.hasArmor();
				return baseWalkSpeed + (1.0F - baseWalkSpeed) * (hasArmor ? 0.5F : 1.0F);
			}
		}
		return baseWalkSpeed;
	}

	protected Optional<ResourceLocation> standSkin = Optional.empty();
	@Override
	public void setSelectedSkin(Optional<ResourceLocation> standSkin) {
		this.standSkin = standSkin;
	}
	
	@Override
	public Optional<ResourceLocation> getStandSkin() {
		return standSkin;
	}
	
	
	public boolean onlyVisibleToStandUsers = true;
	public boolean standCanHaveNoPhysics = true;
	public boolean standHasNoGravity = true;
	public boolean canOnlyHurtFromStands = true;
	public boolean healthLinkedWithUser = true;
	public void setIsPhysicalObject() {
		onlyVisibleToStandUsers = false;
		standCanHaveNoPhysics = false;
		standHasNoGravity = false;
		canOnlyHurtFromStands = false;
		healthLinkedWithUser = false;
	}
	
	@Override
	public boolean isInvisible() {
		return clientCantSeeThisStand() || underInvisibilityEffect();
	}

	public boolean underInvisibilityEffect() {
		return super.isInvisible();
	}
	
	@Override
	public boolean isInvisibleTo(Player player) {
		return isInvisibleToStandViewer(player, underInvisibilityEffect());
	}

	@Override
	public boolean displayFireAnimation() {
		if (noFireAnimFrame) {
			noFireAnimFrame = false;
			return false;
		}
		return !clientCantSeeThisStand() && super.displayFireAnimation();
	}

	public void setNoFireAnimFrame() {
		this.noFireAnimFrame = true;
	}
	
	@Override
	public boolean onlyVisibleToStandUsers() {
		return onlyVisibleToStandUsers;
	}
	
	public final boolean isVisibleForAll() {
		return !onlyVisibleToStandUsers();
	}
	
	@Override
	public boolean canBeSeenByAnyone() {
		Boolean seen = LimitBreakingHits.attackVisibility(this, false);
		if (seen != null) return seen;
		return isVisibleForAll() && super.canBeSeenByAnyone();
	}

	@Override
	public boolean canBeSeenAsEnemy() {
		Boolean enemy = LimitBreakingHits.attackVisibility(this, true);
		return enemy != null ? enemy : super.canBeSeenAsEnemy();
	}
	
	
	@Override
	public void push(Entity entity) {}
	
	@Override
	public boolean isPushable() { return false; }
	
	@Override
	public void pushEntities() {}

	// 1.16 StandEntity: a Stand is in its user's team, and the ally of its user and of whoever its user is allied to
	@Override
	@Nullable
	public PlayerTeam getTeam() {
		LivingEntity user = getUser();
		return user != null ? user.getTeam() : super.getTeam();
	}

	@Override
	public boolean isAlliedTo(Entity entity) {
		LivingEntity user = getUser();
		if (user != null) {
			return entity == user || user.isAlliedTo(entity);
		}
		return super.isAlliedTo(entity);
	}

	@Override
	public boolean isPickable() {
		if (level().isClientSide()) {
			Player clientPlayer = ClientProxy.getClientPlayer();
			// 1.16: never the client player's own Stand, nor one this client cannot see
			if (clientPlayer != null && (clientPlayer.is(getUser()) || this.is(ClientGlobals.playerStandEntity)
					|| clientCantSeeThisStand())) {
				return false;
			}
		}
		return super.isPickable();
	}
	
	
	public boolean requiresUser() {
		return healthLinkedWithUser;
	}
	
	@Override
	public boolean isInvulnerableTo(/*ServerLevel level, */DamageSource damageSource) {
		// 1.16 let OUT_OF_WORLD through before anything else; 1.21 split it into the kill command and the void
		if (damageSource.is(DamageTypes.GENERIC_KILL) || damageSource.is(DamageTypes.FELL_OUT_OF_WORLD)) {
			return isRemoved();
		}
		LivingEntity user = getUser();
		return user != null && (
					user.isInvulnerableTo(/*level, */damageSource)
					|| user instanceof Player player && player.getAbilities().invulnerable && !damageSource.is(DamageTypeTags.BYPASSES_INVULNERABILITY))
				|| canOnlyHurtFromStands && !damageSource.is(DamageTypes.ON_FIRE)
						// only a Stand touches a Stand: its own damage types may carry the tag, no attacker rule is asked
						&& !DamageUtil.canHurtStands(damageSource) && !damageSource.is(DefencePiercing.INVULNERABILITY)
				// 1.16: whoever the user, no fire damage to a Stand while the fireDamage gamerule is off
				|| damageSource.is(DamageTypeTags.IS_FIRE) && !level().getGameRules().getBoolean(GameRules.RULE_FIRE_DAMAGE)
				|| super.isInvulnerableTo(/*level, */damageSource);
	}

	// 1.16 StandEntity: a lightning bolt and lava leave a Stand as it is, and only a Stand's fire sets it alight
	@Override
	public void thunderHit(ServerLevel level, LightningBolt lightning) {}

	@Override
	public void lavaHurt() {}

	@Override
	public void igniteForTicks(int ticks) {
		setRemainingFireTicks(-1);
	}

	public void setFireFromStand(int ticks) {
		super.igniteForTicks(ticks);
	}

	@Override
	public boolean hurt(DamageSource dmgSource, float dmgAmount) {
		StandPower slotPower = getSlotPower();
		LivingEntity host = slotPower != null ? slotPower.getUser() : null;
		if (host != null) {
			return StandSlotScope.call(host, slotPower, () -> hurtStand(dmgSource, dmgAmount));
		}
		return hurtStand(dmgSource, dmgAmount);
	}

	private boolean hurtStand(DamageSource dmgSource, float dmgAmount) {
		if (!level().isClientSide() && dmgSource instanceof DamageSourceModified modified) {
			dmgAmount = barrageClashParryPunches(dmgSource, modified, dmgAmount);
			if (dmgAmount <= 0) {
				return false;
			}
		}
		return super.hurt(dmgSource, dmgAmount);
	}

	protected float barrageClashParryPunches(DamageSource dmgSource, DamageSourceModified modified, float dmgAmount) {
		if (barrageParryCount <= 0 || isDeadOrDying() || !canBlockDamage(dmgSource) || !canBlockFromAngle(dmgSource.getSourcePosition())
				|| DefencePiercing.piercesGuard(dmgSource)) {
			return dmgAmount;
		}
		int punchesIncoming = modified.jojo_ripples$barrageHitsCount();
		if (punchesIncoming <= 0) {
			return dmgAmount;
		}
		float parriableProportion = Math.min(StandStatFormulas.getMaxBarrageParryTickDamage(getDurability()) / dmgAmount, 1);
		int punchesCanParry = Mth.floor(parriableProportion * barrageParryCount);
		if (punchesCanParry <= 0) {
			return dmgAmount;
		}

		Vec3 attackPos = getEyePosition();
		Entity attacker = dmgSource.getDirectEntity();
		if (attacker != null) {
			attackPos = attackPos.scale(0.5).add(attacker.getEyePosition().scale(0.5));
		}
		else {
			attackPos = attackPos.add(getLookAngle());
		}
		if (level() instanceof ServerLevel serverLevel) {
			serverLevel.sendParticles(ParticleTypes.CRIT,
					attackPos.x, attackPos.y, attackPos.z,
					1, 0.5D, 0.25D, 0.5D, 0.2D);
		}

		punchesCanParry = Math.min(punchesCanParry, punchesIncoming);
		modified.jojo_ripples$setBarrageHitsCount(punchesIncoming - punchesCanParry);
		barrageParryCount -= punchesCanParry;
		addFinisherMeter(0.0125F, FINISHER_NO_DECAY_TICKS);
		setBarrageClashOpponent(attacker);

		StandPower attackerStand = modified.jojo_ripples$standPower();
		if (punchesCanParry == punchesIncoming) {
			ResolveCounter.addResolve(attackerStand, this, dmgAmount);
			return 0;
		}
		float damageParried = dmgAmount * (float) punchesCanParry / (float) punchesIncoming;
		ResolveCounter.addResolve(attackerStand, this, damageParried);
		return dmgAmount - damageParried;
	}
	
	@Override
	protected float getDamageAfterMagicAbsorb(DamageSource dmgSource, float dmgAmount) {
		boolean blockableAngle = canBlockFromAngle(dmgSource.getSourcePosition());
		tryAutoBlock(dmgSource, blockableAngle);
		boolean isBlocking = isStandBlocking() && blockableAngle;
		dmgAmount = super.getDamageAfterMagicAbsorb(dmgSource, dmgAmount);
		dmgAmount = userResistanceAbsorb(dmgSource, dmgAmount);
		dmgAmount = standDamageResistance(dmgSource, dmgAmount, isBlocking);
		this.damageContainers.peek().setNewDamage(dmgAmount);
		return dmgAmount;
	}

	// 1.16 getDamageAfterMagicAbsorb: the user's Resistance also cuts the hits their Stand takes
	protected float userResistanceAbsorb(DamageSource dmgSource, float dmgAmount) {
		if (dmgSource.is(DamageTypeTags.BYPASSES_EFFECTS) || dmgSource.is(DamageTypeTags.BYPASSES_RESISTANCE)
				|| DefencePiercing.piercesDamageCaps(dmgSource)) {
			return dmgAmount;
		}
		LivingEntity user = getUser();
		if (user == null || user.is(this)) return dmgAmount;
		int resistance = NativeGifts.resistanceLevel(user);
		if (resistance == 0) return dmgAmount;
		float before = dmgAmount;
		dmgAmount = Math.max(dmgAmount * (25 - resistance * 5) / 25.0F, 0.0F);
		float resisted = before - dmgAmount;
		if (resisted > 0.0F && resisted < 3.4028235E37F) {
			if (user instanceof ServerPlayer player) {
				player.awardStat(Stats.DAMAGE_RESISTED, Math.round(resisted * 10.0F));
			}
			else if (dmgSource.getEntity() instanceof ServerPlayer attacker) {
				attacker.awardStat(Stats.DAMAGE_DEALT_RESISTED, Math.round(resisted * 10.0F));
			}
		}
		return dmgAmount;
	}

	// The guard tryAutoBlock started on a hit, not one the user pressed. Server side only.
	@Nullable private EntityActionInstance autoGuardAction;

	/**
	 * Whether an idle Stand hit from the front guards on its own (tryAutoBlock). An add-on Stand whose 1.16 entity
	 * replaced actuallyHurt without the BLOCK_STAND_ENTITY line returns false; a guard the user holds still blocks.
	 */
	protected boolean autoGuardsOnHit() {
		return true;
	}

	/**
	 * Whether the guard also blocks hits aimed at the user (StandUserGuard, 1.16 standBlockUserAttack). 1.16 did it for
	 * a Stand in the block pose; an add-on whose guard was not that pose and that cuts its user's hits itself returns false.
	 */
	protected boolean guardsHitsOnUser() {
		return true;
	}

	private boolean tryAutoBlock(DamageSource dmgSource, boolean blockableAngle) {
		if (!autoGuardsOnHit()) {
			return false;
		}
		LivingEntity user = getUser();
		if (level().isClientSide() || isManuallyControlled() || !blockableAngle || getCurStandAction() != null
				|| !canStartBlocking() || !canBlockDamage(dmgSource) || user == null || DefencePiercing.piercesGuard(dmgSource)) {
			return false;
		}
		if (userPower == null) {
			userPower = StandPower.get(user);
		}
		Ability guard;
		if (userPower == null || !userPower.isAbilityUnlocked("guard")) {
			// 1.16 auto-guarded whatever slot held the Stand's block (StandEntityBlock), so a guard
			// kept under another name is used when "guard" has none.
			guard = userPower != null ? getUnlockedGuardInOtherSlot(userPower) : null;
		}
		else {
			guard = userPower.getAbility("guard");
		}
		// 1.16 guarded with the generic BLOCK_STAND_ENTITY, so a Stand with no unlocked guard of its own still guards
		EntityActionType guardActionType = guard instanceof EntityActionType ownGuard ? ownGuard : StandEntityAutoBlockAction.get();
		if (guardActionType != null) {
			EntityActionInstance action = guardActionType.createActionObj();
			guardActionType.initActionFromConfig(action, level(), user, this);
			action.phasesLength.put(ActionPhase.PERFORM, 5F);
			action.setStartingPhase();
			// marked before it starts: the guard's onActionSet asks isAutoGuarding
			autoGuardAction = action;
			standAction.setAction(action, user, SyncType.TRACKING_AND_SELF);
			return true;
		}
		return false;
	}

	/**
	 * Whether the Stand is in the 5-tick guard tryAutoBlock started on a hit, not a guard the user holds.
	 * 1.16 ran the plain BLOCK_STAND_ENTITY task there, so a Stand's own guard tick did not run; the hit
	 * is still blocked. Server side only.
	 */
	public boolean isAutoGuarding() {
		// Every press builds a new instance, so a held guard of the same ability is not the auto-guard.
		EntityActionInstance curAction = getCurStandAction();
		return curAction != null && curAction == autoGuardAction;
	}

	@Nullable
	private static Ability getUnlockedGuardInOtherSlot(StandPower power) {
		for (Ability ability : power.getMoveset().abilities.values()) {
			if (ability instanceof EntityActionType actionType && JojoModUtil.isStandGuardAbility(actionType)
					&& ability.isAbilityUnlocked(power)) {
				return ability;
			}
		}
		return null;
	}

	protected float standDamageResistance(DamageSource dmgSource, float dmgAmount, boolean isBlocking) {
		wasDamageBlocked = false;
		if (canBlockDamage(dmgSource)) {
			boolean piercesGuard = DefencePiercing.piercesGuard(dmgSource);
			float blockedRatio = 0;
			if (isBlocking && userPower != null && !piercesGuard) {
				blockedRatio = 1F;
				if (userPower.usesStamina()) {
					float staminaCost = StandStatFormulas.getGuardStaminaCost(dmgAmount);
					float stamina = userPower.getStamina();
					if (!userPower.consumeStamina(staminaCost)) {
						float asked = userPower.getStaminaCostShare(staminaCost);
						blockedRatio = asked > 0 ? Mth.clamp(stamina / asked, 0, 1) : 1F;
						standCrash();
					}
				}
			}
			// 1.16: a Stand busy with any task (the block too, hit from outside the guard) blocks half of the rest
			EntityActionInstance curAction = getCurStandAction();
			float multiplier = curAction != null && !piercesGuard ? getDamageBlockMultiplier(curAction) : 0;
			if (multiplier != 0) {
				blockedRatio += (1 - blockedRatio) * multiplier;
			}
			if (blockedRatio >= 1) {
				wasDamageBlocked = true;
//				if (dmgSource.getEntity() instanceof StandEntity) {
//					((StandEntity) dmgSource.getEntity()).playPunchSound = false;
//				}
			}
			// 1.16: what the Stand resisted is what it passes on, whatever the user's armor or hurt cooldown
			// true damage passes a Stand that does not block it whole; a blocked hit keeps the guard's cut
			float finalDamage = blockedRatio <= 0 && DefencePiercing.piercesMitigation(dmgSource) ? dmgAmount
					: dmgAmount * (1 - getPhysicalResistance(blockedRatio, dmgAmount));
			if (wasDamageBlocked) {
				blockDamage += finalDamage;
				// 1.16 onLivingDamage: a blocked hit staggers neither the Stand nor its user
				NoKnockbackOnBlocking.setOneTickKbRes(this);
			}
			return finalDamage;
		}
		return dmgAmount;
	}

	/**
	 * 1.16 StandEntityAction.getDamageBlockMultiplier: the part of a hit blocked while the Stand is busy with an
	 * action and not blocking it. No 1.16 action changed the 0.5.
	 */
	protected float getDamageBlockMultiplier(EntityActionInstance curAction) {
		return 0.5F;
	}

	public boolean canBlockDamage(DamageSource dmgSource) {
		return dmgSource.getDirectEntity() != null && !dmgSource.is(DamageTypeTags.BYPASSES_ARMOR) && !ModStatusEffects.isStunned(this);
	}

	protected float getPhysicalResistance(float blockedRatio, float damageDealt) {
		if (isSilverChariotStand()) {
			return StandStatFormulas.getPhysicalResistance(0, 0, blockedRatio, damageDealt);
		}
		return StandStatFormulas.getPhysicalResistance(getDurability(), getAttackDamage(), blockedRatio, damageDealt);
	}
	
	@Override
	public void setHealth(float health) {
		if (healthLinkedWithUser) {
			redirectDamageToUser(health);
			// 1.16's linked Stand passed its hits on and kept its health: a hit its user survives (the kill command on a
			// creative player's Stand) does not put it in its death
			LivingEntity user = getUser();
			if (health <= 0 && !level().isClientSide() && user != null && user.isAlive()) {
				health = user.getHealth();
			}
		}
		super.setHealth(health);
	}
	
	protected void redirectDamageToUser(float newHealthValue) {
		if (level() instanceof ServerLevel level) {
			LivingEntity user = getUser();
			if (user != null) {
				DamageContainer currentlyTakingDamage = !damageContainers.empty() ? damageContainers.peek() : null;
				if (currentlyTakingDamage != null && this.getHealth() - currentlyTakingDamage.getNewDamage() == newHealthValue) { // this means it is *very* likely being called in LivingEntity#actuallyHurt
					// 1.16 hurtThroughInvulTicks: the link type bypasses the cooldown but would start a new one on the user
					DamageUtil.hurtThroughInvulTicks(user, new StandLinkDamageSource(level, this, currentlyTakingDamage.getSource()), currentlyTakingDamage.getNewDamage());
				}
				else {
					user.setHealth(newHealthValue);
				}
			}
		}
	}

	@Override
	public void knockback(double strength, double xRatio, double zRatio) {
		LivingKnockBackEvent event = CommonHooks.onLivingKnockBack(this, (float) strength, xRatio, zRatio);
		if (event.isCanceled()) return;
		
		DamageContainer curDamage = !damageContainers.isEmpty() ? damageContainers.peek() : null;
		strength = event.getStrength();
		xRatio = event.getRatioX();
		zRatio = event.getRatioZ();
		strength *= 1.0F - (float) getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		if (isStandBlocking() && canBlockFromAngle(position().add(new Vec3(xRatio, 0, zRatio)))) {
			double durabilityStat = getDurability();
			strength *= StandStatFormulas.getBlockingKnockbackMult(durabilityStat);
		}

		if (strength > 0) {
			hasImpulse = true;
			Vec3 motionVec = getDeltaMovement();
			Vec3 knockbackVec = new Vec3(xRatio, 0, zRatio).normalize().scale(strength);
			setDeltaMovement(
					motionVec.x / 2 - knockbackVec.x, 
					this.onGround() ? Math.min(0.4, motionVec.y / 2 + strength) : motionVec.y, 
					motionVec.z / 2 - knockbackVec.z);
			DamageSourceModified.afterKnockbackApplied(this, curDamage != null ? curDamage.getSource() : null);
		}

		if (healthLinkedWithUser) {
			LivingEntity user = getUser();
			if (user != null && user.isAlive()) {
				user.knockback(strength, xRatio, zRatio);
				DamageSourceModified.afterKnockbackApplied(user, curDamage != null ? curDamage.getSource() : null);
				user.hurtMarked = true;
			}
		}
	}

	protected void tickHealth(LivingEntity user) {
		if (healthLinkedWithUser) {
			getAttribute(Attributes.MAX_HEALTH).setBaseValue(user.getMaxHealth());
			super.setHealth(user.isAlive() ? user.getHealth() : 0);
			deathTime = user.deathTime;
		}
	}
	
	public boolean isCurrentAttackBlocked() {
		return wasDamageBlocked;
	}

	public float guardCounter() {
		return Math.min((isStandBlocking() ? blockDamage : prevBlockDamage) / 5F, 1F);
	}

	public void setBarrageHitsThisTick(int hits) {
		this.barrageHits = Math.max(hits, 0);
		addBarrageParryCount(hits);
	}

	private void addBarrageParryCount(int hits) {
		if (!barrageParryAccumulating) {
			barrageParryAccumulating = true;
			barrageParryCount = hits + 1;
		}
		else {
			barrageParryCount += hits;
		}
	}

	public void resetBarrageParry() {
		barrageHits = 0;
		barrageParryAccumulating = false;
		barrageParryCount = 0;
	}

	public Optional<Entity> barrageClashOpponent() {
		return barrageClashOpponent;
	}

	public void barrageClashStopped() {
		setBarrageClashOpponent(null);
	}

	// 1.16: the other Stand points back only through the previous opponent, so from this Stand's second parry of it, or
	// once it parries in turn. The server takes the opponent only from a change of the synced id (onSyncedDataUpdated), so
	// a side an action change dropped (onActionSet) does not come back under the same id. An end also ends the previous
	// opponent's clash with whatever Stand it has, and so on along the chain
	private void setBarrageClashOpponent(@Nullable Entity opponent) {
		Entity prevOpponent = barrageClashOpponent().orElse(null);
		if (!level().isClientSide()) {
			entityData.set(BARRAGE_CLASH_OPPONENT_ID, opponent != null ? opponent.getId() : -1);
		}
		else {
			barrageClashOpponent = Optional.ofNullable(opponent);
		}

		if (prevOpponent instanceof StandEntity prevStandOpponent) {
			if (opponent == null) {
				if (prevStandOpponent.barrageClashOpponent().isPresent()) {
					prevStandOpponent.setBarrageClashOpponent(null);
				}
			}
			else if (prevStandOpponent.barrageClashOpponent().orElse(null) != this) {
				prevStandOpponent.setBarrageClashOpponent(this);
			}
		}
	}

	// 1.16 StandEntity.tick: the clash ends once the opponent is dead or out of the Stand's reach (isTargetInReach)
	private boolean barrageClashOpponentOutOfReach() {
		Entity opponent = barrageClashOpponent().orElse(null);
		if (opponent == null) {
			return false;
		}
		if (!opponent.isAlive()) {
			return true;
		}
		return ActionTargetRange.getDistance(this, opponent.getBoundingBox()) > getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource damageSource) {
		if (wasDamageBlocked) {
			return getStandBlockSound(damageSource);
		}
		return super.getHurtSound(damageSource);
	}

	protected SoundEvent getStandBlockSound(DamageSource damageSource) {
		if (isSilverChariotStand()) {
			LivingEntity user = getUser();
			if (user != null) {
				SilverChariotState state = SilverChariotState.get(user);
				if (state != null && (state.hasRapier() || StandWeaponProfiles.held(this) != null)) {
					return ModSoundEvents.SILVER_CHARIOT_BLOCK.get();
				}
			}
		}
		return ModSoundEvents.STAND_DAMAGE_BLOCK.get();
	}

	// 1.16 playAttackBlockSound: the guard blocked a hit aimed at the user
	public void playStandBlockSound(DamageSource damageSource) {
		SoundEvent blockSound = getStandBlockSound(damageSource);
		if (blockSound != null) {
			playSound(blockSound, getSoundVolume(), getVoicePitch());
		}
	}
	
	public boolean isStandBlocking() {
		EntityActionInstance curAction = LivingComponentAction.getCurEntityAction(this);
		// 1.16 keyed this on StandPose.BLOCK, so a guard in any slot counts, not only the one named "guard",
		// and so does the generic auto-guard.
		return curAction != null 
				&& curAction.getPhase() == ActionPhase.PERFORM
				&& (JojoModUtil.isStandGuardAbility(curAction.ability)
						|| curAction.ability instanceof StandEntityAutoBlockAction);
	}

	// owner 2026-11-01: a Stand away from its user to strike cannot guard until it is back (StandMeleeReach)
	public boolean canStartBlocking() {
		return canBlockOrParryNow() && entityData.get(NO_BLOCKING_TICKS) <= 0 && !StandMeleeReach.isAwayToStrike(this);
	}

	public void breakStandBlocking(int lockTicks) {
		if (!level().isClientSide() && isStandBlocking()) {
			entityData.set(NO_BLOCKING_TICKS, lockTicks);
			standAction.setAction(null, SyncType.TRACKING_AND_SELF);
			playSound(ModSoundEvents.STAND_PARRY.get(), 1.0F, 1.0F);
		}
	}
	
	public void standCrash() {
		if (!level().isClientSide()) {
			standAction.setAction(null, SyncType.TRACKING_AND_SELF);
			addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
		}
	}

	public boolean canBlockFromAngle(Vec3 dmgPosition) {
		if (!canBlockOrParryNow()) {
			return false;
		}
		if (dmgPosition == null) {
			return false;
		}
		Vec3 viewVec = getViewVector(1.0F);
		Vec3 diffVec = dmgPosition.subtract(position()).normalize();
		return diffVec.dot(viewVec) > 0.5;
	}

	private boolean canBlockOrParryNow() {
		if (level() instanceof ServerLevel serverLevel && serverLevel.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
			TimeStopState timeStop = serverLevel.getData(ModDataAttachmentTypes.TIME_STOP.get());
			if (timeStop.shouldFreeze(this)) {
				return false;
			}
		}
		return true;
	}


	@Deprecated
	@Override
	public boolean canAttack(LivingEntity entity) {
		if (entity.is(this)) return false;

		LivingEntity user = getUser();
		if (user != null) {
			// 1.16 MCUtil.canHarm(user, entity) asked the user's own canAttack: a mob user's Stand spares a Creative player
			boolean canHarm = DamageUtil.isNotFriendlyFire(user, StandUtil.getStandUser(entity))
					&& JojoModUtil.canAttackAsIn116(user, entity)
					&& !(isAimedByMobAI() && user instanceof Mob mob && !MobStandAI.mayStandStrike(mob, entity));
			if (canHarm && entity instanceof Animal) {
				canHarm &= !entity.isPassengerOfSameVehicle(user);
				if (canHarm && entity instanceof TamableAnimal tameable) {
					LivingEntity tameableOwner = tameable.getOwner();
					canHarm &= !(tameableOwner != null && tameableOwner == user);
				}
			}
			return canHarm;
		}

		return true;
	}

	public boolean canAttackEntity(Entity target) {
		if (!target.isAlive()) {
			return false;
		}
		if (target instanceof LivingEntity living) {
			return canAttack(living);
		}
		LivingEntity user = getUser();
		if (target instanceof Projectile projectile) {
			Entity owner = projectile.getOwner();
			if (owner != null && (owner.is(this) || owner.is(user))) {
				return target instanceof DamagingEntity modProjectile && modProjectile.canHitOwner();
			}
		}
		if (user != null && target.getControllingPassenger() == user) {
			return false;
		}
		return true;
	}
	
	
	/**
	 * Whether this Stand has hands to hold things with. Without them it takes nothing over from its user, picks nothing up,
	 * uses no item and shows no hand slots in their inventory, like a Stand that is no entity. An entity class overrides
	 * this when nothing is drawn that could hold a thing: a mask, a tool in its user's own hand, a Stand too small to see.
	 * Asked on both sides; the answer must not change while the Stand is out.
	 */
	public boolean canHoldItems() {
		return true;
	}

	protected NonNullList<ItemStack> handItems = NonNullList.withSize(2, ItemStack.EMPTY);
	private ItemStack sentMainHand = ItemStack.EMPTY;
	private ItemStack sentOffHand = ItemStack.EMPTY;

	// Count changes in place need not mark equipment dirty. Keep the viewer state separate from vanilla attributes.
	@ApiStatus.Internal
	public void syncHandItems() {
		if (!(level() instanceof ServerLevel server)) return;
		ItemStack main = getMainHandItem();
		ItemStack off = getOffhandItem();
		boolean mainChanged = !ItemStack.matches(main, sentMainHand);
		boolean offChanged = !ItemStack.matches(off, sentOffHand);
		if (!mainChanged && !offChanged) return;

		List<Pair<EquipmentSlot, ItemStack>> changes = new ArrayList<>(2);
		if (mainChanged) {
			sentMainHand = main.copy();
			changes.add(Pair.of(EquipmentSlot.MAINHAND, sentMainHand));
		}
		if (offChanged) {
			sentOffHand = off.copy();
			changes.add(Pair.of(EquipmentSlot.OFFHAND, sentOffHand));
		}
		server.getChunkSource().broadcast(this, new ClientboundSetEquipmentPacket(getId(), changes));
	}

	@Override
	public void swing(InteractionHand hand, boolean updateSelf) {
		super.swing(hand, updateSelf);
		if (level().isClientSide() && clientStuff != null) {
			clientStuff.itemSwingTick = tickCount;
			clientStuff.itemSwingHand = hand;
		}
	}

	/** Sets what {@link #getUsedItemHand} answers, for an item used at once: vanilla sets it only for a use over time. Server side, synced. */
	@ApiStatus.Internal
	public void setUsedItemHand(InteractionHand hand) {
		setLivingEntityFlag(2, hand == InteractionHand.OFF_HAND);
	}

	@ApiStatus.Internal
	public ItemStack handItemForUse(InteractionHand hand) {
		return isHeldItemLocked(hand) ? ItemStack.EMPTY : getItemInHand(hand);
	}

	private final transient EnumMap<InteractionHand, ResourceLocation> heldItemLockOwners = new EnumMap<>(InteractionHand.class);
	private int heldItemLockBypass;
	public EntityHandItemsAsInventory<StandEntity> handsPseudoInventory = new EntityHandItemsAsInventory<>(this, handItems) {
		@Override
		protected boolean isSlotLocked(int slot) {
			// Client inventory writes also apply the server's menu updates.
			return !level().isClientSide() && isHeldItemLocked(InteractionHand.values()[slot]);
		}

		@Override
		public boolean stillValid(Player player) {
			return super.stillValid(player) && player.is(entity.getUser());
		}
	};

	@ApiStatus.Internal
	public boolean lockHeldItem(InteractionHand hand, ResourceLocation owner) {
		if (level().isClientSide()) return false;
		ResourceLocation current = heldItemLockOwners.putIfAbsent(hand, Objects.requireNonNull(owner, "owner"));
		if (current != null) return current.equals(owner);
		entityData.set(HELD_ITEM_LOCKS, (byte) (entityData.get(HELD_ITEM_LOCKS) | heldItemLockBit(hand)));
		return true;
	}

	@ApiStatus.Internal
	public boolean unlockHeldItem(InteractionHand hand, ResourceLocation owner) {
		if (level().isClientSide() || !heldItemLockOwners.remove(hand, owner)) return false;
		entityData.set(HELD_ITEM_LOCKS, (byte) (entityData.get(HELD_ITEM_LOCKS) & ~heldItemLockBit(hand)));
		return true;
	}

	@ApiStatus.Internal
	public boolean isHeldItemLocked(InteractionHand hand) {
		return (entityData.get(HELD_ITEM_LOCKS) & heldItemLockBit(hand)) != 0;
	}

	@ApiStatus.Internal
	@Nullable
	public ResourceLocation heldItemLockOwner(InteractionHand hand) {
		return heldItemLockOwners.get(hand);
	}

	@ApiStatus.Internal
	public boolean setLockedHeldItem(InteractionHand hand, ResourceLocation owner, ItemStack stack) {
		ResourceLocation current = heldItemLockOwner(hand);
		if (level().isClientSide() || current == null || !current.equals(owner)) return false;
		EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		setItemSlotBypassingLock(slot, stack);
		return true;
	}

	private static int heldItemLockBit(InteractionHand hand) {
		return 1 << hand.ordinal();
	}

	private boolean isHeldItemLocked(EquipmentSlot slot) {
		return slot.getType() == EquipmentSlot.Type.HAND
				&& isHeldItemLocked(slot == EquipmentSlot.MAINHAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
	}

	private void setItemSlotBypassingLock(EquipmentSlot slot, ItemStack stack) {
		heldItemLockBypass++;
		try {
			setItemSlot(slot, stack);
		}
		finally {
			heldItemLockBypass--;
		}
	}
	
	protected void openStandHandsContainer() {
		if (!level().isClientSide() && canHoldItems()) {
			LivingEntity user = getUser();
			if (user instanceof ServerPlayer pl) {
				PlayerExternalContainers containers = PlayerExternalContainers.get(pl);
				// Tracking can restart with a new client entity; replace only this Stand's old menus.
				for (var container : List.copyOf(containers.getAllContainers())) {
					if (container instanceof StandHandsContainerMenu hands && hands.standEntity == this) {
						containers.closeMenu(container.containerId);
					}
				}
				containers.openMenu(StandHandsContainerMenu.createServerSide(this), null);
			}
		}
	}
	
	@Override
	public Iterable<ItemStack> getHandSlots() {
		return this.handItems;
	}
	
	@Override
	public Iterable<ItemStack> getArmorSlots() {
		return Collections.emptyList();
	}

	@Override
	public ItemStack getItemBySlot(EquipmentSlot slot) {
		return switch (slot.getType()) {
			case HAND -> this.handItems.get(slot.getIndex());
			default -> ItemStack.EMPTY;
		};
	}

	@Override
	public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
		if (!level().isClientSide() && heldItemLockBypass == 0 && isHeldItemLocked(slot)) return;
		this.verifyEquippedItem(stack);
		switch (slot.getType()) {
			case HAND -> {
				this.onEquipItem(slot, this.handItems.set(slot.getIndex(), stack), stack);
			}
			default -> {}
		}
	}

	@Override
	public HumanoidArm getMainArm() {
		if (isSilverChariotStand()) {
			return HumanoidArm.RIGHT;
		}
		LivingEntity user = getUser();
		if (user != null) {
			return user.getMainArm();
		}
		return HumanoidArm.RIGHT;
	}
	
	@Nullable
	public HandOccupied getHandOccupiedBy(InteractionHand hand) {
		ItemStack heldItem = getItemInHand(hand);
		if (!heldItem.isEmpty()) {
			return HandOccupied.ITEM;
		}
		return null;
	}

	/**
	 * @return false it's not possible to place the entire stack in the inventory.
	 */
	public boolean addItem(ItemStack item) {
		return handsPseudoInventory.add(item);
	}
	
	@Override
	protected void dropEquipment(/*ServerLevel level*/) {
		emptyHands(heldItemsGoToUser() ? StandPower.get(getUser()) : null);
	}

	// A player who does not come by here to pick them up: in another level, out of every level while the End's credits
	// roll, or dead with an inventory that stays theirs.
	private boolean heldItemsGoToUser() {
		if (!(getUser() instanceof ServerPlayer player)) {
			return false;
		}
		if (player.isDeadOrDying()) {
			return StandPower.keepsInventoryInDeath(player);
		}
		Entity.RemovalReason gone = player.getRemovalReason();
		return gone != null ? !gone.shouldDestroy() : player.level() != level();
	}

	/**
	 * Server: empties the hands. A locked one held a copy for show, which is gone.
	 *
	 * @param keeper the user's power, which gives them the things ({@link StandPower#keepForUser}); null lets the things
	 *               fall where the Stand is
	 */
	@ApiStatus.Internal
	public void emptyHands(@Nullable StandPower keeper) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (isHeldItemLocked(slot)) {
				setItemSlotBypassingLock(slot, ItemStack.EMPTY);
			}
			else if (keeper != null) {
				ItemStack held = getItemBySlot(slot);
				setItemSlot(slot, ItemStack.EMPTY);
				keeper.keepForUser(held);
			}
			else {
				dropItem(slot);
			}
		}
	}
	
	public void dropItem(EquipmentSlot slot) {
		Level level = level();
		if (!level.isClientSide() && !isHeldItemLocked(slot)) {
			ItemStack item = getItemBySlot(slot);
			if (!item.isEmpty()) {
				Vec3 itemPos = position();
				InteractionHand hand = slot == EquipmentSlot.MAINHAND ? InteractionHand.MAIN_HAND
						: slot == EquipmentSlot.OFFHAND ? InteractionHand.OFF_HAND
								: null;
				Vec3 offset = new Vec3(
						hand != null ? getBbWidth() * 0.5 * (UtilFunctions.getHandSide(this, hand) == HumanoidArm.LEFT ? -1 : 1) : 0, 
						getBbHeight() * 0.4, 
						0);
				itemPos = itemPos.add(offset.yRot((180 - getYRot()) * MathUtil.DEG_TO_RAD));
				ItemEntity itemEntity = new ItemEntity(level, itemPos.x, itemPos.y, itemPos.z, item.copy());
				setItemSlot(slot, ItemStack.EMPTY);
				level.addFreshEntity(itemEntity);
			}
		}
	}

	@Nullable
	public ItemEntity tossItem(InteractionHand hand, boolean singleItem) {
		EquipmentSlot slot = switch (hand) {
			case MAIN_HAND -> EquipmentSlot.MAINHAND;
			case OFF_HAND -> EquipmentSlot.OFFHAND;
		};
		return tossItem(slot, getXRot(), getYRot(), singleItem ? 1 : Integer.MAX_VALUE);
	}

	@Nullable
	public ItemEntity tossItem(EquipmentSlot slot, Vec3 tossVec) {
		Vec2 angles = MathUtil.lookAngles(tossVec);
		float xRot = angles.x;
		float yRot = angles.y;
		return tossItem(slot, xRot, yRot, Integer.MAX_VALUE);
	}

	@Nullable
	public ItemEntity tossItem(EquipmentSlot slot, float xRot, float yRot, int maxCount) {
		Level level = level();
		if (level.isClientSide() || isHeldItemLocked(slot)) return null;

		ItemStack item = getItemBySlot(slot);
		if (item.isEmpty()) return null;
		
		if (maxCount < item.getCount()) {
			item = item.split(maxCount);
		}
		else {
			setItemSlot(slot, ItemStack.EMPTY);
		}
		InteractionHand hand = slot == EquipmentSlot.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		return drop(item, xRot, yRot, hand);
	}
	
	public ItemEntity drop(ItemStack item, @Nullable InteractionHand itemHand) {
		return drop(item, getXRot(), getYRot(), itemHand);
	}
	
	public ItemEntity drop(ItemStack item, float xRot, float yRot, @Nullable InteractionHand itemHand) {
		Level level = level();
		if (!level.isClientSide()) {
			ItemEntity itemEntity = new ItemEntity(this.level(), this.getX(), this.getEyeY() - 0.3F, this.getZ(), item);
			// itemEntity.setPickUpDelay(40);
			itemEntity.setThrower(this);

			float f8 = Mth.sin(xRot * MathUtil.DEG_TO_RAD);
			float f2 = Mth.cos(xRot * MathUtil.DEG_TO_RAD);
			float f3 = Mth.sin(yRot * MathUtil.DEG_TO_RAD);
			float f4 = Mth.cos(yRot * MathUtil.DEG_TO_RAD);
			float f5 = this.random.nextFloat() * (float) (Math.PI * 2);
			float f6 = 0.02F * this.random.nextFloat();
			itemEntity.setDeltaMovement(
					(double)(-f3 * f2 * 0.3F) + Math.cos((double)f5) * (double)f6,
					(double)(-f8 * 0.3F + 0.1F + (this.random.nextFloat() - this.random.nextFloat()) * 0.1F),
					(double)(f4 * f2 * 0.3F) + Math.sin((double)f5) * (double)f6
					);

			if (itemHand != null) swing(itemHand);
			level.addFreshEntity(itemEntity);
			return itemEntity;
		}
		return null;
	}
	
	public enum HandOccupied {
		ITEM,
		BLOCK
	}

	@Override
	public ItemStack getProjectile(ItemStack shootable) {
		if (!(shootable.getItem() instanceof ProjectileWeaponItem)) {
			return ItemStack.EMPTY;
		} else {
			ProjectileWeaponItem weaponItem = (ProjectileWeaponItem) shootable.getItem();
			Predicate<ItemStack> projectileCondition = weaponItem.getSupportedHeldProjectiles(shootable);
			ItemStack projectile = handItemForUse(InteractionHand.OFF_HAND);
			if (!projectileCondition.test(projectile)) {
				projectile = handItemForUse(InteractionHand.MAIN_HAND);
				if (!projectileCondition.test(projectile)) projectile = ItemStack.EMPTY;
			}
			if (!projectile.isEmpty()) {
				return CommonHooks.getProjectile(this, shootable, projectile);
			} else {
				projectileCondition = weaponItem.getAllSupportedProjectiles(shootable);

				for (InteractionHand hand : InteractionHand.values()) {
					ItemStack item = handItemForUse(hand);
					if (projectileCondition.test(item)) {
						return CommonHooks.getProjectile(this, shootable, item);
					}
				}

				return CommonHooks.getProjectile(this, shootable, ItemStack.EMPTY);
			}
		}
	}
	
	protected void pickUpItemEntities() {
		Level level = this.level();
		if (!level.isClientSide() && canHoldItems() && this.isManuallyControlled() && getCurStandAction() == null && this.getHealth() > 0
				&& PlayerClientBroadcastedSettings.isStandToggleOn(StandToggle.PICK_UP_ITEMS, getUser())) {
			AABB aabb;
			if (this.isPassenger() && !this.getVehicle().isRemoved()) {
				aabb = this.getBoundingBox().minmax(this.getVehicle().getBoundingBox()).inflate(1.0, 0.0, 1.0);
			} else {
				aabb = this.getBoundingBox().inflate(1.0, 0.5, 1.0);
			}

			List<Entity> list = this.level().getEntities(this, aabb);

			for (Entity entity : list) {
				if (!entity.isRemoved()) {
					this.touch(entity);
				}
			}
		}
	}
	
	protected void touch(Entity entity) {
		switch (entity) {
			case ItemEntity itemEntity -> {
				if (EntityTimeRates.isPersonallyFrozen(itemEntity)) return;
				ItemStack itemStack = itemEntity.getItem();
				Item item = itemStack.getItem();
	
				// Neo: Fire item pickup pre/post and adjust handling logic to adhere to the event result.
//				TriState result = EventHooks.fireItemPickupPre(itemEntity, this).canPickup();
				TriState result = TriState.DEFAULT;
				if (result.isFalse()) {
					return;
				}
	
				ItemStack originalCopy = itemStack.copy();
				// Subvert the vanilla conditions (pickup delay and target check) if the result is true.
				if ((itemEntity.getOwner() != this || !itemEntity.hasPickUpDelay() && itemEntity.tickCount > 40)
						&& (itemEntity.getTarget() == null || itemEntity.getTarget().equals(this.getUUID()))) {
					result = TriState.TRUE;
				}
				if (result.isTrue()) {
					boolean tookEntireStack = this.addItem(itemStack);
					int count = originalCopy.getCount() - itemStack.getCount();
					if (count > 0) {
						ItemWatcher.took(this, itemEntity, count, originalCopy);
					}
					if (tookEntireStack) {
						this.take(itemEntity, count);
						if (itemStack.isEmpty()) {
							itemEntity.discard();
							itemStack.setCount(count);
						}

						if (getUser() instanceof ServerPlayer player) {
							player.awardStat(Stats.ITEM_PICKED_UP.get(item), count);
						}
						this.onItemPickup(itemEntity);
					}
				}
			}
			case AbstractArrow arrow -> {
				if (!(arrow instanceof ThrownTrident trident && !(trident.ownedBy(this) || trident.getOwner() == null))
						&& (/*arrow.isInGround()*/ arrow.inGround || arrow.isNoPhysics()) && arrow.shakeTime <= 0) {
					if (arrow.pickup == AbstractArrow.Pickup.ALLOWED && this.addItem(arrow.getPickupItem())) {
						this.take(arrow, 1);
						arrow.discard();
					}
				}
			}
			default -> {}
		}

	}
	

	protected float lastTickFinisherVal;
	protected float finisherVal;
	protected int noFinisherDecayTicks;
	protected static final int FINISHER_NO_DECAY_TICKS = 40;
	protected static final float FINISHER_DECAY = 0.025F;
    
	public float getFinisherMeter() {
		// 1.16: the meter reads 0 until the finisher mechanic is unlocked
		if (isFinisherMeterLocked()) {
			return 0;
		}
		return entityData.get(FINISHER_VALUE);
	}

	public float getFinisherMeter(float partialTick) {
		if (isFinisherMeterLocked()) {
			return 0;
		}
		return Mth.clamp(partialTick, lastTickFinisherVal, finisherVal);
	}

	private boolean isFinisherMeterLocked() {
		StandPower power = getUserPower();
		return power != null && !isFinisherMechanicUnlocked(power);
	}

	/** 1.16 StandUtil.isFinisherMechanicUnlocked: Resolve level 1+, or a finisher variation is unlocked. */
	public static boolean isFinisherMechanicUnlocked(@Nullable StandPower power) {
		return power != null && power.hasPower()
				&& (power.getResolveLevel() >= 1 || isFinisherVariationUnlocked(power));
	}

	/**
	 * 1.16 getStandFinisherPunch().isUnlocked: the Stand's finisher ability is unlocked.
	 * Grab-mode finishers (port-only, no Resolve requirement) do not count.
	 */
	public static boolean isFinisherVariationUnlocked(@Nullable StandPower power) {
		if (power == null || !power.hasPower()) {
			return false;
		}
		for (Ability ability : power.getMoveset().abilities.values()) {
			if (ability.isStandFinisherOf != null && ability.getAbilityUsageCategory() != AbilityUsageGroup.GRAB
					&& ability.isAbilityUnlocked(power)) {
				return true;
			}
		}
		return false;
	}

	/** 1.16 HUD: the heavy fill turned green once the heavy punch would become the finisher variation. */
	public boolean willHeavyFinisherVariationFire() {
		return willHeavyPunchBeFinisher() && isFinisherVariationUnlocked(getUserPower());
	}
	
	public void setFinisherMeter(float value) {
		entityData.set(FINISHER_VALUE, Mth.clamp(value, 0, getFinisherMeterMax()));
	}
	
	public void addFinisherMeter(float value) {
		addFinisherMeter(value, FINISHER_NO_DECAY_TICKS);
	}
	
	public void addFinisherMeter(float value, int noDecayTicks) {
		if (value > 0) {
			LivingEntity user = getUser();
			if (user != null && ResolveModeEffect.getResolveEffectLvl(getUser()) >= 0) {
				value *= 2;
			}
		}
		float prev = getFinisherMeter();
		setFinisherMeter(prev + value);
		this.noFinisherDecayTicks = Math.max(this.noFinisherDecayTicks, noDecayTicks);
		if (noDecayTicks > 0) {
			entityData.set(FINISHER_HOLDS, (byte) (entityData.get(FINISHER_HOLDS) + 1));
		}
	}

	/** The meter's value also where {@link #getFinisherMeter} reads 0 because it is not unlocked yet. */
	float lockedFinisherMeter() {
		return entityData.get(FINISHER_VALUE);
	}

	private boolean finisherMeterGoesWithArms;

	/** The arms' mode is over: these arms, still on their way back, leave no meter behind. Server side. */
	public void onArmsModeEnded() {
		finisherMeterGoesWithArms = isArmsOfMode();
	}

	/** Whether the meter outlives this Stand ({@link KeptFinisherMeter}): the arms of a user who is alive in their level. */
	public boolean leavesFinisherMeter(LivingEntity user) {
		return isArmsOfMode() && !finisherMeterGoesWithArms && user.isAlive() && user.level() == level();
	}
	
	public void consumeFinisherMeter(float value) {
		consumeFinisherMeter(value, FINISHER_NO_DECAY_TICKS);
	}
	
	public void consumeFinisherMeter(float value, int noDecayTicks) {
		addFinisherMeter(-value, noDecayTicks);
	}
	
	public void setHeavyPunchFinisher() {
		entityData.set(LAST_HEAVY_FINISHER_VALUE, getFinisherMeter());
	}
	
	public float getLastHeavyFinisherValue() {
		return entityData.get(LAST_HEAVY_FINISHER_VALUE);
	}
	
	/** From this much of the meter on a heavy punch is a finisher. */
	public static final float HEAVY_FINISHER_METER = 0.5F;

	public boolean willHeavyPunchBeFinisher() {
		return getFinisherMeter() >= HEAVY_FINISHER_METER;
	}

	public boolean isCurrentHeavyPunchFinisher() {
		return getLastHeavyFinisherValue() >= HEAVY_FINISHER_METER;
	}
	
	public float getFinisherMeterMax() {
		return 1;
	}
	
	/** What a tick without a blow leaves of the meter once its hold is over. */
	static float finisherMeterAfterDecay(float value, @Nullable LivingEntity user) {
		float decay = FINISHER_DECAY;
		if (value < 0.5F) {
			decay *= 0.5F;
		}
		if (user != null && ResolveModeEffect.getResolveEffectLvl(user) >= 0) {
			decay *= 0.5F;
		}
		return Math.max(value - decay, 0);
	}

	protected void tickFinisherMeter() {
		if (!level().isClientSide()) {
			if (noFinisherDecayTicks > 0) {
				noFinisherDecayTicks--;
			}
			else {
				EntityActionInstance currentAction = getCurStandAction();
				if (currentAction == null || !(currentAction.ability instanceof StandEntityAbility standAbility && standAbility.noFinisherBarDecay)) {
					setFinisherMeter(finisherMeterAfterDecay(entityData.get(FINISHER_VALUE), getUser()));
				}
			}
		}
		else if (noFinisherDecayTicks > 0) {
			noFinisherDecayTicks--;
		}
		lastTickFinisherVal = finisherVal;
		finisherVal = getFinisherMeter();
	}

	
	/*
	 * A summon names the Stand before the entity joins its level. One made from saved data (a rewind's copy of a Stand
	 * that was out, a command) names none and has no user: 1.16's spawn data named no Stand and such a Stand went on its
	 * first tick, so here no client is told of it and its first server tick discards it.
	 */
	@Override
	public boolean broadcastToPlayer(ServerPlayer player) {
		return standId != null && super.broadcastToPlayer(player);
	}

	/**
	 * Apparently we have to do this to make sure the user's id is read before the EntityJoinLevelEvent fires on client side.
	 */
	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity trackedEntity) {
		return new ClientboundAddEntityPacket(this, trackedEntity, entityData.get(USER_ID));
	}
	
	@Override
	public void recreateFromPacket(ClientboundAddEntityPacket packet) {
		super.recreateFromPacket(packet);
		awaitingSpawnData = true;
		entityData.set(USER_ID, packet.getData());
	}
	
	@Override
	public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
		ResourceLocation.STREAM_CODEC.encode(buffer, standId);
		buffer.writeFloat(yBodyRot);
		buffer.writeVarInt(tickCount);
		if (standDimensions == null) {
			standDimensions = getType().getDimensions();
		}
		buffer.writeFloat(standDimensions.width());
		buffer.writeFloat(standDimensions.height());
		buffer.writeFloat(standDimensions.eyeHeight());
		buffer.writeVarInt(summonPoseRandomByte);
		buffer.writeVarInt(standSlot);
	}

	@Override
	public void readSpawnData(RegistryFriendlyByteBuf additionalData) {
		standId = ResourceLocation.STREAM_CODEC.decode(additionalData);
		StandType standType = StandType.fromId(standId);
		if (standType != null) {
			initStandTypeState(standType);
		}
		yBodyRot = additionalData.readFloat();
		yBodyRotO = yBodyRot;
		tickCount = additionalData.readVarInt();
		float width = additionalData.readFloat();
		float height = additionalData.readFloat();
		// scalable alone would give 0.85 of the height, not the server's eye height (the humanoid Stand's 1.62)
		standDimensions = EntityDimensions.scalable(width, height).withEyeHeight(additionalData.readFloat());
		this.refreshDimensions();
		summonPoseRandomByte = additionalData.readVarInt();
		standSlot = Mth.clamp(additionalData.readVarInt(), 0, StandSlots.MAX_EXTRA_SLOTS);
		awaitingSpawnData = false;
		LivingEntity user = getUser();
		if (user != null) {
			bindToUserPower(user);
		}
	}

	@Override
	public void addAdditionalSaveData(CompoundTag compound) {
		super.addAdditionalSaveData(compound);

		ListTag listtag = new ListTag();
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack item = this.handItems.get(hand.ordinal());
			// A lock is transient. Its display copy must not reload as a second, unlocked stack.
			if (!item.isEmpty() && !isHeldItemLocked(hand)) {
				listtag.add(item.save(this.registryAccess()));
			} else {
				listtag.add(new CompoundTag());
			}
		}
		compound.put("HandItems", listtag);
	}

	@Override
	public void readAdditionalSaveData(CompoundTag compound) {
		super.readAdditionalSaveData(compound);

		if (compound.contains("HandItems", 9)) {
			ListTag listtag = compound.getList("HandItems", 10);

			for (int i = 0; i < this.handItems.size(); i++) {
				CompoundTag itemNbt = listtag.getCompound(i);
				this.handItems.set(i, ItemStack.parseOptional(this.registryAccess(), itemNbt));
			}
		} else {
			this.handItems.replaceAll(item -> ItemStack.EMPTY);
		}
	}

	
	public int nonIdlePoseTimeStamp;
}
