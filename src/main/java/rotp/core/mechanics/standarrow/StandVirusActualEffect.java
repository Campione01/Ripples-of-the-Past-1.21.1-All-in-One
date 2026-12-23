package rotp.core.mechanics.standarrow;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.stand.StandVirusMobGiver;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.api.stand.StandVirusMobGivers;
import rotp.core.api.stand.StandVirusMobGivers.Match;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.standarrow.StandVirusMobGiverLifecyclePolicy.Resolution;
import rotp.core.init.ModCriteriaTriggers;
import rotp.core.entityattachment.custom_effect.EntityCustomEffect;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.entityattachment.syncheddata.SynchedDataBuilder;
import rotp.core.entityattachment.syncheddata.SyncedDataHolderExtended;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityCustomEffects;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.StandUtil.AwakeningRoll;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;

public class StandVirusActualEffect extends EntityCustomEffect implements SyncedDataHolderExtended {
	public static final EntityDataAccessor<Integer> CONSUMED_LEVELS = SynchedEntityData.defineId(StandVirusActualEffect.class, EntityDataSerializers.INT);
	public static final int STAND_XP_LEVELS_REQUIREMENT = 30;
	@Nullable protected StandType standToGive;
	protected ItemStack standArrowItem = ItemStack.EMPTY;
	@Nullable protected UUID standArrowShooterUUID;
	@Nullable protected ResourceLocation mobGiverOwner;
	protected int mobGiverAmplifier;
	protected boolean mobGiverResolutionHandled;
	private boolean awakeningClaimed;
	@Nullable private String awakeningRefusalTranslationKey;
	private boolean playerAwakeningRefused;

	public StandVirusActualEffect() {
		this(ModEntityCustomEffects.STAND_VIRUS.get());
	}

	public StandVirusActualEffect(EntityCustomEffectType<?> effectType) {
		super(effectType);
	}


	@Override
	public void defineSynchedData(SynchedDataBuilder builder) {
		builder.define(CONSUMED_LEVELS, 0);
	}

	@Override
	public <T> void onSyncedDataUpdated(T oldValue, T newValue, EntityDataAccessor<T> dataAccessor) {
	}


	public int getXpLevelsTakenByArrow() {
		return synchedData.get(CONSUMED_LEVELS);
	}

	public int incXpLevelsTakenByArrow() {
		int levels = getXpLevelsTakenByArrow() + 1;
		synchedData.set(CONSUMED_LEVELS, levels);
		return levels;
	}

	public int getStandXpLevelsRequirement() {
		return entity instanceof LivingEntity user
				? getStandXpLevelsRequirement(user, standArrowItem)
				: STAND_XP_LEVELS_REQUIREMENT;
	}

	// 1.16 StandArrowHandler: initial + stands got * increase - 2 per xp reduction level
	public static int getStandXpLevelsRequirement(LivingEntity user, ItemStack arrowItem) {
		JojoModConfig.Common config = JojoModConfig.getCommonConfigInstance(false);
		int levels = config.standXpCostInitial.get()
				+ getStandsGotFromArrow(user) * config.standXpCostIncrease.get();
		int reduction = arrowEnchantmentLevel(user.level(), arrowItem, STAND_ARROW_XP_REDUCTION)
				* XP_REDUCTION_PER_LEVEL;
		return Math.max(levels - reduction, 0);
	}

	public static int getEffectDurationToApply() {
		return (JojoModConfig.getCommonConfigInstance(false).standXpCostInitial.get() + 1) * 20;
	}

	// 1.16 StandVirusEffect: sized by the player's cost without the arrow's enchantment
	public static int getEffectDurationToApply(LivingEntity user) {
		return (getStandXpLevelsRequirement(user, ItemStack.EMPTY) + 1) * 20;
	}

	public static final ResourceKey<Enchantment> STAND_ARROW_XP_REDUCTION =
			ResourceKey.create(Registries.ENCHANTMENT, JojoMod.resLoc("stand_arrow_xp_reduction"));
	public static final ResourceKey<Enchantment> VIRUS_INHIBITION =
			ResourceKey.create(Registries.ENCHANTMENT, JojoMod.resLoc("virus_inhibition"));
	public static final int XP_REDUCTION_PER_LEVEL = 2;

	public static int arrowEnchantmentLevel(@Nullable Level level, ItemStack arrowItem, ResourceKey<Enchantment> key) {
		if (level == null || arrowItem == null || arrowItem.isEmpty()) {
			return 0;
		}
		return level.registryAccess().registry(Registries.ENCHANTMENT)
				.flatMap(registry -> registry.getHolder(key))
				.map(holder -> EnchantmentHelper.getItemEnchantmentLevel(holder, arrowItem))
				.orElse(0);
	}

	// 1.16 StandArrowHandler.standsGotFromArrow: kept on death, reset by Full Stand Clear and /stand remove
	public static int getStandsGotFromArrow(LivingEntity user) {
		return user.getExistingData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW).orElse(0);
	}

	public static void onStandGivenByArrow(LivingEntity user) {
		if (!user.level().isClientSide()) {
			user.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, getStandsGotFromArrow(user) + 1);
		}
	}

	public static void resetStandsGotFromArrow(LivingEntity user) {
		user.removeData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW);
	}

	public static final int MAX_VIRUS_INHIBITION = 3;

	// 1.16 StandVirusEffect: a plain arrow applies level IV
	public static int getEffectLevelToApply(int inhibition) {
		return Math.max(MAX_VIRUS_INHIBITION - inhibition, 0);
	}

	// 1.16 StandVirusEffect.baseDamage
	public static float baseDamage(int amplifier) {
		return 1.5F + Math.max(0, amplifier) * 2.0F;
	}

	// 1.16 MobStandGiver.getSurviveChance
	public static float mobSurvivalChance(int amplifier) {
		return 1.0F - 0.15F * Math.max(0, amplifier);
	}

	public StandVirusActualEffect withArrowContext(@Nullable StandType standToGive, ItemStack arrowItem, @Nullable Entity arrowShooter) {
		return withArrowContext(
				standToGive,
				arrowItem,
				arrowShooter,
				null,
				0);
	}

	public StandVirusActualEffect withArrowContext(
			@Nullable StandType standToGive,
			ItemStack arrowItem,
			@Nullable Entity arrowShooter,
			@Nullable ResourceLocation mobGiverOwner) {
		int amplifier = 0;
		if (entity instanceof LivingEntity livingEntity) {
			var visibleEffect =
					livingEntity.getEffect(ModStatusEffects.STAND_VIRUS);
			if (visibleEffect != null) {
				amplifier = visibleEffect.getAmplifier();
			}
		}
		return withArrowContext(
				standToGive,
				arrowItem,
				arrowShooter,
				mobGiverOwner,
				amplifier);
	}

	public StandVirusActualEffect withArrowContext(
			@Nullable StandType standToGive,
			ItemStack arrowItem,
			@Nullable Entity arrowShooter,
			@Nullable ResourceLocation mobGiverOwner,
			int amplifier) {
		this.standToGive = standToGive;
		this.standArrowItem = arrowItem != null ? arrowItem.copy() : ItemStack.EMPTY;
		this.standArrowShooterUUID = arrowShooter != null ? arrowShooter.getUUID() : null;
		this.mobGiverOwner = mobGiverOwner;
		this.mobGiverAmplifier = Math.max(0, amplifier);
		this.mobGiverResolutionHandled = false;
		this.awakeningClaimed = false;
		this.awakeningRefusalTranslationKey = null;
		this.playerAwakeningRefused = false;
		return this;
	}

	void withAwakeningClaim(@Nullable String refusalTranslationKey) {
		awakeningClaimed = true;
		awakeningRefusalTranslationKey = refusalTranslationKey;
	}

	@Override
	protected void start() {}

	@Override
	protected void tick() {
		if (!level.isClientSide() && tickCount % 10 == 0) {
			LivingEntity entity = (LivingEntity) this.entity;
			Holder<MobEffect> vanillaEffect = ModStatusEffects.STAND_VIRUS;

			var visibleEffect = entity.getEffect(vanillaEffect);
			if (visibleEffect == null) {
				remove();
				return;
			}
			StandPower power = StandPower.get(entity);
			if (power != null && power.hasPower()) {
				mobGiverResolutionHandled = true;
				stopEffectOnGaveStand = true;
				tellCocoVirusResult(entity, false);
				entity.removeEffect(vanillaEffect);
				remove();
				return;
			}
			if (awakeningClaimed && entity instanceof Player player) {
				Component error = StandUtil.validateAwakeningClaim(player, standToGive, awakeningRefusalTranslationKey)
						.right().orElse(null);
				if (error != null) {
					refusePlayerAwakening(player, error, true);
					entity.removeEffect(vanillaEffect);
					remove();
					return;
				}
			}
			int amplifier = Math.max(0, visibleEffect.getAmplifier());
			mobGiverAmplifier = amplifier;
			MobGiverLookup mobGiver = resolveMobGiver(entity);
			Resolution resolution = mobGiver.resolution();
			if (resolution.clearsWithoutGrant()) {
				if (resolution == Resolution.FAIL_CLOSED) {
					failClosedMobGiver(entity, vanillaEffect);
				}
				else {
					clearMobGiverVirus(entity, vanillaEffect);
				}
				return;
			}
			if (resolution == Resolution.MOB_GIVER) {
				tickMobGiver(
						entity,
						vanillaEffect,
						mobGiver.match(),
						amplifier);
				return;
			}

			float damage = damageAmount(amplifier);
			boolean stopEffect = false;
			boolean cocoRefused = false;

			if (entity instanceof Player player) {
				boolean hasXpLevel = player.getAbilities().instabuild || player.experienceLevel > 0;
				if (hasXpLevel) {
					int standXpRequirements = this.getStandXpLevelsRequirement();
					if (this.incXpLevelsTakenByArrow() >= standXpRequirements) {
						stopEffectOnGaveStand = giveStandFromVirus(entity);
						stopEffect = true;
					}
				}

				player.giveExperienceLevels(-1);
				if (hasXpLevel) {
					damage /= 10;
					if (healthLostTo(entity, damage) > entity.getHealth()) {
						damage = 0.001F;
					}
				}
			}
			else if (entity.getHealth() <= healthLostTo(entity, damage)) {
				cocoRefused = refuseCocoVirusIfHeld(entity);
				stopEffectOnGaveStand = !cocoRefused && giveStandToMobFromVirus(entity, amplifier);
				if (cocoRefused || stopEffectOnGaveStand || BossLikeEntities.is(entity)) {
					damage = 0;
				}
				// resolved here, stop() must not roll again
				mobGiverResolutionHandled = true;
				stopEffect = true;
			}

			hurtWithVirus(entity, damage);
			if (mobGiverResolutionHandled && !cocoRefused) {
				tellCocoVirusResult(entity, stopEffectOnGaveStand);
			}
			if (stopEffect || stopEffectOnGaveStand) {
				entity.removeEffect(vanillaEffect);
				this.remove();
			}
		}
	}

	protected float damageAmount(int amplifier) {
		return baseDamage(amplifier);
	}

	private void hurtWithVirus(LivingEntity target, float damage) {
		DamageSource virus = virusDamage();
		if (BossLikeEntities.is(target)) {
			damage = DamageUtil.amountLeavingHealth(target, virus, damage, 1.0F);
		}
		if (damage > 0.0F) {
			DamageUtil.hurtThroughInvulTicks(target, virus, damage);
		}
	}

	// what the virus takes with this damage: a small body loses more to it
	private float healthLostTo(LivingEntity target, float damage) {
		return damage * EntityBodyScaleApplier.bodyDamageTaken(target, virusDamage());
	}

	private DamageSource virusDamage() {
		return DamageUtil.make(level, ModDamageTypes.STAND_ARROW_VIRUS);
	}

	// 1.16 MobStandGiver.giveStandFromVirus: survive roll before the grant
	private boolean giveStandToMobFromVirus(LivingEntity entity, int amplifier) {
		if (!mobMayGetStandFromVirus(entity)
				|| entity.getRandom().nextFloat() > mobSurvivalChance(amplifier)) {
			return false;
		}
		return giveStandFromVirus(entity);
	}

	private boolean mobMayGetStandFromVirus(LivingEntity entity) {
		return standToGive != null || StandArrowItem.mobMayGetStand(entity);
	}

	private void tickMobGiver(
			LivingEntity entity,
			Holder<MobEffect> vanillaEffect,
			Match match,
			int amplifier) {
		float baseDamage = baseDamage(amplifier);
		boolean stopEffect = false;

		if (entity.getHealth() > healthLostTo(entity, baseDamage)) {
			hurtWithVirus(entity, baseDamage);
		}
		else {
			resolveMobGiver(entity, match, amplifier, baseDamage);
			stopEffect = true;
		}

		if (entity.isAlive()) {
			StandVirusMobGiverContext context =
					mobGiverContext(entity, match, amplifier, baseDamage);
			float stopHealth = safeStopHealth(match, context);
			if (stopHealth >= 0.0F
					&& entity.getHealth() <= stopHealth) {
				if (!mobGiverResolutionHandled) {
					resolveMobGiver(
							entity,
							match,
							amplifier,
							baseDamage);
				}
				stopEffect = true;
			}
			else {
				hurtWithVirus(entity, safeExtraDamage(match, context));
			}
		}

		if (stopEffect || mobGiverResolutionHandled) {
			entity.removeEffect(vanillaEffect);
			remove();
		}
	}

	protected boolean stopEffectOnGaveStand;
	@Override
	protected void stop() {
		if (stopEffectOnGaveStand || mobGiverResolutionHandled || playerAwakeningRefused
				|| level.isClientSide()
				|| !entity.isAlive()) {
			return;
		}
		LivingEntity livingEntity = (LivingEntity) entity;
		if (refuseCocoVirusIfHeld(livingEntity)) {
			return;
		}
		MobGiverLookup mobGiver = resolveMobGiver(livingEntity);
		Resolution resolution = mobGiver.resolution();
		if (resolution.clearsWithoutGrant()) {
			if (resolution == Resolution.FAIL_CLOSED) {
				failClosedMobGiver(
						livingEntity,
						ModStatusEffects.STAND_VIRUS);
			}
			return;
		}
		if (resolution == Resolution.MOB_GIVER) {
			int amplifier = Math.max(0, mobGiverAmplifier);
			resolveMobGiver(
					livingEntity,
					mobGiver.match(),
					amplifier,
					baseDamage(amplifier));
		}
		else if (resolution.allowsCoreGrant()) {
			if (livingEntity instanceof Player) {
				giveStandFromVirus(livingEntity);
			}
			else if (mobMayGetStandFromVirus(livingEntity)) {
				int amplifier = Math.max(0, mobGiverAmplifier);
				// 1.16: a failed survive roll deals the base damage instead
			boolean gaveStand = giveStandToMobFromVirus(livingEntity, amplifier);
			if (!gaveStand && !BossLikeEntities.is(livingEntity)) {
				hurtWithVirus(livingEntity, baseDamage(amplifier));
				}
				tellCocoVirusResult(livingEntity, gaveStand);
			}
		}
	}

	private boolean isCocoArrowVirus(LivingEntity target) {
		return target instanceof CocoJumboTurtleEntity && standToGive == ModStands.MR_PRESIDENT.get();
	}

	private boolean refuseCocoVirusIfHeld(LivingEntity target) {
		if (isCocoArrowVirus(target) && StandArrowItem.cocoAwakeningRefused(target)) {
			tellCocoVirusShooter(target, "held");
			return true;
		}
		return false;
	}

	private void tellCocoVirusResult(LivingEntity target, boolean gaveStand) {
		if (isCocoArrowVirus(target) && (gaveStand || target.isAlive())) {
			tellCocoVirusShooter(target, gaveStand ? "awakened" : "not_chosen");
		}
	}

	private void tellCocoVirusShooter(LivingEntity target, String outcome) {
		if (standArrowShooterUUID != null && level instanceof ServerLevel serverLevel) {
			StandArrowItem.tellCocoArrowOutcome(serverLevel.getServer().getPlayerList().getPlayer(standArrowShooterUUID),
					target, outcome);
		}
	}

	private MobGiverLookup resolveMobGiver(LivingEntity target) {
		boolean hasPersistedOwner = mobGiverOwner != null;
		Match match = null;
		if (hasPersistedOwner) {
			StandVirusMobGiver giver =
					StandVirusMobGivers.get(mobGiverOwner).orElse(null);
			if (giver != null) {
				match = new Match(mobGiverOwner, giver);
			}
		}
		// the Arrow chose Mr. President for a Coco Jumbo at the pierce: its awakening is the core's, not a mob giver's roll
		else if (!(target instanceof Player) && !isCocoArrowVirus(target)) {
			match = StandVirusMobGivers.find(target).orElse(null);
			if (match != null) {
				mobGiverOwner = match.owner();
			}
		}
		Resolution resolution =
				StandVirusMobGiverLifecyclePolicy.decide(
						hasPersistedOwner,
						match != null,
						mobGiverResolutionHandled);
		return new MobGiverLookup(resolution, match);
	}

	private void failClosedMobGiver(
			LivingEntity target,
			Holder<MobEffect> vanillaEffect) {
		JojoMod.getLogger().warn(
				"Stand-virus mob giver {} is unavailable; "
						+ "ending its owned virus without a core grant.",
				mobGiverOwner);
		clearMobGiverVirus(target, vanillaEffect);
	}

	private void clearMobGiverVirus(
			LivingEntity target,
			Holder<MobEffect> vanillaEffect) {
		mobGiverResolutionHandled = true;
		target.removeEffect(vanillaEffect);
		remove();
	}

	private boolean resolveMobGiver(
			LivingEntity target,
			Match match,
			int amplifier,
			float baseDamage) {
		if (mobGiverResolutionHandled) {
			return stopEffectOnGaveStand;
		}
		mobGiverResolutionHandled = true;
		StandVirusMobGiverContext context =
				mobGiverContext(target, match, amplifier, baseDamage);
		boolean gaveStand = false;
		try {
			float chance = match.giver().survivalChance(context);
			gaveStand = StandVirusMobGiverLifecyclePolicy
					.passesSurvivalRoll(
					target.getRandom().nextFloat(), chance)
					&& match.giver().giveStand(context);
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error(
					"Stand-virus mob giver {} resolution failed.",
					match.owner(),
					error);
		}

		stopEffectOnGaveStand = gaveStand;
		if (gaveStand) {
			triggerArrowCriterion(target);
		}
		else if (target.isAlive() && !BossLikeEntities.is(target)) {
			hurtWithVirus(target, baseDamage);
		}
		return gaveStand;
	}

	private StandVirusMobGiverContext mobGiverContext(
			LivingEntity target,
			Match match,
			int amplifier,
			float baseDamage) {
		return new StandVirusMobGiverContext(
				match.owner(),
				target,
				standArrowItem,
				resolveArrowShooter(),
				amplifier,
				baseDamage);
	}

	private float safeStopHealth(
			Match match,
			StandVirusMobGiverContext context) {
		try {
			return match.giver().stopHealth(context);
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error(
					"Stand-virus mob giver {} stop-health check failed.",
					match.owner(),
					error);
			return -1.0F;
		}
	}

	private float safeExtraDamage(
			Match match,
			StandVirusMobGiverContext context) {
		try {
			return Math.max(0.0F, match.giver().extraDamage(context));
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error(
					"Stand-virus mob giver {} extra damage failed.",
					match.owner(),
					error);
			return 0.0F;
		}
	}

	@Nullable
	private Entity resolveArrowShooter() {
		return standArrowShooterUUID != null
				&& level instanceof ServerLevel serverLevel
				? serverLevel.getEntity(standArrowShooterUUID)
				: null;
	}

	private void triggerArrowCriterion(LivingEntity target) {
		if (resolveArrowShooter() instanceof ServerPlayer shooter) {
			ModCriteriaTriggers.triggerStandArrowHit(
					shooter,
					target,
					true,
					shooter == target);
		}
	}

	protected boolean giveStandFromVirus(LivingEntity entity) {
		boolean gaveStand;
		if (entity instanceof Player player) {
			AwakeningRoll roll = awakeningClaimed
					? new AwakeningRoll(StandUtil.validateAwakeningClaim(player, standToGive, awakeningRefusalTranslationKey),
							true, awakeningRefusalTranslationKey)
					: StandUniqueness.playerStandAtArrowGrant(player, standToGive);
			gaveStand = roll.result().map(
					stand -> StandArrowItem.giveResolvedStand(player, stand),
					error -> {
						refusePlayerAwakening(player, error, roll.claimed());
						return false;
					});
		}
		else {
			gaveStand = standToGive != null
					? StandArrowItem.giveStand(level, entity, standToGive)
					: StandArrowItem.giveStand(level, entity);
		}
		if (gaveStand) {
			onStandGivenByArrow(entity);
		}
		if (gaveStand && standArrowShooterUUID != null && level instanceof ServerLevel serverLevel) {
			Player shooterPlayer = serverLevel.getPlayerByUUID(standArrowShooterUUID);
			if (shooterPlayer instanceof ServerPlayer shooter) {
				ModCriteriaTriggers.triggerStandArrowHit(shooter, entity, true, shooter == entity);
			}
		}
		return gaveStand;
	}

	/**
	 * A denied claim or an ordinary roll with every remaining Stand held can refund levels already counted by the virus.
	 */
	private void refusePlayerAwakening(Player player, Component error, boolean claimed) {
		StandPower power = StandPower.get(player);
		boolean allStandsHeld = error.getContents() instanceof TranslatableContents text
				&& StandUtil.ALL_STANDS_HELD.equals(text.getKey());
		playerAwakeningRefused |= claimed || allStandsHeld;
		if (power == null || power.hasPower() || power.temporaryLoanId() != null
				|| !claimed && !allStandsHeld) {
			return;
		}
		int levels = getXpLevelsTakenByArrow();
		boolean refund = JojoModConfig.getCommonConfigInstance(false).refundArrowLevelsOnRefusal.get() && levels > 0;
		if (refund) {
			player.giveExperienceLevels(levels);
			synchedData.set(CONSUMED_LEVELS, 0);
		}
		player.displayClientMessage(allStandsHeld
				? Component.translatable(refund ? "jojo.uniqueness.arrow_refunded" : "jojo.uniqueness.arrow_refused", levels)
				: error, true);
	}

	private record MobGiverLookup(
			Resolution resolution,
			@Nullable Match match) {}


	@Override
	protected void writeAdditionalSaveData(CompoundTag nbt) {
		nbt.putInt("LevelsConsumed", synchedData.get(CONSUMED_LEVELS));
		if (standToGive != null) {
			nbt.putString("StandToGive", standToGive.getId().toString());
		}
		if (awakeningClaimed) {
			nbt.putBoolean("AwakeningClaimed", true);
			if (awakeningRefusalTranslationKey != null) {
				nbt.putString("AwakeningRefusalTranslationKey", awakeningRefusalTranslationKey);
			}
		}
		if (!standArrowItem.isEmpty() && level != null) {
			nbt.put("StandArrowItem", standArrowItem.save(level.registryAccess()));
		}
		if (standArrowShooterUUID != null) {
			nbt.putUUID("StandArrowShooter", standArrowShooterUUID);
		}
		if (mobGiverOwner != null) {
			nbt.putString("MobGiverOwner", mobGiverOwner.toString());
		}
		nbt.putInt("MobGiverAmplifier", mobGiverAmplifier);
		nbt.putBoolean(
				"MobGiverResolutionHandled",
				mobGiverResolutionHandled);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag nbt) {
		synchedData.set(CONSUMED_LEVELS, nbt.getInt("LevelsConsumed"));
		if (nbt.contains("StandToGive", Tag.TAG_STRING)) {
			standToGive = StandType.fromId(ResourceLocation.parse(nbt.getString("StandToGive")));
		}
		awakeningClaimed = nbt.getBoolean("AwakeningClaimed");
		awakeningRefusalTranslationKey = nbt.contains("AwakeningRefusalTranslationKey", Tag.TAG_STRING)
				? nbt.getString("AwakeningRefusalTranslationKey") : null;
		if (level != null && nbt.contains("StandArrowItem", Tag.TAG_COMPOUND)) {
			standArrowItem = ItemStack.parseOptional(level.registryAccess(), nbt.getCompound("StandArrowItem"));
		}
		if (nbt.hasUUID("StandArrowShooter")) {
			standArrowShooterUUID = nbt.getUUID("StandArrowShooter");
		}
		if (nbt.contains("MobGiverOwner", Tag.TAG_STRING)) {
			mobGiverOwner =
					ResourceLocation.tryParse(
							nbt.getString("MobGiverOwner"));
		}
		mobGiverAmplifier = Math.max(
				0,
				nbt.getInt("MobGiverAmplifier"));
		mobGiverResolutionHandled =
				nbt.getBoolean("MobGiverResolutionHandled");
	}

}
