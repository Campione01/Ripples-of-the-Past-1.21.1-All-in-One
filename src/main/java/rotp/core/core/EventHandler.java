package rotp.core.core;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.LifeformReflection;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.hamon.UndeadHamonBurn;
import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.ElementTags;
import rotp.core.api.interplay.InterplayRules;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.api.world.FinishedChunks;
import rotp.core.JojoModConfig;
import rotp.core.entityattachment.DataEventListeners;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.HamonSpreadEffect;
import rotp.core.mechanics.InPlaceRevival;
import rotp.core.mechanics.StunEffect;
import rotp.core.mechanics.resolve.ResolveCounter;
import rotp.core.mechanics.VampireSunBurnEffect;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.item.OilItem;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.network.s2c.TrRefreshMovementInTimeStopPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.slots.StandSlotScope;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.effect.UserStandEffects;
import rotp.core.powersystem.standpower.entity.StandUserGuard;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;
import rotp.core.subsystems.timestop.TimeStopTravel;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonUtil;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.ProjectileHamonChargeState;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.hamon.abilities.HamonPlantItemInfusionAbility;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismUtil;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.pillarman.abilities.PillarmanBladeBarrageAbility;
import rotp.core.impl.powers.pillarman.abilities.PillarmanBladeDashAttackAbility;
import rotp.core.impl.powers.pillarman.abilities.PillarmanUnnaturalAgilityAbility;
import rotp.core.impl.powers.hamon.abilities.HamonProtectionAbility;
import rotp.core.impl.powers.hamon.abilities.HamonRebuffOverdriveAbility;
import rotp.core.impl.powers.hamon.abilities.HamonRopeTrapAbility;
import rotp.core.impl.powers.hamon.abilities.HamonSendoWaveKickAbility;
import rotp.core.impl.powers.hamon.abilities.HamonSnakeMufflerAbility;
import rotp.core.impl.powers.vampirism.abilities.VampirismFreezeAbility;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.impl.stands.boyiiman.BoyIIManStandPartTakenEffect;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.impl.stands.crazydiamond.CrazyDAngeloRockPunchEffect;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import rotp.core.mixin.stand.magiciansred.AbstractFurnaceBlockEntityLitAccessor;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.sound.MultiSoundEventResolver;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent.Pre;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public class EventHandler {
	private static boolean applyingOiledWeaponHamonDamage;

	// 1.16 onMobSpawn ran at LOWEST, so it saw every other handler's spawn veto
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onFinalizeSpawn(FinalizeSpawnEvent event) {
		CocoJumboTurtleEntity.onRegularTurtleSpawn(event);
	}

	@SubscribeEvent
	public static void refreshCocoJumboPlayerViews(ServerTickEvent.Post event) {
		CocoJumboTurtleEntity.tickPlayerSpawnViews(event.getServer());
	}

	@SubscribeEvent
	public static void clearCocoJumboPlayerViews(ServerStoppedEvent event) {
		CocoJumboTurtleEntity.clearPlayerSpawnViews();
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLivingFall(LivingFallEvent event) {
		if (TimeStopTravel.gravityOff(event.getEntity())) {
			event.getEntity().resetFallDistance();
			event.setCanceled(true);
			return;
		}
		if (event.getDistance() <= 3.0F) {
			return;
		}
		LivingEntity entity = event.getEntity();
		StandPower standPower = StandPower.get(entity);
		PlayerPower playerPower = PlayerPower.get(entity);
		float standLeapStrength = standPower != null && standPower.hasPower()
				&& standPower.isLeapUnlocked() ? standPower.leapStrength() : 0.0F;
		float playerLeapStrength = playerPower != null ? playerPower.strongestLeapStrength() : 0.0F;
		float leapStrength = Math.max(standLeapStrength, playerLeapStrength);
		if (leapStrength > 0.0F) {
			event.setDistance(reduceLeapFallDistance(
					event.getDistance(), leapStrength));
		}
	}

	static float reduceLeapFallDistance(
			float fallDistance, float leapStrength) {
		if (fallDistance <= 3.0F || leapStrength <= 0.0F) {
			return fallDistance;
		}
		return Math.max(
				fallDistance - (leapStrength + 5.0F) * 3.0F, 0.0F);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLivingUseTotem(LivingUseTotemEvent event) {
		if (LivingRevivalBlockers.isBlocked(event.getEntity(), LivingRevivalKind.LETHAL_DAMAGE_RESCUE)) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLivingDeath(LivingDeathEvent event) {
		LivingEntity dead = event.getEntity();
		if (dead.level().isClientSide()) {
			return;
		}
		DEATH_DISCS.remove(dead);
		if (handleCheatDeath(event, dead)) {
			return;
		}
		boolean angeloRockPending = UserStandEffects.getEffectsTargetedBy(dead,
				ModStandAbilities.EFFECT_CD_PUNCH_ANGELO_ROCK.get())
				.anyMatch(CrazyDAngeloRockPunchEffect::preventTargetDeath);
		if ((angeloRockPending || AngeloRockEntity.preventTargetDeath(dead))
				&& !LivingRevivalBlockers.isBlocked(dead, LivingRevivalKind.LETHAL_DAMAGE_RESCUE)) {
			event.setCanceled(true);
			dead.setHealth(0.0001F);
			JojoModUtil.onLivingResurrect(dead);
		}
	}

	/**
	 * A death nobody has taken back; the Saint's Corpse is asked last. {@link JojoMod} registers this at LOWEST before
	 * anything else: every rescue of a higher priority, other mods' too, has had its turn, and what else settles a death
	 * at LOWEST comes after it.
	 */
	public static void settleDeath(LivingDeathEvent event) {
		LivingEntity dead = event.getEntity();
		if (dead.level().isClientSide() || SaintCorpseRescue.keepsAlive(event)) {
			return;
		}
		StandPower standPower = StandPower.get(dead);
		if (standPower != null) {
			standPower.userStandEffects.onStandUserDeath(dead);
			dropStandDiscOnDeath(dead, standPower);
			standPower.spawnSoulOnDeath(event.getSource());
		}
		MobEffectInstance freezeEffect = dead.getEffect(ModStatusEffects.FREEZE);
		if (freezeEffect != null && freezeEffect.getAmplifier() >= 3 && !(dead instanceof ServerPlayer)
				&& dead.level() instanceof ServerLevel level) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()),
					dead.getX(), dead.getY(0.5), dead.getZ(), 128,
					dead.getBbWidth() / 2, dead.getBbHeight() / 2,
					dead.getBbWidth() / 2, 0.25);
			SoundType soundtype = Blocks.ICE.defaultBlockState().getSoundType(level, dead.blockPosition(), null);
			level.playSound(null, dead.getX(), dead.getY(), dead.getZ(),
					SoundEvents.GLASS_BREAK, dead.getSoundSource(),
					(soundtype.getVolume() + 1.0F) / 2.0F, soundtype.getPitch() * 0.8F);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLivingDeathHamonTransfer(LivingDeathEvent event) {
		if (!event.isCanceled()) {
			HamonUtil.hamonPerksOnDeath(event.getEntity());
		}
	}

	// Server thread only. A later listener can still cancel the death, so the disc waits for the death's drops.
	private static final java.util.Map<LivingEntity, StandInstance> DEATH_DISCS = new java.util.WeakHashMap<>();

	private static void dropStandDiscOnDeath(LivingEntity dead, StandPower standPower) {
		JojoModConfig.Common config = JojoModConfig.getCommonConfigInstance(false);
		StandType type = standPower.getPowerType();
		// during a temporary loan the Stand on hand is borrowed: its one disc is in escrow and comes back at the restore
		if (!config.dropStandDisc.get() || type == null || standPower.temporaryLoanId() != null) {
			return;
		}
		boolean keepsStand = dead instanceof Player ? type.keepOnDeath(standPower) : config.keepStandOnDeath.get();
		if (!keepsStand) {
			standPower.getStandInstance().ifPresent(stand -> DEATH_DISCS.put(dead, stand.copy()));
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void onLivingDropsStandDisc(LivingDropsEvent event) {
		LivingEntity dead = event.getEntity();
		StandInstance stand = DEATH_DISCS.remove(dead);
		if (stand != null && !dead.level().isClientSide()) {
			issueDeathDisc(dead, stand);
		}
	}

	// A death that drops nothing (a spectator's, a villager its zombie killer converts) still leaves the disc.
	@SubscribeEvent
	public static void issueUndroppedDeathDiscs(ServerTickEvent.Post event) {
		if (DEATH_DISCS.isEmpty()) {
			return;
		}
		var pending = new java.util.ArrayList<>(DEATH_DISCS.entrySet());
		DEATH_DISCS.clear();
		for (var entry : pending) {
			if (entry.getKey().isDeadOrDying()) {
				issueDeathDisc(entry.getKey(), entry.getValue());
			}
		}
	}

	/**
	 * A creature that may have died goes on as another one with its Stand: the disc of its death is not to come any more,
	 * and one that lies there already is taken back.
	 *
	 * @return false if somebody or something has that disc by now, and the Stand with it
	 */
	public static boolean takeDeathDiscBack(LivingEntity creature) {
		return DEATH_DISCS.remove(creature) != null || StandDiscItem.takeBackFromGround(creature);
	}

	private static void issueDeathDisc(LivingEntity dead, StandInstance stand) {
		ItemStack disc = StandDiscItem.withStand(stand);
		StandDiscItem.markPutOut(dead, disc);
		ItemEntity item = new ItemEntity(dead.level(), dead.getX(), dead.getY(), dead.getZ(), disc);
		item.setDefaultPickUpDelay();
		if (!dead.level().addFreshEntity(item)) {
			StandDiscItem.takePutOut(dead, disc);
		}
	}

	private static boolean handleCheatDeath(LivingDeathEvent event, LivingEntity dead) {
		if (FateLedger.isFate(event.getSource()) || !dead.hasEffect(ModStatusEffects.CHEAT_DEATH)
				|| LivingRevivalBlockers.isBlocked(dead, LivingRevivalKind.HAMON_CHEAT_DEATH)) {
			return false;
		}
		event.setCanceled(true);
		dead.setHealth(dead.getMaxHealth() / 2.0F);
		dead.removeEffect(ModStatusEffects.CHEAT_DEATH);
		dead.clearFire();
		JojoModUtil.onLivingResurrect(dead);
		if (dead.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.POOF, dead.getX(), dead.getY(), dead.getZ(),
					20, dead.getBbWidth() * 2.0D - 1.0D, dead.getBbHeight(), dead.getBbWidth() * 2.0D - 1.0D, 0.02D);
			chorusFruitTeleport(dead);
			level.getEntitiesOfClass(Mob.class, dead.getBoundingBox().inflate(8.0D), mob -> mob.getTarget() == dead)
					.forEach(mob -> mob.setTarget(null));
		}
		dead.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 200, 0, false, false, true));
		PlayerPower.getPowerData(dead, ModPlayerPowers.HAMON).ifPresent(hamon -> {
			hamon.markCheatDeathConsumed(dead);
			// 1.16: Joseph fakes a death message and only he hears the giggle (a voice line would be muted by the invisibility)
			if (hamon.characterIs(ModHamonSkills.CHARACTER_JOSEPH.get()) && dead instanceof ServerPlayer joseph) {
				sendMemeDeathMessage(joseph, event.getSource().getLocalizedDeathMessage(dead));
				sendSoundToOnePlayer(joseph, ModSoundEvents.JOSEPH_GIGGLE, SoundSource.PLAYERS, 1.0F, 1.0F);
			}
		});
		return true;
	}

	// broadcast like ServerPlayer.die, without the death screen packet
	private static void sendMemeDeathMessage(ServerPlayer player, Component deathMessage) {
		if (!player.level().getGameRules().getBoolean(GameRules.RULE_SHOWDEATHMESSAGES)) {
			return;
		}
		PlayerList playerList = player.server.getPlayerList();
		Team team = player.getTeam();
		if (team == null || team.getDeathMessageVisibility() == Team.Visibility.ALWAYS) {
			playerList.broadcastSystemMessage(deathMessage, false);
		}
		else if (team.getDeathMessageVisibility() == Team.Visibility.HIDE_FOR_OTHER_TEAMS) {
			playerList.broadcastSystemToTeam(player, deathMessage);
		}
		else if (team.getDeathMessageVisibility() == Team.Visibility.HIDE_FOR_OWN_TEAM) {
			playerList.broadcastSystemToAllExceptTeam(player, deathMessage);
		}
	}

	private static void sendSoundToOnePlayer(ServerPlayer player, Holder<SoundEvent> sound,
			SoundSource source, float volume, float pitch) {
		PlayLevelSoundEvent.AtEntity soundEvent = EventHooks.onPlaySoundAtEntity(player, sound, source, volume, pitch);
		if (soundEvent.isCanceled() || soundEvent.getSound() == null || player.connection == null) {
			return;
		}
		player.connection.send(new ClientboundSoundPacket(MultiSoundEventResolver.resolve(soundEvent.getSound()),
				soundEvent.getSource(), player.getX(), player.getY(), player.getZ(),
				soundEvent.getNewVolume(), soundEvent.getNewPitch(), player.getRandom().nextLong()));
	}

	private static void chorusFruitTeleport(LivingEntity entity) {
		double x = entity.getX();
		double y = entity.getY();
		double z = entity.getZ();
		for (int i = 0; i < 16; i++) {
			double newX = x + (entity.getRandom().nextDouble() - 0.5D) * 16.0D;
			double newY = Math.max(entity.level().getMinBuildHeight(),
					Math.min(entity.level().getMaxBuildHeight() - 1,
							y + (double) (entity.getRandom().nextInt(16) - 8)));
			double newZ = z + (entity.getRandom().nextDouble() - 0.5D) * 16.0D;
			if (entity.randomTeleport(newX, newY, newZ, true)) {
				return;
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelLivingHeal(LivingHealEvent event) {
		LivingEntity entity = event.getEntity();
		float amount = event.getAmount();
		if (amount > 0 && entity.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN)
				&& !CoreWeaknesses.isRemoved(entity, CoreWeaknesses.SUNLIGHT)) {
			amount = VampireSunBurnEffect.reduceUndeadHealing();
		}
		if (amount > 0 && entity.hasEffect(ModStatusEffects.HAMON_SPREAD)
				&& !CoreWeaknesses.isRemoved(entity, CoreWeaknesses.HAMON)) {
			amount = HamonSpreadEffect.reduceUndeadHealing(entity.getEffect(ModStatusEffects.HAMON_SPREAD), amount);
		}
		if (amount > 0 && SunburstState.existing(entity).filter(SunburstState::healingRests).isPresent()) {
			amount = VampireSunBurnEffect.reduceUndeadHealing();
		}
		if (amount <= 0) {
			event.setCanceled(true);
		}
		event.setAmount(amount);
		VampirismUtil.consumeEnergyOnHeal(event);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onBoyIIManTakenArmsAttack(LivingIncomingDamageEvent event) {
		LivingEntity target = event.getEntity();
		DamageSource dmgSource = event.getSource();
		Entity attacker = dmgSource.getEntity();
		if (target.level().isClientSide() || attacker == null || target.is(attacker) || !target.isAlive()
				|| StoppedTime.holds(target)) {
			return;
		}
		if (attacker instanceof LivingEntity attackerLiving && attacker.is(dmgSource.getDirectEntity())) {
			StandPower attackerStand = StandPower.get(attackerLiving);
			StandPower boyIIManStand = StandPower.get(target);
			if (attackerStand != null && attackerStand.hasPower()
					&& attackerStand.getPowerType() != null
					&& boyIIManStand != null && boyIIManStand.hasPower()
					&& boyIIManStand.userStandEffects.getEffectsOfType(ModStandAbilities.EFFECT_BIIM_STAND_PART_TAKE.get())
							.anyMatch(effect -> isTakenArmsEffectTargetingAttacker(effect, attackerLiving, attackerStand))) {
				attackerLiving.hurt(dmgSource, event.getAmount());
				event.setCanceled(true);
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void redirectDamageFromGoldExperienceLifeforms(LivingIncomingDamageEvent event) {
		LivingEntity target = event.getEntity();
		DamageSource dmgSource = event.getSource();
		if (target.level().isClientSide() || !target.isAlive() || event.getAmount() <= 0) {
			return;
		}
		LivingEntity origin = CreatureBonds.attackOrigin(dmgSource);
		if (origin == null || target == origin) {
			return;
		}
		long now = target.level().getGameTime();
		GECreatedLifeformEffect lifeform = countingLifeform(target, now);
		if (lifeform == null) {
			return;
		}
		if (CreatureBonds.isFriendlyFire(origin, target)) {
			event.setCanceled(true);
			return;
		}
		StandPower creator = lifeform.getUserPower();
		boolean friendly = target instanceof Mob creature && CreatureBonds.relation(creature, origin).isFriendly();
		if (friendly && LifeformReflection.sparesCreatorAndFriends(creator)) {
			event.setCanceled(true);
			return;
		}
		// Counting attackers keep the legacy exemption. A lifeform frozen in stopped time takes the blow itself.
		if (countingLifeform(origin, now) == null && !StoppedTime.holds(target)) {
			LivingEntity recipient = dmgSource.getEntity() instanceof LivingEntity attacker ? attacker : origin;
			boolean dealtDamage = LifeformReflection.reflect(creator, target, recipient, dmgSource, event.getAmount());
			event.setCanceled(true);
			if (dealtDamage && !friendly && creator != null) {
				ResolveCounter.addResolve(creator, target, event.getAmount());
			}
		}
	}

	@javax.annotation.Nullable
	private static GECreatedLifeformEffect countingLifeform(LivingEntity target, long now) {
		return UserStandEffects.getEffectsTargetedBy(target, ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
				.filter(lifeform -> lifeform instanceof GECreatedLifeformEffect record && !record.isStopped()
						&& record.countsTowardLimit(now))
				.map(GECreatedLifeformEffect.class::cast).findAny().orElse(null);
	}

	// 1.16 ShearsItemMixin: shearing a GE lifeform fails and hurts the shearer for 1
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void refuseShearingGoldExperienceLifeforms(PlayerInteractEvent.EntityInteract event) {
		Player player = event.getEntity();
		if (!GoldExperienceLifeforms.refusesShearing(player, event.getItemStack(), event.getTarget())) {
			return;
		}
		if (!player.level().isClientSide()) {
			player.hurt(player.damageSources().playerAttack(player), 1.0F);
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
	}

	private static boolean isTakenArmsEffectTargetingAttacker(BoyIIManStandPartTakenEffect effect, LivingEntity attackerLiving, StandPower attackerStand) {
		if (!attackerLiving.getUUID().equals(effect.getTargetUUID()) || attackerStand.getPowerType() == null) {
			return false;
		}
		StandInstance partsTaken = effect.getPartsTaken();
		return partsTaken != null
				&& partsTaken.getStandId().equals(attackerStand.getPowerType().getId())
				&& partsTaken.hasPart(StandPart.ARMS);
	}

	// 1.16 onLivingDamage (LOWEST): held actions that cancelHeldOnGettingAttacked (The World's time stop charge,
	// barrages hit through the health link, Blood Drain, Devour, Hypnosis, add-on actions) stop on a hit.
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void cancelHeldActionsOnGettingAttacked(LivingDamageEvent.Post event) {
		EntityActionAbility.onUserGettingAttacked(event);
		EntityActionAbility.onUserHurtInWindup(event);
	}

	// the owner, 2026-11-26: a push breaks a time stop's charge (EntityActionAbility#setWindupBreak); after every change
	// to the knockback (the core's own at HIGHEST, a frozen target's at LOW) and only when it is not cancelled
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void breakChargesOnPush(LivingKnockBackEvent event) {
		EntityActionAbility.onUserPushedInWindup(event);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void scaleMeleeKnockback(LivingKnockBackEvent event) {
		EntityBodyScaleApplier.knockback(event);
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void scaleIncomingDamage(LivingIncomingDamageEvent event) {
		EntityBodyScaleApplier.incomingDamage(event);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void breakChargesOnBlast(ExplosionKnockbackEvent event) {
		EntityActionAbility.onUserBlastInWindup(event);
	}

	@SubscribeEvent
	public static void breakChargesOnStun(MobEffectEvent.Added event) {
		EntityActionAbility.onStunnedInWindup(event);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void reduceDamageToFrozenTimeStopTargets(LivingDamageEvent.Pre event) {
		LivingEntity target = event.getEntity();
		if (target.level().isClientSide() || !(target.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		TimeStopState state = serverLevel.getData(ModDataAttachmentTypes.TIME_STOP.get());
		if (state.shouldFreeze(target)) {
			float multiplier = JojoModConfig.getCommonConfigInstance(false).timeStopDamageMultiplier.get().floatValue();
			if (multiplier < 1 && DefencePiercing.piercesMitigation(event.getSource())) {
				return;
			}
			event.setNewDamage(event.getNewDamage() * multiplier);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void stackKnockbackForFrozenTimeStopTargets(LivingKnockBackEvent event) {
		LivingEntity target = event.getEntity();
		if (target.level().isClientSide() || !(target.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
		if (!serverLevel.hasData(attachmentType)) {
			return;
		}
		TimeStopState state = serverLevel.getData(attachmentType);
		if (state.shouldFreeze(target)) {
			TimeStopState.stackKnockbackWhileStopped(event);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onPillarmanUtilityIncomingDamage(LivingIncomingDamageEvent event) {
		// 1.16 onLivingHurtStart: a guarding Stand takes a hit it can take first; the checks below still run
		StandUserGuard.redirectToGuardingStand(event);
		// Owner, 2026-12-31: whoever a stop of time holds neither evades nor strikes back; a raised guard still stands.
		if (!DefencePiercing.piercesGuard(event.getSource()) && !StoppedTime.holds(event.getEntity())
				&& (VampirismFreezeAbility.onUserIncomingDamage(event)
				|| PillarmanBladeDashAttackAbility.onUserIncomingDamage(event)
				|| PillarmanBladeBarrageAbility.onUserIncomingDamage(event)
				|| PillarmanUnnaturalAgilityAbility.onUserIncomingDamage(event))) {
			event.setCanceled(true);
		}
		// 1.16 cancelDamageFromBlock: Hamon energy or a Hamon charge stops cactus and sweet berry bush damage
		if (HamonProtectionAbility.cancelDamageFromBlock(event.getEntity(), event.getSource(), event.getAmount())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onHamonProtectionIncomingDamage(LivingIncomingDamageEvent event) {
		boolean piercesGuard = DefencePiercing.piercesGuard(event.getSource());
		boolean answers = !piercesGuard && !StoppedTime.holds(event.getEntity());
		if (answers && HamonSendoWaveKickAbility.onUserIncomingDamage(event)) {
			event.setCanceled(true);
			return;
		}
		if (answers && HamonRebuffOverdriveAbility.onUserIncomingDamage(event)) {
			return;
		}
		if (answers && HamonSnakeMufflerAbility.onUserIncomingDamage(event)) {
			event.setCanceled(true);
			return;
		}
		// 1.16 blockDamage: the guarding Stand comes first, and a hit it blocked whole gets no Hamon protection
		if (StandUserGuard.blockDamage(event)) {
			return;
		}
		LivingEntity target = event.getEntity();
		DamageSource dmgSource = event.getSource();
		if (target.level().isClientSide() || dmgSource.getDirectEntity() == null
				|| dmgSource.is(DamageTypeTags.BYPASSES_ARMOR) || piercesGuard) {
			return;
		}
		Power<?> power = PowerClass.PLAYER_POWER.get(target);
		if (power != null) {
			float reduced = HamonProtectionAbility.reduceDamageAmount(power, target, dmgSource, event.getAmount());
			// 1.16: with Protection off, a hit Rebuff Overdrive's charge did not counter gets the same cut
			reduced = HamonRebuffOverdriveAbility.reduceDamageAmount(power, event, reduced);
			if (reduced != event.getAmount()) {
				event.setAmount(reduced);
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onOiledWeaponAttack(LivingIncomingDamageEvent event) {
		LivingEntity target = event.getEntity();
		DamageSource dmgSource = event.getSource();
		Entity attacker = dmgSource.getEntity();
		if (applyingOiledWeaponHamonDamage || target.level().isClientSide()
				|| dmgSource.is(DamageTypeTags.BYPASSES_ARMOR)
				|| !(attacker instanceof LivingEntity hamonUser)
				|| !attacker.is(dmgSource.getDirectEntity())) {
			return;
		}

		ItemStack weapon = hamonUser.getMainHandItem();
		OilItem.remainingOiledUses(weapon).ifPresent(oilUses ->
				PlayerPower.getPowerData(hamonUser, ModPlayerPowers.HAMON).ifPresent(hamon -> {
					float energyCost = 500.0F;
					if (hamon.getEnergy() >= energyCost && hamon.consumeEnergy(energyCost, hamonUser)) {
						applyingOiledWeaponHamonDamage = true;
						try {
							HamonAbilityHelpers.hamonHurt(target, hamonUser, 1.5F);
							hamon.hamonPointsFromAction(HamonData.HamonStat.STRENGTH, energyCost);
							OilItem.setWeaponOilUses(weapon, oilUses - 1);
							UndeadHamonBurn.carriedBy(hamonUser, Limb.MAIN_ARM);
						}
						finally {
							applyingOiledWeaponHamonDamage = false;
						}
					}
				}));
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onHamonItemToss(ItemTossEvent event) {
		HamonPlantItemInfusionAbility.chargeItemEntity(event.getPlayer(), event.getEntity());
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onPillarmanFoodEaten(LivingEntityUseItemEvent.Finish event) {
		LivingEntity entity = event.getEntity();
		if (entity.level().isClientSide()) {
			return;
		}
		// 1.16 onFoodEaten: an Enchanted Golden Apple under Weakness V starts the vampirism cure.
		if (event.getItem().is(Items.ENCHANTED_GOLDEN_APPLE)) {
			VampirismData.startCuringFromEnchantedGoldenApple(entity);
		}
		FoodProperties food = event.getItem().getFoodProperties(entity);
		if (food == null) {
			return;
		}
		PlayerPower.getPowerData(entity, ModPlayerPowers.PILLAR_MAN).ifPresent(pillarman -> {
			pillarman.addEnergy(entity, food.nutrition() * 10.0F);
			pillarman.syncOnUpdate(entity);
		});
		// 1.16 onFoodEaten: a Zombie eating meat gains nutrition * 10 energy and heals nutrition HP.
		// ItemTags.MEAT stands in for 1.16 Food.isMeat (same vanilla item set).
		if (event.getItem().is(ItemTags.MEAT)) {
			PlayerPower.getPowerData(entity, ModPlayerPowers.ZOMBIE).ifPresent(zombie -> {
				zombie.addEnergy(entity, food.nutrition() * 10.0F);
				entity.heal(food.nutrition());
				zombie.syncOnUpdate(entity);
			});
		}
	}

	// 1.16 onWakeUp: sleeping through the night refills Stand stamina;
	// waking up with the vampirism cure complete removes the power.
	@SubscribeEvent
	public static void onVampireCureWakeUp(PlayerWakeUpEvent event) {
		Player sleeper = event.getEntity();
		if (!sleeper.level().isClientSide()) {
			// wakeImmediately/updateLevel false only when the night was skipped
			if (!event.wakeImmediately() && !event.updateLevel()) {
				StandPower.getOptional(sleeper).ifPresent(stand -> {
					if (stand.hasPower()) {
						stand.setStamina(stand.getMaxStamina());
					}
				});
			}
			VampirismData.finishCuringOnWakingUp(sleeper);
		}
	}

	// 1.16 cancelPotionRemoval: hidden power passives survive milk, totems and effect clearing.
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void keepHiddenPowerPassiveEffect(MobEffectEvent.Remove event) {
		LivingEntity entity = event.getEntity();
		MobEffectInstance instance = event.getEffectInstance();
		if (instance != null && !entity.level().isClientSide()
				&& PassiveEffects.keepOwn(entity, instance)) {
			event.setCanceled(true);
		}
	}

	// 1.16 GameplayEventHandler stun rules: no sprinting, no interaction, no item pickup.
	@SubscribeEvent
	public static void stopSprintingInStun(PlayerTickEvent.Pre event) {
		stopSprintingInStun(event.getEntity());
	}

	/** What the core does as a player's tick starts (PlayerTickEvent.Pre); also run for a simulated copy (EntitySimulations). */
	public static void stopSprintingInStun(Player player) {
		if (player.isSprinting() && ModStatusEffects.isStunned(player)) {
			player.setSprinting(false);
		}
	}

	private static void cancelBlockedInteraction(PlayerInteractEvent event, Entity target,
			java.util.function.Consumer<InteractionResult> setResult) {
		if (ModStatusEffects.isStunned(event.getEntity())
				|| rotp.core.api.time.EntityTimeRates.isPersonallyFrozen(event.getEntity())
				|| rotp.core.api.time.EntityTimeRates.isPersonallyFrozen(target)) {
			((net.neoforged.bus.api.ICancellableEvent) event).setCanceled(true);
			if (setResult != null) {
				setResult.accept(InteractionResult.FAIL);
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelStunnedRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		cancelBlockedInteraction(event, null, event::setCancellationResult);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelStunnedRightClickItem(PlayerInteractEvent.RightClickItem event) {
		cancelBlockedInteraction(event, null, event::setCancellationResult);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelStunnedEntityInteract(PlayerInteractEvent.EntityInteract event) {
		cancelBlockedInteraction(event, event.getTarget(), event::setCancellationResult);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelStunnedEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
		cancelBlockedInteraction(event, event.getTarget(), event::setCancellationResult);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelStunnedLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
		cancelBlockedInteraction(event, null, null);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelMountInPersonalStop(EntityMountEvent event) {
		if (event.isMounting() && (rotp.core.api.time.EntityTimeRates.isPersonallyFrozen(event.getEntityMounting())
				|| rotp.core.api.time.EntityTimeRates.isPersonallyFrozen(event.getEntityBeingMounted()))) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelItemPickupInStunOrTimeStop(ItemEntityPickupEvent.Pre event) {
		if (ModStatusEffects.isStunned(event.getPlayer()) || TimeStopState.shouldFreezeOnServer(event.getPlayer())
				|| rotp.core.api.time.EntityTimeRates.isPersonallyFrozen(event.getPlayer())
				|| rotp.core.api.time.EntityTimeRates.isPersonallyFrozen(event.getItemEntity())) {
			event.setCanPickup(TriState.FALSE);
		}
	}

	// 1.16 releaseStun: a mob converted while stunned must not inherit the stun's NoAI.
	// convertTo discards the old mob (clearing its effects) before this event, so check the discard marker too.
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void releaseStunOnConversion(LivingConversionEvent.Post event) {
		LivingEntity old = event.getEntity();
		boolean wasStunned = ModStatusEffects.isStunned(old) || StunEffect.wasStunnedOnDiscard(old);
		if (event.getOutcome() instanceof Mob converted && converted.isNoAi()
				&& wasStunned && !ModStatusEffects.isStunned(converted)) {
			converted.setNoAi(false);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOW, receiveCanceled = true)
	public static void onHamonRopeTrapRightClick(PlayerInteractEvent.RightClickBlock event) {
		if (event.getHand() != InteractionHand.MAIN_HAND || event.getUseBlock().isFalse()) {
			return;
		}
		Player player = event.getEntity();
		if (player.isSpectator() || !player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty()) {
			return;
		}
		BlockPos pos = event.getHitVec().getBlockPos();
		BlockState blockState = player.level().getBlockState(pos);
		if (!blockState.is(Blocks.TRIPWIRE)) {
			return;
		}
		PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).ifPresent(hamon -> {
			if (hamon.isSkillLearned(ModHamonSkills.ROPE_TRAP.get())) {
				event.setCanceled(true);
				event.setCancellationResult(InteractionResult.SUCCESS);
				if (!player.level().isClientSide()) {
					HamonRopeTrapAbility.ropeTrap(player, pos, blockState, player.level(), hamon);
				}
			}
		});
	}

	static final int MAGICIANS_RED_FURNACE_LIT_TICKS = 12000;

	// 1.16 furnaceInteract: a summoned Magician's Red lights the furnace its user right-clicks; the GUI still opens
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onMagiciansRedFurnaceInteract(PlayerInteractEvent.RightClickBlock event) {
		if (event.getHand() != InteractionHand.MAIN_HAND || event.getUseBlock().isFalse()) {
			return;
		}
		Player player = event.getEntity();
		if (player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		BlockPos pos = event.getHitVec().getBlockPos();
		BlockState blockState = level.getBlockState(pos);
		if (!(blockState.getBlock() instanceof AbstractFurnaceBlock)) {
			return;
		}
		StandPower standPower = StandPower.get(player);
		if (standPower == null || !standPower.hasPower()) {
			return;
		}
		StandEntity stand = standPower.getSummonedStandEntity();
		boolean magiciansRed = standPower.getPowerType() == ModStands.MAGICIANS_RED.get();
		if (stand == null || (!magiciansRed && !stand.getType().is(ElementTags.entity(Element.FIRE)))
				|| !(level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity furnace)) {
			return;
		}
		AbstractFurnaceBlockEntityLitAccessor lit = (AbstractFurnaceBlockEntityLitAccessor) furnace;
		if (lit.jojo_ripples$getLitTime() >= MAGICIANS_RED_FURNACE_LIT_TICKS) return;
		Runnable light = () -> {
			lit.jojo_ripples$setLitTime(MAGICIANS_RED_FURNACE_LIT_TICKS);
			lit.jojo_ripples$setLitDuration(MAGICIANS_RED_FURNACE_LIT_TICKS);
			furnace.setChanged();
			if (magiciansRed) {
				StandUtil.broadcastSound(level, stand.position(), ModSoundEvents.MAGICIANS_RED_FIRE_BLAST,
						true, standPower, stand.getSoundSource(), 1.0F, 1.0F);
			}
			level.setBlock(pos, blockState.setValue(AbstractFurnaceBlock.LIT, true), 3);
		};
		if (magiciansRed) {
			light.run();
		}
		else if (!rotp.core.api.simulation.EntitySimulations.isSimulated(stand)) {
			InterplayRules.trigger(JojoMod.resLoc("fire_stand_furnace"), Element.FIRE, stand, null, pos, light);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOW, receiveCanceled = true)
	public static void onHungryZombieLeash(PlayerInteractEvent.EntityInteract event) {
		if (event.getTarget() instanceof HungryZombieEntity zombie
				&& event.getItemStack().is(Items.LEAD)
				&& !zombie.isEntityOwner(event.getEntity())) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.PASS);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onPillarmanHeatEatPrimedTnt(PlayerInteractEvent.EntityInteract event) {
		if (event.getHand() != InteractionHand.MAIN_HAND) {
			return;
		}
		Player player = event.getEntity();
		if (player.isSpectator() || player.level().isClientSide() || !(player.level() instanceof ServerLevel level)
				|| ModStatusEffects.isStunned(player)) {
			return;
		}
		Entity target = event.getTarget();
		if (!(target instanceof PrimedTnt) && !(target instanceof MinecartTNT)) {
			return;
		}
		PillarmanData pillarman = PlayerPower.getPowerData(player, ModPlayerPowers.PILLAR_MAN).orElse(null);
		if (pillarman == null || pillarman.getMode() != PillarmanMode.HEAT) {
			return;
		}
		int fuse = eatPrimedTntTarget(level, target);
		if (fuse < 0) {
			return;
		}
		pillarman.addEatenTntFuse(fuse);
		level.playSound(null, player, SoundEvents.GENERIC_EAT, player.getSoundSource(), 1.0F, 1.0F);
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
	}

	private static int eatPrimedTntTarget(ServerLevel level, Entity target) {
		if (target instanceof PrimedTnt tnt) {
			int fuse = tnt.getFuse();
			tnt.discard();
			return fuse;
		}
		if (target instanceof MinecartTNT tntMinecart && tntMinecart.getFuse() > -1) {
			int fuse = tntMinecart.getFuse();
			Minecart regularMinecart = EntityType.MINECART.create(level);
			if (regularMinecart != null) {
				regularMinecart.moveTo(tntMinecart.getX(), tntMinecart.getY(), tntMinecart.getZ(),
						tntMinecart.getYRot(), tntMinecart.getXRot());
				regularMinecart.setDeltaMovement(tntMinecart.getDeltaMovement());
				regularMinecart.setCustomName(tntMinecart.getCustomName());
				regularMinecart.setCustomNameVisible(tntMinecart.isCustomNameVisible());
				level.addFreshEntity(regularMinecart);
			}
			tntMinecart.discard();
			return fuse;
		}
		return -1;
	}

	@SubscribeEvent
	public static void onTimeStopEffectAdded(MobEffectEvent.Added event) {
		if (event.getOldEffectInstance() != null) {
			return;
		}
		if (event.getEffectInstance().getEffect().is(ModStatusEffects.TIME_STOP)) {
			handleTimeStopEffectChange(event.getEntity(), true, false);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onTimeStopEffectExpired(MobEffectEvent.Expired event) {
		if (event.getEffectInstance() != null
				&& event.getEffectInstance().getEffect().is(ModStatusEffects.TIME_STOP)) {
			handleTimeStopEffectChange(event.getEntity(), false, true);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onTimeStopEffectRemoved(MobEffectEvent.Remove event) {
		if (event.getEffect().is(ModStatusEffects.TIME_STOP)) {
			handleTimeStopEffectChange(event.getEntity(), false, false);
		}
	}

	private static void handleTimeStopEffectChange(LivingEntity entity, boolean effectAdded, boolean playCantMoveVoice) {
		if (entity.level().isClientSide() || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		ChunkPos chunkPos = new ChunkPos(entity.blockPosition());
		var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
		if (!level.hasData(attachmentType)) {
			return;
		}
		TimeStopState state = level.getData(attachmentType);
		if (!state.isTimeStopped(chunkPos)) {
			return;
		}
		state.refreshTimeStopEffectState(entity);
		PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity,
				new TrRefreshMovementInTimeStopPacket(entity.getId(), chunkPos, effectAdded));
		if (!effectAdded && playCantMoveVoice) {
			playDioCantMoveIfNeeded(entity, state, chunkPos);
		}
	}

	private static void playDioCantMoveIfNeeded(LivingEntity entity, TimeStopState state, ChunkPos chunkPos) {
		if (state.getTimeStopTicks(chunkPos) < 40) {
			return;
		}
		StandPower standPower = StandPower.get(entity);
		if (standPower == null || !standPower.hasPower() || standPower.getPowerType() != ModStands.THE_WORLD.get()) {
			return;
		}
		JojoModUtil.sayVoiceLine(entity, ModSoundEvents.DIO_CANT_MOVE);
	}

	@SubscribeEvent
	public static void onEntityCreated(EntityJoinLevelEvent event) {
		onEntityJoined(event.getEntity(), event.getLevel(), event.loadedFromDisk());
	}

	/** What the core does as an entity joins a level; also run for a copy kept outside the world (EntitySimulations). */
	public static void onEntityJoined(Entity entity, Level level, boolean loadedFromDisk) {
		if (entity instanceof LivingEntity living && !level.isClientSide()) {
			NativeGifts.onJoin(living);
		}
		/* 
		 * Attach the power data to the player.
		 * The capabilities system is now strictly per-EntityType, can't have an instanceof check anymore 
		 * for smth like a "Mobs with Stands"-type of addon, so we're not using it this time.
		 */ 
		if (entity instanceof Player user) {
			for (PowerClass<?> powerClass : PowerClass.values()) {
				powerClass.attachPower(user);
			}
		}
		else if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
			if (entity instanceof Mob mob) {
				VampirismUtil.editMobAiGoals(mob);
				TimeStopState.restoreLoadedMobIfNoStopHoldsIt(mob, serverLevel);
			}
			if (!loadedFromDisk && entity instanceof Projectile projectile) {
				HamonUtil.tryChargeProjectile(projectile);
			}
			if (entity instanceof Chicken chicken) {
				HamonUtil.tryChargeChickenFromChargedEgg(chicken);
			}
			var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
			if (serverLevel.hasData(attachmentType)) {
				TimeStopState state = serverLevel.getData(attachmentType);
				if (state.isTimeStopped(entity)) {
					onEntityEnteredTimeStop(entity, state);
				}
			}
		}
	}

	@SubscribeEvent
	public static void onProjectileImpact(ProjectileImpactEvent event) {
		ProjectileHamonChargeState.get(event.getProjectile()).onTargetHit(event.getRayTraceResult());
	}

	// rule G1: a rewind ends the time stops that began after its point inside its region; and the souls of deaths since then
	@SubscribeEvent
	public static void onRewindApplied(RewindAppliedEvent event) {
		SoulEntity.endLetGoSince(event);
		var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
		if (event.getLevel().hasData(attachmentType)) {
			event.getLevel().getData(attachmentType).endStopsBegunAfter(event.getRewindPoint(), event.getRegion(),
					event::sparesTimeAbilityOf);
		}
	}

	@SubscribeEvent
	public static void onLevelTick(LevelTickEvent.Post event) {
		if (!event.getLevel().isClientSide() && event.getLevel() instanceof ServerLevel level) {
			level.getData(ModDataAttachmentTypes.CHARGED_HAMON_EGGS.get()).tick();
		}
	}

	private static void onEntityEnteredTimeStop(Entity entity, TimeStopState state) {
		state.reconcileFrozenEntity(entity);
	}

	@SubscribeEvent
	public static void onEntityTickPre(Pre event) {
		Entity entity = event.getEntity();
		if (!entity.level().isClientSide() && entity.level() instanceof ServerLevel level) {
			var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
			if (level.hasData(attachmentType)) {
				TimeStopState state = level.getData(attachmentType);
				if (state.interruptTickEarly(entity)) {
					DataEventListeners data = entityEventListeners(entity);
					if (data != null) {
						StandSlotScope.tickData(entity, data);
					}
					event.setCanceled(true);
				}
			}
		}
	}

	@SubscribeEvent
	public static void onEntityTick(EntityTickEvent.Post event) {
		onEntityTicked(event.getEntity());
		if (event.getEntity() instanceof LivingEntity living) EntityBodyScaleApplier.tickLiving(living);
		InPlaceRevival.afterTick(event.getEntity());
	}

	/** What the core does after an entity's tick; also run for a copy kept outside the world (EntitySimulations). */
	public static void onEntityTicked(Entity entity) {
		DataEventListeners data = entityEventListeners(entity);
		if (data != null) {
			StandSlotScope.tickData(entity, data);
		}
		if (!entity.level().isClientSide() && entity.level() instanceof ServerLevel level) {
			var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
			if (level.hasData(attachmentType)) {
				TimeStopState state = level.getData(attachmentType);
				state.reconcileFrozenEntity(entity);
			}
			// every tick, as 1.16 did: the damage cooldown alone paces the sun, 4 every 10 ticks
			if (entity instanceof LivingEntity living) {
				SunWeakness.tickSunBurn(living, level);
			}
			if (entity instanceof Player player) {
				removeMagiciansRedFireUnderPlayer(player, level);
			}
		}
	}

	private static void removeMagiciansRedFireUnderPlayer(Player player, ServerLevel level) {
		if (!player.isAlive()) {
			return;
		}
		StandPower standPower = StandPower.get(player);
		if (standPower == null || !standPower.hasPower()
				|| standPower.getPowerType() != ModStands.MAGICIANS_RED.get()
				|| standPower.getSummonedStandEntity() == null) {
			return;
		}
		AABB hitbox = player.getBoundingBox();
		BlockPos pos1 = BlockPos.containing(hitbox.minX + 0.001D, hitbox.minY + 0.001D, hitbox.minZ + 0.001D);
		BlockPos pos2 = BlockPos.containing(hitbox.maxX - 0.001D, hitbox.maxY - 0.001D, hitbox.maxZ - 0.001D);
		BlockPos.MutableBlockPos blockPos = new BlockPos.MutableBlockPos();
		if (!FinishedChunks.areReady(level, pos1, pos2)) {
			return;
		}
		for (int x = pos1.getX(); x <= pos2.getX(); ++x) {
			for (int y = pos1.getY(); y <= pos2.getY(); ++y) {
				for (int z = pos1.getZ(); z <= pos2.getZ(); ++z) {
					blockPos.set(x, y, z);
					BlockState blockState = level.getBlockState(blockPos);
					if (!blockState.isAir() && blockState.getBlock() instanceof BaseFireBlock
							&& FinishedChunks.isReadyWithNeighbours(level, blockPos)) {
						JojoModUtil.destroyBlock(level, blockPos, false, null);
					}
				}
			}
		}
	}

	@SubscribeEvent
	public static void onStartTracking(PlayerEvent.StartTracking event) {
		ServerPlayer player = (ServerPlayer) event.getEntity();
		if (event.getTarget() instanceof LivingEntity living && player.level().hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
			player.level().getData(ModDataAttachmentTypes.TIME_STOP.get()).syncMovementGrant(player, living);
		}
		DataEventListeners trackedData = entityEventListeners(event.getTarget());
		if (trackedData != null) {
			trackedData.onTracking(player);
		}
	}

	@SubscribeEvent
	public static void onPlayerClone(PlayerEvent.Clone event) {
		Player original = event.getOriginal();
		if (original instanceof ServerPlayer serverPlayer) {
			endTimeStopSuspension(serverPlayer, serverPlayer.serverLevel());
		}
		DataEventListeners data = entityEventListeners(original);
		if (data != null) {
			Player newEntity = event.getEntity();
			boolean wasDeath = event.isWasDeath();
			data.onClone(newEntity, wasDeath);
			keepHealthOfNewBody(original, newEntity, wasDeath);
			// after the loop so the PlayerPower stamina factor is already cloned
			StandPower newStandPower = StandPower.get(newEntity);
			if (newStandPower != null) {
				newStandPower.refillStaminaAfterClone();
			}
		}
	}
	
	// ServerPlayer.restoreFrom has set the new body's health by the most it has without any modifier
	private static void keepHealthOfNewBody(Player original, Player newBody, boolean wasDeath) {
		float mostWithoutPowers = newBody.getMaxHealth();
		PlayerPower power = PlayerPower.get(newBody);
		if (power != null) {
			power.onNewBody();
		}
		NativeGifts.refresh(newBody);
		if (newBody.getMaxHealth() > mostWithoutPowers) {
			newBody.setHealth(wasDeath ? newBody.getMaxHealth() : original.getHealth());
		}
	}

	@SubscribeEvent
	public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		ServerPlayer player = (ServerPlayer) event.getEntity();
		syncAttachedData(player);
		resendTimeStopState(player);
	}

	@SubscribeEvent
	public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			endTimeStopSuspension(player, player.serverLevel());
			JojoModConfig.resetClientSyncedConfig(player);
			handleTimeStopPlayerLogout(player);
		}
	}

	// 1.16 GameplayEventHandler.onPlayerLogout: stop the leaving user's Stand effects.
	@SubscribeEvent
	public static void onStandUserLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			StandPower standPower = StandPower.get(player);
			if (standPower != null) {
				standPower.userStandEffects.onStandUserLogout(player);
			}
			returnHeldItems(player);
		}
	}

	// a dedicated server that stops saves its players without logging them out
	@SubscribeEvent
	public static void returnStandHeldItems(ServerStoppingEvent event) {
		event.getServer().getPlayerList().getPlayers().forEach(EventHandler::returnHeldItems);
	}

	private static void returnHeldItems(ServerPlayer player) {
		StandSlots.powers(player).forEach(StandPower::returnHeldItems);
	}

	private static void handleTimeStopPlayerLogout(ServerPlayer player) {
		var server = player.getServer();
		if (server == null) {
			return;
		}
		var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
		if (server.getPlayerList().getPlayerCount() <= 1) {
			for (ServerLevel level : server.getAllLevels()) {
				if (level.hasData(attachmentType)) {
					level.getData(attachmentType).reset();
				}
			}
		}
		else {
			ServerLevel level = player.serverLevel();
			if (level.hasData(attachmentType)) {
				TimeStopState state = level.getData(attachmentType);
				state.endAbsoluteStopForDepartingOwner(player);
				state.removeInstance(player.getId());
			}
		}
	}

	@SubscribeEvent
	public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		ServerPlayer player = (ServerPlayer) event.getEntity();
		clearTimeStopStateFromPreviousLevel(player, event.getFrom());
		// The client's new player knows nothing of the keys still down, so their release never comes: Hamon breath went on for
		// good. A Stand's held move goes with the Stand, or may be the one that has brought its user here.
		AbilityInput.interruptHeldInputs(player, PowerClass.PLAYER_POWER);
		syncAttachedData(player);
		resendTimeStopState(player);
	}

	@SubscribeEvent
	public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
		ServerPlayer player = (ServerPlayer) event.getEntity();
		syncAttachedData(player);
		resendTimeStopState(player);
	}

	// 1.16 onGameModeChange: entering Creative clears both powers' ability cooldowns and the stun effects
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onGameModeChange(PlayerEvent.PlayerChangeGameModeEvent event) {
		if (event.getNewGameMode() == net.minecraft.world.level.GameType.CREATIVE) {
			Player player = event.getEntity();
			PlayerPower playerPower = PlayerPower.get(player);
			if (playerPower != null) {
				playerPower.resetAbilityCooldowns();
			}
			StandPower standPower = StandPower.get(player);
			if (standPower != null) {
				standPower.resetAbilityCooldowns();
			}
			player.removeEffect(ModStatusEffects.IMMOBILIZE);
			player.removeEffect(ModStatusEffects.STUN);
			player.removeEffect(ModStatusEffects.HAMON_SHOCK);
		}
	}

	public static void syncAttachedData(ServerPlayer player) {
		JojoModConfig.syncWithClient(player);
		DataEventListeners data = entityEventListeners(player);
		if (data != null) {
			data.onSyncToPlayer(player);
		}
	}

	private static void resendTimeStopState(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
		if (level.hasData(attachmentType)) {
			TimeStopState state = level.getData(attachmentType);
			state.resendCurrentStateToPlayer(player);
			state.reconcileFrozenEntity(player);
		}
		else {
			PacketDistributor.sendToPlayer(player, new rotp.core.network.s2c.TrTimeStopPlayerStatePacket(
					true, true, false, level.dimension()));
		}
	}

	private static void endTimeStopSuspension(ServerPlayer player, ServerLevel level) {
		var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
		if (level.hasData(attachmentType)) {
			level.getData(attachmentType).endSuspension(player);
		}
	}

	private static void clearTimeStopStateFromPreviousLevel(ServerPlayer player, ResourceKey<Level> previousDimension) {
		var server = player.getServer();
		if (server == null) {
			return;
		}
		var previousLevel = server.getLevel(previousDimension);
		if (previousLevel == null) {
			return;
		}
		var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
		if (previousLevel.hasData(attachmentType)) {
			endTimeStopSuspension(player, previousLevel);
			previousLevel.getData(attachmentType).clearActiveInstancesFromPlayer(player);
		}
	}

	@Nullable
	private static DataEventListeners entityEventListeners(Entity entity) {
		AttachmentType<DataEventListeners> key = ModDataAttachmentTypes.DATA_EVENT_HELPER.get();
		return entity.hasData(key) ? entity.getData(key) : null;
	}

}
