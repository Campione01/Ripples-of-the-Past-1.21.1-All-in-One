package rotp.core.api.creature;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.core.JojoModConfig;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.Humanoids;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.LifeformBudgetConfig;
import rotp.core.init.ModEntityAttributes;
import rotp.core.modcompat.MobStandWeightCompat;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class LifeformCopies {
	private static final ResourceLocation GE = JojoMod.resLoc("gold_experience");
	private static final ResourceLocation COPY = JojoMod.resLoc("lifeform_copy");
	private static final String COPY_BOSS = "jojo_ripples:ge_lifeform_copy_boss";
	private static final Map<ResourceLocation, Function<StandPower, Profile>> PROFILES = new ConcurrentHashMap<>();
	private static final ThreadLocal<LivingEntity> INTERNAL = new ThreadLocal<>();
	@Nullable private static volatile ToDoubleFunction<StandType> mobStandWeights;
	private static final List<Holder<Attribute>> STAND_STATS = List.of(ModEntityAttributes.STAND_STRENGTH,
			ModEntityAttributes.STAND_SPEED, ModEntityAttributes.STAND_DURABILITY, ModEntityAttributes.STAND_PRECISION);

	private LifeformCopies() {}

	public record Profile(boolean requiem, int libraryCap, double baseSeconds, double health, double attack,
			double standStats, double bossHealth, double bossAttack, double bossTimeFactor) {
		public Profile {
			if (libraryCap < 1 || libraryCap > LifeformGenes.MAX_GENES || !(baseSeconds > 0)
					|| !(health > 0 && health <= 1) || !(attack >= 0 && attack <= 1) || !(standStats > 0 && standStats <= 1)
					|| !(bossHealth > 0 && bossHealth <= 1) || !(bossAttack >= 0 && bossAttack <= 1)
					|| !(bossTimeFactor > 0 && bossTimeFactor <= 1) || !Double.isFinite(baseSeconds)) {
				throw new IllegalArgumentException("Invalid lifeform gene profile");
			}
		}
	}

	public record Weakening(double health, double attack, double standStats, boolean weakened) {}
	public record Plan(EntitySubtype<?> kind, LifeformGene gene, int points, int ticks, boolean boss, boolean humanoid, Weakening weakening) {}

	public static void registerProfile(ResourceLocation standId, Function<StandPower, Profile> profile) {
		PROFILES.put(Objects.requireNonNull(standId), Objects.requireNonNull(profile));
	}

	public static void forgetProfile(ResourceLocation standId) {
		PROFILES.remove(standId);
	}

	public static void registerMobStandWeights(@Nullable ToDoubleFunction<StandType> weights) {
		mobStandWeights = weights;
	}

	public static boolean isCopy(@Nullable Entity entity) {
		return entity != null && entity.getPersistentData().getBoolean(GECreatedLifeformEffect.GENE_COPY_TAG);
	}

	public static boolean isBossCopy(@Nullable Entity entity) {
		return isCopy(entity) && entity.getPersistentData().getBoolean(COPY_BOSS);
	}

	public static Profile profile(@Nullable StandPower power) {
		if (power != null && power.hasPower()) {
			var factory = PROFILES.get(power.getPowerType().getId());
			if (factory != null) return factory.apply(power);
		}
		return new Profile(false, StandSpecials.GE_GENE_LIBRARY.getInt(power), StandSpecials.GE_GENE_COPY_BASE_SECONDS.get(power),
				StandSpecials.GE_GENE_COPY_HEALTH.get(power), StandSpecials.GE_GENE_COPY_ATTACK.get(power),
				StandSpecials.GE_GENE_COPY_STAND_STATS.get(power), 0.25, 0.5, 0.5);
	}

	@Nullable
	public static String availabilityRefusal(@Nullable StandPower power) {
		if (power == null || !power.hasPower()) return "ge_gene_unavailable";
		ResourceLocation id = power.getPowerType().getId();
		if (!GE.equals(id) && !PROFILES.containsKey(id)) return "ge_gene_unavailable";
		return profile(power).requiem() || power.getResolveLevel() >= power.getMaxResolveLevel() ? null : "ge_gene_needs_resolve";
	}

	public static boolean enabled(@Nullable StandPower power) { return availabilityRefusal(power) == null; }

	public static Weakening weakening(StandPower power) {
		return weakening(profile(power), false);
	}

	private static Weakening weakening(Profile profile, boolean boss) {
		if (boss) return new Weakening(profile.bossHealth(), profile.bossAttack(), 1.0, true);
		return profile.requiem() ? new Weakening(1, 1, 1, false)
				: new Weakening(profile.health(), profile.attack(), profile.standStats(), true);
	}

	public static Optional<Plan> plan(StandPower power, LifeformGene gene) {
		if (!(power.getUser().level() instanceof ServerLevel level)) return Optional.empty();
		return GoldExperienceLifeforms.subtypeFromId(gene.subtypeId()).map(kind -> {
			boolean boss = BossLikeEntities.is(kind.vanillaType);
			int points = boss ? LifeformTier.of(power).pointCap() : LifeformPoints.copyPoints(LifeformPoints.of(kind, level), gene.standId() != null);
			Profile profile = profile(power);
			return new Plan(kind, gene, points, lifetimeTicks(power, gene, profile, boss, points), boss,
					Humanoids.signal(kind, level).humanoid(), weakening(profile, boss));
		});
	}

	public static int timeLimit(StandPower power, LifeformGene gene) {
		return plan(power, gene).map(Plan::ticks).orElse(0);
	}

	private static int lifetimeTicks(StandPower power, LifeformGene gene, Profile profile, boolean boss, int points) {
		double spirit = Math.max(0, power.getMaxStamina()) / 1000.0;
		double creatureFactor = Mth.clamp(Math.sqrt(4.0 / (boss ? LifeformPoints.MAX_POINTS : points)), 0.3, 1.5);
		StandType stand = gene.standId() == null || boss ? null : StandType.fromId(gene.standId());
		double standFactor = stand == null ? 1.0 : Mth.clamp(Math.sqrt(standWeight(stand) / 10.0), 0.35, 1.0);
		double seconds = profile.baseSeconds() * spirit * creatureFactor * standFactor * (boss ? profile.bossTimeFactor() : 1.0);
		return 20 * (int) Math.round(Mth.clamp(seconds, 10, 300));
	}

	private static double standWeight(StandType stand) {
		ToDoubleFunction<StandType> weights = mobStandWeights;
		double weight = weights == null ? MobStandWeightCompat.weight(stand) : weights.applyAsDouble(stand);
		return Double.isFinite(weight) ? Math.max(0, weight) : 0;
	}

	static boolean refusesUndead(EntityType<?> type, boolean boss, boolean hasStand) {
		return type.is(EntityTypeTags.UNDEAD) && (boss ? hasStand : !LifeformBudgetConfig.get().allowsUndead());
	}

	public static boolean allowsUndeadGene(LifeformGene gene) {
		return GoldExperienceLifeforms.subtypeFromId(gene.subtypeId())
				.map(kind -> !refusesUndead(kind.vanillaType, BossLikeEntities.is(kind.vanillaType), gene.standId() != null))
				.orElse(true);
	}

	public static boolean isGeneHiddenByUndeadSetting(LifeformGene gene) {
		return !LifeformBudgetConfig.get().allowsUndead()
				&& GoldExperienceLifeforms.subtypeFromId(gene.subtypeId())
						.map(kind -> kind.vanillaType.is(EntityTypeTags.UNDEAD) && !BossLikeEntities.is(kind.vanillaType))
						.orElse(false);
	}

	public static ConditionCheck creationCondition(StandPower power, Plan plan) {
		String unavailable = availabilityRefusal(power);
		if (unavailable != null) return ConditionCheck.createNegative(unavailable);
		if (!(power.getUser().level() instanceof ServerLevel level)) return ConditionCheck.NEGATIVE;
		var type = plan.kind().vanillaType;
		var rule = LifeformKindRules.ruleFor(type);
		var signs = LifeClassifier.signs(type, level);
		var excluded = JojoModConfig.getCommonConfigInstance(false).goldExperienceLifeformExceptions.get();
		boolean refusedUndead = refusesUndead(type, plan.boss(), plan.gene().standId() != null);
		if (!type.canSummon() || refusedUndead || signs.verdict() != LifeClassifier.Verdict.LIFE
				|| signs.decisiveRow().equals("SCARY_PENDING") || rule != null && !rule.listable(plan.kind())
				|| excluded.contains("-" + net.minecraft.world.entity.EntityType.getKey(type))) {
			return ConditionCheck.createNegative("ge_gene_target");
		}
		if (plan.boss() && !profile(power).requiem()) return ConditionCheck.createNegative("ge_gene_boss");
		if (plan.humanoid() && !LifeformTier.of(power).createsHumanoids()) return GoldExperienceLifeforms.humanoidRefusal(plan.gene().name());
		LifeformBudgets.Refusal refusal = plan.boss() ? LifeformBudgets.bossRefusal(power) : LifeformBudgets.refusal(power, plan.points());
		if (refusal != null) return ConditionCheck.createNegative(refusal.message(plan.gene().name()));
		return ConditionCheck.POSITIVE;
	}

	/** Called for the new, unspawned copy after vanilla birth setup. */
	public static boolean apply(Mob mob, Plan plan) {
		LifeformGenes.applyAppearance(mob, plan.gene());
		mob.getPersistentData().putBoolean(GECreatedLifeformEffect.GENE_COPY_TAG, true);
		mob.getPersistentData().putBoolean(COPY_BOSS, plan.boss());
		if (mob instanceof EnderDragon dragon) dragon.setDragonFight(null);
		mob.setCanPickUpLoot(false);
		PowerClass.PLAYER_POWER.getOptional(mob).ifPresent(power -> power.setPowerType(null));
		ResourceLocation standId = plan.boss() ? null : plan.gene().standId();
		if (!giveStand(mob, standId, plan.weakening().weakened() ? 0 : plan.gene().standResolveLevel())) return false;
		modify(mob, Attributes.MAX_HEALTH, plan.weakening().health());
		modify(mob, Attributes.ATTACK_DAMAGE, plan.weakening().attack());
		STAND_STATS.forEach(attribute -> modify(mob, attribute, plan.weakening().standStats()));
		mob.setHealth(mob.getMaxHealth());
		return true;
	}

	private static boolean giveStand(Mob mob, @Nullable ResourceLocation standId, int resolveLevel) {
		LivingEntity previous = INTERNAL.get();
		INTERNAL.set(mob);
		try {
			StandPower power = PowerClass.STAND.attachGet(mob);
			var context = new StandPowerTransitions.TransitionContext(COPY, mob);
			if (power.hasPower() && !StandPowerTransitions.clear(power, context).applied()) return false;
			if (standId == null) return true;
			StandType stand = StandType.fromId(standId);
			if (stand == null || !StandUniquenessApi.canMobGain(mob.getServer(), standId, StandUniquenessApi.MobStandSource.LIFEFORM_COPY)
					|| !StandPowerTransitions.insert(power, new StandInstance(stand), context).applied()) return false;
			power.setResolveLevel(Math.min(resolveLevel, power.getMaxResolveLevel()));
			return true;
		}
		finally {
			if (previous == null) INTERNAL.remove();
			else INTERNAL.set(previous);
		}
	}

	public static void clearStand(Mob mob) {
		if (isCopy(mob)) giveStand(mob, null, 0);
	}

	private static void modify(Mob mob, Holder<Attribute> attribute, double factor) {
		var value = mob.getAttribute(attribute);
		if (value != null && factor != 1.0) {
			value.addPermanentModifier(new AttributeModifier(COPY, factor - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	@SubscribeEvent
	public static void registerVetoes(FMLCommonSetupEvent event) {
		StandPowerTransitions.registerVeto(COPY, query -> isCopy(query.target()) && INTERNAL.get() != query.target());
		StandPowerTransitions.registerMutationVeto(COPY, query -> isCopy(query.target()) && INTERNAL.get() != query.target());
	}
}
