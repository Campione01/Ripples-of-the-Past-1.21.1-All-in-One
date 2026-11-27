package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers.HamonAttackProperties;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.HamonSpreadEffect;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HamonWeaknessGameTests {
	private static final float BASE_DAMAGE = 6.0F;
	private static final float EPSILON = 1.0E-4F;
	private static final String SPREAD_DAMAGE = "jojo_ripples.hamon_spread_damage";
	private static final String SPREAD_TICK = "jojo_ripples.hamon_spread_damage_tick";

	private HamonWeaknessGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void hamonHalfReducesDamageWithoutReducingSpread(GameTestHelper helper) {
		Player attacker = hamonAttacker(helper);
		LivingEntity unsuppressed = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		LivingEntity half = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 1);
		LivingEntity precomputed = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 3);
		ModConfigSpec.ConfigValue<Double> multiplier = damageMultiplier();
		double previous = multiplier.get();
		try {
			multiplier.set(1.0D);
			setHamonGrade(helper, half, CoreWeaknesses.HALF);
			setHamonGrade(helper, precomputed, CoreWeaknesses.HALF);
			assertHit(helper, attacker, unsuppressed, 6.0F,
					() -> HamonAbilityHelpers.hamonHurt(unsuppressed, attacker, BASE_DAMAGE));
			assertHit(helper, attacker, half, 3.0F,
					() -> HamonAbilityHelpers.hamonHurt(half, attacker, BASE_DAMAGE));
			assertSpread(helper, unsuppressed, 6.0F, 60, 0);
			assertSpread(helper, half, 6.0F, 60, 0);

			var source = HamonAbilityHelpers.hamonDamageSource(helper.getLevel(), attacker, attacker);
			var amount = HamonAbilityHelpers.hamonDamageAmount(precomputed, BASE_DAMAGE);
			assertHit(helper, attacker, precomputed, 3.0F, () -> HamonAbilityHelpers.hamonHurtWithAmount(
					precomputed, amount, source, HamonAttackProperties.NO_SOURCE_ENTITY_HAMON_MULTIPLIER));
			assertNoSpread(helper, precomputed, "The precomputed no-source-multiplier hit");
		}
		finally {
			multiplier.set(previous);
			attacker.discard();
			unsuppressed.discard();
			half.discard();
			precomputed.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void hamonFullUsesOrdinaryDamageAndRejectsDirectSpread(GameTestHelper helper) {
		Player attacker = hamonAttacker(helper);
		LivingEntity full = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		LivingEntity unsuppressed = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 1);
		LivingEntity ordinary = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 3);
		ModConfigSpec.ConfigValue<Double> multiplier = damageMultiplier();
		double previous = multiplier.get();
		try {
			multiplier.set(1.0D);
			setHamonGrade(helper, full, CoreWeaknesses.FULL);
			helper.assertFalse(EntityWeaknesses.setSuppression(ordinary, CoreWeaknesses.HAMON, CoreWeaknesses.FULL),
					"An ordinary pig unexpectedly had a Hamon weakness to suppress");
			assertHit(helper, attacker, full, 1.2F, () -> HamonAbilityHelpers.hamonHurt(full, attacker, BASE_DAMAGE));
			assertHit(helper, attacker, ordinary, 1.2F, () -> HamonAbilityHelpers.hamonHurt(ordinary, attacker, BASE_DAMAGE));
			assertNoSpread(helper, full, "FULL after a landed Hamon hit");
			assertNoSpread(helper, ordinary, "Ordinary target after a landed Hamon hit");

			HamonSpreadEffect.giveEffectTo(full, 200, 3);
			assertNoSpread(helper, full, "FULL after direct giveEffectTo");
			helper.assertFalse(full.addEffect(new MobEffectInstance(ModStatusEffects.HAMON_SPREAD, 100, 1)),
					"FULL accepted a direct Hamon Spread instance");
			assertNoSpread(helper, full, "FULL after direct MobEffect application");

			HamonSpreadEffect.giveEffectTo(unsuppressed, 200, 3);
			var spread = unsuppressed.getEffect(ModStatusEffects.HAMON_SPREAD);
			var weakness = unsuppressed.getEffect(MobEffects.WEAKNESS);
			helper.assertTrue(spread != null && spread.getAmplifier() == 3 && spread.getDuration() == 200
						&& weakness != null && weakness.getAmplifier() == 3 && weakness.getDuration() == 200,
					"The unsuppressed direct application lost its native Spread and Weakness");
		}
		finally {
			multiplier.set(previous);
			attacker.discard();
			full.discard();
			unsuppressed.discard();
			ordinary.discard();
		}
		helper.succeed();
	}

	private static Player hamonAttacker(GameTestHelper helper) {
		Player attacker = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		PowerClass.PLAYER_POWER.attachGet(attacker).setPowerType(ModPlayerPowers.HAMON.get());
		var hamon = PlayerPower.getPowerData(attacker, ModPlayerPowers.HAMON).orElseThrow();
		var skill = ModHamonSkills.HAMON_SPREAD.get();
		hamon.learnSkill(skill);
		helper.assertTrue(hamon.isSkillLearned(skill) && hamon.getHamonDamageMultiplier() == 1.0F,
				"The mock Hamon user must know Spread and have the starting damage multiplier");
		return attacker;
	}

	private static ModConfigSpec.ConfigValue<Double> damageMultiplier() {
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Hamon settings", "hamonDamageMultiplier"));
	}

	private static void setHamonGrade(GameTestHelper helper, LivingEntity target, ResourceLocation grade) {
		helper.assertTrue(EntityWeaknesses.setSuppression(target, CoreWeaknesses.HAMON, grade)
					&& grade.equals(EntityWeaknesses.activeGrade(target, CoreWeaknesses.HAMON)),
				"Could not apply the requested Hamon suppression grade: " + grade);
	}

	private static void assertHit(GameTestHelper helper, Player attacker, LivingEntity target, float expected, BooleanSupplier hit) {
		List<Float> attempts = new ArrayList<>();
		Consumer<LivingIncomingDamageEvent> damage = event -> {
			if (event.getEntity() == target && event.getSource().is(ModDamageTypes.HAMON)
					&& event.getSource().getEntity() == attacker && event.getSource().getDirectEntity() == attacker) {
				attempts.add(event.getOriginalAmount());
			}
		};
		NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, damage);
		try {
			float before = target.getHealth();
			helper.assertTrue(hit.getAsBoolean(), "The Hamon hit was rejected");
			helper.assertTrue(attempts.size() == 1 && Math.abs(attempts.getFirst() - expected) < EPSILON
						&& Math.abs(before - target.getHealth() - expected) < EPSILON,
					"Expected Hamon damage " + expected + ", observed " + attempts + " and HP loss " + (before - target.getHealth()));
		}
		finally {
			NeoForge.EVENT_BUS.unregister(damage);
		}
	}

	private static void assertSpread(GameTestHelper helper, LivingEntity target, float charge, int duration, int amplifier) {
		var spread = target.getEffect(ModStatusEffects.HAMON_SPREAD);
		var weakness = target.getEffect(MobEffects.WEAKNESS);
		float observed = target.getPersistentData().getFloat(SPREAD_DAMAGE);
		helper.assertTrue(Math.abs(observed - charge) < EPSILON && spread != null && spread.getDuration() == duration
					&& spread.getAmplifier() == amplifier && weakness != null && weakness.getAmplifier() == amplifier
					&& weakness.getDuration() == duration,
				"Expected the original Hamon Spread charge " + charge + " and effects, observed " + observed + " and " + spread);
	}

	private static void assertNoSpread(GameTestHelper helper, LivingEntity target, String label) {
		helper.assertTrue(!target.hasEffect(ModStatusEffects.HAMON_SPREAD) && !target.hasEffect(MobEffects.WEAKNESS)
					&& !target.getPersistentData().contains(SPREAD_DAMAGE) && !target.getPersistentData().contains(SPREAD_TICK),
				label + " unexpectedly gained Hamon Spread, Weakness, or accumulated damage");
	}
}
