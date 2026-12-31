package rotp.core.impl.powers.hamon.abilities;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.hamon.HamonForm;
import rotp.core.api.hamon.HamonTargetRedirects;
import rotp.core.api.stand.StandUserSize;
import rotp.core.init.ModCriteriaTriggers;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.item.GlovesItem;
import rotp.core.mechanics.HamonSpreadEffect;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.entity.TargetContacts;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.network.s2c.TrHamonParticlesPacket;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.StandPrecisionRay;
import rotp.core.util.functions.DamageUtil;
import rotp.core.impl.powers.hamon.EntityHamonChargeState;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.entity.CrimsonBubbleEntity;
import rotp.core.impl.powers.pillarman.PillarmanData;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Slice 5b bundle 7 helper — shared geometry / damage helpers for Hamon abilities.
 *
 * <p>Centralizes the original Hamon damage rules: non-Hamon-affected targets take
 * 20%, Pillar Men take 50%, Satiporoja scarf reduces or negates damage, and hits
 * bypass normal invulnerability ticks.</p>
 */
public final class HamonAbilityHelpers {
	private static final float[] DAMAGE_FOR_HAMON_SPREAD_EFFECT = new float[] { 5.0F, 12.5F, 25.0F, 50.0F, 125.0F };
	private static final float HAMON_SPREAD_DAMAGE_DECAY = 0.1F;
	private static final String HAMON_SPREAD_DAMAGE_TAG = "jojo_ripples.hamon_spread_damage";
	private static final String HAMON_SPREAD_DAMAGE_TICK_TAG = "jojo_ripples.hamon_spread_damage_tick";

	public static final class HamonAttackProperties {
		public static final HamonAttackProperties DEFAULT = new HamonAttackProperties(true, null);
		public static final HamonAttackProperties NO_SOURCE_ENTITY_HAMON_MULTIPLIER = new HamonAttackProperties(false, null);

		private final boolean sourceEntityHamonMultiplier;
		@Nullable private final ParticleOptions sparkParticle;

		private HamonAttackProperties(boolean sourceEntityHamonMultiplier, @Nullable ParticleOptions sparkParticle) {
			this.sourceEntityHamonMultiplier = sourceEntityHamonMultiplier;
			this.sparkParticle = sparkParticle;
		}

		/** The same with another spark on the target, null for the ordinary one. */
		public HamonAttackProperties withSpark(@Nullable ParticleOptions spark) {
			return spark == sparkParticle ? this : new HamonAttackProperties(sourceEntityHamonMultiplier, spark);
		}
	}

	private HamonAbilityHelpers() {}

	@Nullable
	public static LivingEntity findFrontConeTarget(LivingEntity user, Level level, double reach, double minCos) {
		reach *= StandUserSize.power(user).reachScale();
		Vec3 lookXZ = user.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
		AABB cone = user.getBoundingBox().inflate(reach, 0.5, reach).expandTowards(lookXZ.scale(reach));
		List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, cone,
				e -> e != user && e.isAlive() && e.isPickable());
		Vec3 origin = user.position();
		LivingEntity best = null;
		double bestSq = Double.MAX_VALUE;
		for (LivingEntity c : candidates) {
			Vec3 to = c.position().subtract(origin);
			if (to.lengthSqr() < 1e-6) continue;
			double cos = lookXZ.dot(to.normalize());
			if (cos < minCos) continue;
			double sq = to.lengthSqr();
			if (sq < bestSq) {
				best = c;
				bestSq = sq;
			}
		}
		return best;
	}

	public static List<LivingEntity> findFrontConeTargets(LivingEntity user, Level level, double reach, double minCos) {
		reach *= StandUserSize.power(user).reachScale();
		Vec3 lookXZ = user.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
		AABB cone = user.getBoundingBox().inflate(reach, 0.5, reach).expandTowards(lookXZ.scale(reach));
		Vec3 origin = user.position();
		List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, cone,
				e -> e != user && e.isAlive() && e.isPickable());
		candidates.removeIf(c -> {
			Vec3 to = c.position().subtract(origin);
			if (to.lengthSqr() < 1e-6) return true;
			return lookXZ.dot(to.normalize()) < minCos;
		});
		return candidates;
	}

	/** The native racial multiplier, with full suppression treated as an ordinary target. */
	public static float hamonDamageMultiplier(LivingEntity target) {
		if (!JojoDefinitions.isAffectedByHamon(target)) {
			return 0.2F;
		}
		return PlayerPower.getPowerData(target, ModPlayerPowers.PILLAR_MAN).isPresent() ? 0.5F : 1.0F;
	}

	public static boolean hamonHurt(@Nullable LivingEntity target, LivingEntity user, float baseDamage) {
		return hamonHurt(target, baseDamage, user, user);
	}

	public static boolean hamonHurt(@Nullable LivingEntity target, float baseDamage,
			@Nullable Entity directEntity, @Nullable Entity causingEntity) {
		return hamonHurt(target, baseDamage, directEntity, causingEntity, null);
	}

	// Only direct attacks can travel along an aimed conductor. Never retarget a projectile or a different victim.
	@Nullable
	private static LivingEntity damageTarget(@Nullable LivingEntity target, @Nullable Entity direct) {
		return target == null && direct instanceof LivingEntity attacker ? HamonTargetRedirects.find(attacker, null) : target;
	}

	// sparkParticle: 1.16 HamonAttackProperties.hamonParticle, null for the default spark
	public static boolean hamonHurt(@Nullable LivingEntity target, float baseDamage,
			@Nullable Entity directEntity, @Nullable Entity causingEntity, @Nullable ParticleOptions sparkParticle) {
		target = damageTarget(target, directEntity);
		if (target == null || refusesHamonHit(target)) {
			return false;
		}
		return hamonHurtWithAmountAndSparks(target, Math.max(hamonDamageAmount(target, baseDamage), 0.0F),
				hamonDamageSource(target.level(), directEntity, causingEntity), sparkParticle);
	}

	// 1.16 DamageUtil.dealHamonDamage did not look at the amount: a hit of zero (an efficiency of 0, an empty glider)
	// still went to hurt(), which a mob accepts (hurt animation, knockback, true) and a player refuses. It refused
	// only a charged or stone-form target and a Hamon user in a Satiporoja scarf.
	public static boolean refusesHamonHit(LivingEntity target) {
		return targetHasHamonDamageImmunity(target)
				|| hasSatiporojaScarf(target) && PlayerPower.getPowerData(target, ModPlayerPowers.HAMON).isPresent();
	}

	public static boolean hamonHurtAllowingZero(LivingEntity target, float baseDamage,
			@Nullable Entity directEntity, @Nullable Entity causingEntity) {
		return hamonHurt(target, baseDamage, directEntity, causingEntity, null);
	}

	// 1.16 dealHamonDamage built EntityDamageSource(direct) for a direct entity without an indirect one, and its
	// getEntity() is that direct entity: it is the attacker hurt() knocks the target away from.
	public static DamageSource hamonDamageSource(Level level, @Nullable Entity directEntity, @Nullable Entity causingEntity) {
		return DamageUtil.make(level, ModDamageTypes.HAMON, directEntity, causingEntity != null ? causingEntity : directEntity);
	}

	public static boolean hamonHurtWithSource(@Nullable LivingEntity target, float baseDamage, DamageSource source) {
		target = damageTarget(target, source.getDirectEntity());
		if (target == null || refusesHamonHit(target)) {
			return false;
		}
		return hamonHurtWithAmount(target, Math.max(hamonDamageAmount(target, baseDamage), 0.0F), source);
	}

	public static boolean hamonHurtWithAmount(@Nullable LivingEntity target, float damage, DamageSource source) {
		target = damageTarget(target, source.getDirectEntity());
		return target != null && hamonHurtWithAmountAndSparks(target, damage, source, null);
	}

	private static boolean hamonHurtWithAmountAndSparks(LivingEntity target, float damage, DamageSource source,
			@Nullable ParticleOptions sparkParticle) {
		if (targetHasHamonDamageImmunity(target)) {
			return false;
		}
		StandUserSize.Snapshot size = source.getEntity() instanceof LivingEntity attacker
				? StandUserSize.power(attacker) : StandUserSize.IDENTITY;
		float dealtDamage = hamonDamageAfterSuppression(target,
				damage * (sourceEntityHamonMultiplier(source) * size.statScale() * configHamonDamageMultiplier()));
		int invulTicks = target.invulnerableTime;
		float lastHurt = target.lastHurt;
		target.invulnerableTime = 0;
		boolean hurt = target.hurt(source, dealtDamage);
		target.invulnerableTime = invulTicks;
		target.lastHurt = lastHurt;
		if (hurt) {
			target.hurtMarked = true;
			float fxScale = source.getEntity() instanceof CrimsonBubbleEntity bubble ? bubble.getFxScale() : size.fxScale();
			LivingEntity hamonUser = source.getEntity() instanceof LivingEntity attacker ? attacker : null;
			HamonForm form = HamonData.formOf(hamonUser);
			sendHamonSparkEmitter(target, dealtDamage, form.spark() != null ? form.spark() : sparkParticle, fxScale);
			applyHamonSpread(target, damage, source);
			if (hamonUser != null && !target.level().isClientSide()) {
				form.afterHit(hamonUser, target, source.getDirectEntity());
			}
			if (target instanceof ServerPlayer player
					&& target.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SATIPOROJA_SCARF.get())
					&& JojoDefinitions.isAffectedByHamon(target)) {
				ModCriteriaTriggers.triggerVampireHamonDamageScarf(player);
			}
		}
		return hurt;
	}

	public static boolean hamonHurtWithAmount(@Nullable LivingEntity target, float damage, DamageSource source,
			HamonAttackProperties attackProperties) {
		target = damageTarget(target, source.getDirectEntity());
		if (attackProperties.sourceEntityHamonMultiplier) {
			return target != null && hamonHurtWithAmountAndSparks(target, damage, source, attackProperties.sparkParticle);
		}
		return target != null && hurtBlastContact(target, damage, source, attackProperties.sparkParticle);
	}

	/** Blast damage already accounts for its source. Only the struck part applies its damage rules. */
	@org.jetbrains.annotations.ApiStatus.Internal
	public static boolean hurtBlastContact(Entity contact, float damage, DamageSource source) {
		return hurtBlastContact(contact, damage, source, null);
	}

	private static boolean hurtBlastContact(Entity contact, float damage, DamageSource source,
			@Nullable ParticleOptions sparkParticle) {
		if (!(TargetContacts.owner(contact) instanceof LivingEntity target) || targetHasHamonDamageImmunity(target)) {
			return false;
		}
		float dealtDamage = hamonDamageAfterSuppression(target, damage * configHamonDamageMultiplier());
		boolean hurt = DamageUtil.hurtThroughInvulTicks(contact, source, dealtDamage);
		if (hurt) {
			target.hurtMarked = true;
			LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
			ParticleOptions formSpark = HamonData.formOf(attacker).spark();
			sendHamonSparkEmitter(target, dealtDamage, formSpark != null ? formSpark : sparkParticle,
					attacker != null ? StandUserSize.power(attacker).fxScale() : 1.0F);
			if (target instanceof ServerPlayer player
					&& target.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SATIPOROJA_SCARF.get())
					&& JojoDefinitions.isAffectedByHamon(target)) {
				ModCriteriaTriggers.triggerVampireHamonDamageScarf(player);
			}
		}
		return hurt;
	}

	/** HALF scales the hit only. The caller feeds the unscaled amount to Hamon Spread. */
	private static float hamonDamageAfterSuppression(LivingEntity target, float damage) {
		return CoreWeaknesses.HALF.equals(EntityWeaknesses.activeGrade(target, CoreWeaknesses.HAMON))
				? damage * 0.5F : damage;
	}

	// 1.16 DamageUtil: the hamonDamageMultiplier config scales every Hamon hit, spread excluded
	public static float configHamonDamageMultiplier() {
		return JojoModConfig.getCommonConfigInstance(false).hamonDamageMultiplier.get().floatValue();
	}

	private static float sourceEntityHamonMultiplier(DamageSource source) {
		if (!(source.getEntity() instanceof LivingEntity attacker)) {
			return 1.0F;
		}
		return PlayerPower.getPowerData(attacker, ModPlayerPowers.HAMON)
				.map(HamonData::getHamonDamageMultiplier)
				.orElse(1.0F);
	}

	private static void applyHamonSpread(LivingEntity target, float damageReceived, DamageSource source) {
		if (target.level().isClientSide() || damageReceived <= 0.0F
				|| !JojoDefinitions.isAffectedByHamon(target) || hasSatiporojaScarf(target)
				|| !(source.getEntity() instanceof LivingEntity attacker)) {
			return;
		}
		PlayerPower.getPowerData(attacker, ModPlayerPowers.HAMON)
				.filter(hamon -> hamon.isSkillLearned(ModHamonSkills.HAMON_SPREAD.get()))
				.ifPresent(hamon -> addHamonSpreadDamage(target,
						damageReceived * hamon.getHamonDamageMultiplier(),
						!hasExplicitHamonSpreadApplication(attacker)));
	}

	private static boolean hasExplicitHamonSpreadApplication(LivingEntity attacker) {
		var action = LivingComponentAction.getCurEntityAction(attacker);
		return action instanceof HamonSunlightYellowOverdriveBarrageAbility.SYOverdriveBarrageInstance barrage
				&& "syo_barrage_finisher".equals(barrage.getAnimationForPhase().name());
	}

	private static void addHamonSpreadDamage(LivingEntity target, float damageReceived, boolean applyEffect) {
		CompoundTag data = target.getPersistentData();
		long gameTime = target.level().getGameTime();
		float receivedHamonDamage = data.getFloat(HAMON_SPREAD_DAMAGE_TAG);
		if (data.contains(HAMON_SPREAD_DAMAGE_TICK_TAG)) {
			long elapsedTicks = Math.max(gameTime - data.getLong(HAMON_SPREAD_DAMAGE_TICK_TAG), 0L);
			receivedHamonDamage = Math.max(receivedHamonDamage - elapsedTicks * HAMON_SPREAD_DAMAGE_DECAY, 0.0F);
		}
		receivedHamonDamage += damageReceived;
		data.putFloat(HAMON_SPREAD_DAMAGE_TAG, receivedHamonDamage);
		data.putLong(HAMON_SPREAD_DAMAGE_TICK_TAG, gameTime);

		for (int i = DAMAGE_FOR_HAMON_SPREAD_EFFECT.length - 1; i >= 0; i--) {
			if (receivedHamonDamage >= DAMAGE_FOR_HAMON_SPREAD_EFFECT[i]) {
				if (applyEffect) {
					int duration = 60 + 40 * i;
					HamonSpreadEffect.giveEffectTo(target, duration, i);
				}
				break;
			}
		}
	}

	private static boolean targetHasHamonDamageImmunity(LivingEntity target) {
		if (EntityHamonChargeState.get(target).hasHamonCharge()) {
			return true;
		}
		return PlayerPower.getPowerData(target, ModPlayerPowers.PILLAR_MAN)
				.map(PillarmanData::isStoneFormEnabled)
				.orElse(false);
	}

	// 1.16 hamonParticle: the coloured spark rides the hit's emitter, no separate burst (particleCount unused)
	public static boolean hamonHurtWithParticles(LivingEntity target, LivingEntity user,
			float baseDamage, ParticleOptions particles, int particleCount) {
		return hamonHurt(target, baseDamage, user, user, particles);
	}

	// 1.16 DamageUtil.dealHamonDamage: every landed Hamon hit sparks on the target, scaled by the dealt damage
	private static void sendHamonSparkEmitter(LivingEntity target, float dealtDamage, @Nullable ParticleOptions sparkParticle,
			float fxScale) {
		if (target.level().isClientSide()) {
			return;
		}
		TrHamonParticlesPacket packet = TrHamonParticlesPacket.emitter(target,
				dealtDamage / (HamonData.MAX_HAMON_STRENGTH_MULTIPLIER * 5.0F), 1.0F, sparkParticle, fxScale);
		if (packet != null) {
			lastSparkEmitter = packet;
			TrHamonParticlesPacket.send(target, packet);
		}
	}

	// last emitter sent by the server, read by the gametests
	@Nullable
	private static volatile TrHamonParticlesPacket lastSparkEmitter;

	@Nullable
	public static TrHamonParticlesPacket takeLastSparkEmitter() {
		TrHamonParticlesPacket packet = lastSparkEmitter;
		lastSparkEmitter = null;
		return packet;
	}

	public static boolean hamonHurtThroughInvul(LivingEntity target, LivingEntity user, float baseDamage) {
		return hamonHurt(target, user, baseDamage);
	}

	public static void sendHamonParticles(LivingEntity target, ParticleOptions particles, int count) {
		if (count <= 0 || !(target.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		serverLevel.sendParticles(particles,
				target.getX(), target.getY(0.5D), target.getZ(), count,
				target.getBbWidth() * 0.25D, target.getBbHeight() * 0.25D, target.getBbWidth() * 0.25D, 0.05D);
	}

	/** The user's aim, on its own client the aim it sends ({@link LivingComponentAction#getAimTarget}). */
	public static ActionTarget getAimTarget(LivingEntity user, Level level) {
		return HamonTargetRedirects.aim(user, LivingComponentAction.getAimTarget(user));
	}

	/** {@link #getAimTarget} for a technique whose range follows the user's size ({@link StandPrecisionRay#powerPickBySize}). */
	public static ActionTarget getAimTargetBySize(LivingEntity user) {
		return HamonTargetRedirects.aim(user, StandPrecisionRay.powerPickBySize(user));
	}

	/**
	 * 1.16 made a player's own blow on what his crosshair picked, within his reach. A conductor
	 * ({@link HamonTargetRedirects}) carries the Hamon to a farther target, not the fist or weapon.
	 */
	public static boolean reachesWithOwnBlow(LivingEntity attacker, Entity target) {
		return !(attacker instanceof Player player) || player.canInteractWithEntity(target, 1.0D);
	}

	public static void doMeleeAttack(LivingEntity attacker, LivingEntity target) {
		if (attacker instanceof Player player) {
			player.attack(target);
		}
		else if (!attacker.level().isClientSide()) {
			attacker.doHurtTarget(target);
		}
	}

	// 1.16 Action.withUserPunch: with the technique, the player's client also made its own vanilla attack on the
	// crosshair entity (InputHandler.mcPlayerAttack), which the server took within vanilla reach. A mob user never did.
	public static void doUserPunch(LivingEntity user, Entity target) {
		if (user instanceof Player player && !player.level().isClientSide() && target != player
				&& player.canInteractWithEntity(target, 1.0D)) {
			player.attack(target);
		}
	}

	public static float hamonDamageAmount(LivingEntity target, float baseDamage) {
		if (hasSatiporojaScarf(target)) {
			if (PlayerPower.getPowerData(target, ModPlayerPowers.HAMON).isPresent()) {
				return 0.0F;
			}
			baseDamage *= 0.25F;
		}
		return baseDamage * hamonDamageMultiplier(target);
	}

	private static boolean hasSatiporojaScarf(LivingEntity target) {
		return target.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SATIPOROJA_SCARF.get());
	}

	public static boolean isItemWeapon(ItemStack stack) {
		if (stack.isEmpty() || stack.getItem() instanceof GlovesItem) {
			return false;
		}
		if (stack.getItem() instanceof TieredItem) {
			return true;
		}
		return stack.getAttributeModifiers().modifiers().stream().anyMatch(entry ->
				entry.attribute().is(Attributes.ATTACK_DAMAGE)
				&& entry.slot().test(EquipmentSlot.MAINHAND)
				&& entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE
				&& entry.modifier().amount() > 0.0D);
	}
}
