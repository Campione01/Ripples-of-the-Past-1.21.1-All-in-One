package rotp.core.gametest;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

import rotp.core.api.stand.StandVirusMobGiver;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.api.stand.StandVirusMobGivers;
import rotp.core.core.JojoMod;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectsClass;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standarrow.StandArrowEntity;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusEffect;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(StandVirusBossGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class StandVirusBossGameTests {
	static final String NAMESPACE = "rotp_backend_config";
	private static final Map<LivingEntity, GiverTrial> TRIALS = new IdentityHashMap<>();

	static {
		StandVirusMobGivers.register(JojoMod.resLoc("boss_virus_gametest_giver"), new StandVirusMobGiver() {
			@Override
			public boolean matches(LivingEntity target) {
				return TRIALS.containsKey(target);
			}

			@Override
			public float survivalChance(StandVirusMobGiverContext context) {
				GiverTrial trial = TRIALS.get(context.target());
				trial.rolls++;
				return trial.chance;
			}

			@Override
			public boolean giveStand(StandVirusMobGiverContext context) {
				TRIALS.get(context.target()).grantAttempts++;
				return false;
			}

			@Override
			public float stopHealth(StandVirusMobGiverContext context) {
				return TRIALS.get(context.target()).stopHealth;
			}

			@Override
			public float extraDamage(StandVirusMobGiverContext context) {
				return TRIALS.get(context.target()).extraDamage;
			}
		});
	}

	private StandVirusBossGameTests() {}

	@GameTest(template = "empty", templateNamespace = NAMESPACE)
	public static void bossVirusCapsBaseDamage(GameTestHelper helper) {
		LivingEntity boss = create(helper, EntityType.ELDER_GUARDIAN, 8.0F);
		try {
			GiverTrial trial = infectFromArrow(helper, boss, 0.0F, -1.0F, 0.0F);
			tickVirus(boss, 10);
			helper.assertTrue(boss.getHealth() == 1.0F, "Base virus damage must leave the boss at one health");
			helper.assertTrue(trial.rolls == 0 && boss.hasEffect(ModStatusEffects.STAND_VIRUS),
					"The base damage tick must leave the boss infected until the next resolution tick");
		}
		finally {
			discard(boss);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE)
	public static void bossVirusCapsExtraDamageAndResolvesOnce(GameTestHelper helper) {
		LivingEntity boss = create(helper, EntityType.ELDER_GUARDIAN, 10.0F);
		try {
			GiverTrial trial = infectFromArrow(helper, boss, 1.0F, -1.0F, 32.0F);
			tickVirus(boss, 10);
			helper.assertTrue(boss.getHealth() == 1.0F, "Extra virus damage must leave the boss at one health");
			helper.assertTrue(trial.rolls == 0 && boss.hasEffect(ModStatusEffects.STAND_VIRUS),
					"Extra damage must leave the roll for the next resolution tick");
			tickVirus(boss, 10);
			helper.assertTrue(boss.getHealth() == 1.0F && !boss.hasEffect(ModStatusEffects.STAND_VIRUS),
					"The failed grant on the next tick must clear the virus and spare the boss");
			helper.assertTrue(trial.rolls == 1 && trial.grantAttempts == 1,
					"The virus and its removal must make exactly one awakening attempt");
		}
		finally {
			discard(boss);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE)
	public static void bossVirusSkipsTheFailedRollPayment(GameTestHelper helper) {
		LivingEntity boss = create(helper, EntityType.ELDER_GUARDIAN, 20.0F);
		LivingEntity cow = create(helper, EntityType.COW, 10.0F);
		try {
			GiverTrial bossTrial = infectFromArrow(helper, boss, 0.0F, 15.0F, 0.0F);
			GiverTrial cowTrial = infectFromArrow(helper, cow, 0.0F, 15.0F, 0.0F);
			tickVirus(boss, 10);
			tickVirus(cow, 10);
			helper.assertTrue(boss.getHealth() == 12.5F,
					"A boss must take the regular virus tick and skip the failed-roll payment");
			helper.assertTrue(!cow.isAlive(), "A failed virus roll must still kill an ordinary mob at low health");
			helper.assertTrue(!boss.hasEffect(ModStatusEffects.STAND_VIRUS) && bossTrial.rolls == 1 && cowTrial.rolls == 1,
					"The stop-health threshold must still resolve the virus exactly once for each target");
		}
		finally {
			discard(boss);
			discard(cow);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE)
	public static void coreVirusSpareBossesOnTickAndRemoval(GameTestHelper helper) {
		LivingEntity tickingBoss = create(helper, EntityType.ELDER_GUARDIAN, 5.0F);
		LivingEntity removedBoss = create(helper, EntityType.ELDER_GUARDIAN, 5.0F);
		try {
			helper.assertTrue(tickingBoss.addEffect(new MobEffectInstance(ModStatusEffects.STAND_VIRUS, 60, 3)),
					"Could not apply the core virus for the ticking case");
			helper.assertTrue(removedBoss.addEffect(new MobEffectInstance(ModStatusEffects.STAND_VIRUS, 60, 3)),
					"Could not apply the core virus for the removal case");
			StandVirusEffect.getActualVirusEffect(removedBoss, false).withArrowContext(
					ModStands.STAR_PLATINUM.get(), new ItemStack(ModItems.STAND_ARROW.get()), null, null, 3);
			// The first draw for this seed fails the ordinary plain-Arrow 55% survival roll.
			removedBoss.getRandom().setSeed(14564);
			removedBoss.removeEffect(ModStatusEffects.STAND_VIRUS);
			tickVirus(removedBoss, 1);
			tickVirus(tickingBoss, 10);
			helper.assertTrue(tickingBoss.getHealth() == 5.0F && !tickingBoss.hasEffect(ModStatusEffects.STAND_VIRUS),
					"A lethal core virus tick must clear the infection and spare the boss");
			helper.assertTrue(removedBoss.getHealth() == 5.0F,
					"Removing a core virus must spare the boss when the awakening roll fails");
		}
		finally {
			discard(tickingBoss);
			discard(removedBoss);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE)
	public static void bossCanStillDieFromArrowImpact(GameTestHelper helper) {
		LivingEntity boss = create(helper, EntityType.ELDER_GUARDIAN, 1.0F);
		TestArrow arrow = new TestArrow(helper.getLevel(), helper.absoluteVec(new Vec3(0.5, 2.5, 1.5)));
		try {
			TRIALS.put(boss, new GiverTrial(0.0F, -1.0F, 0.0F));
			arrow.hit(boss);
			helper.assertTrue(!boss.isAlive(), "Virus protection must leave the Arrow impact lethal");
		}
		finally {
			arrow.discard();
			discard(boss);
		}
		helper.succeed();
	}

	private static LivingEntity create(GameTestHelper helper, EntityType<? extends LivingEntity> type, float health) {
		LivingEntity target = type.create(helper.getLevel());
		helper.assertTrue(target != null, "Could not create " + type);
		target.moveTo(helper.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
		target.setHealth(health);
		return target;
	}

	private static GiverTrial infectFromArrow(GameTestHelper helper, LivingEntity target,
			float chance, float stopHealth, float extraDamage) {
		GiverTrial trial = new GiverTrial(chance, stopHealth, extraDamage);
		TRIALS.put(target, trial);
		helper.assertTrue(StandArrowItem.onPiercedByArrow(target, new ItemStack(ModItems.STAND_ARROW.get()),
				helper.getLevel(), Optional.empty()), "The Arrow must infect the test target");
		return trial;
	}

	private static void tickVirus(LivingEntity target, int ticks) {
		var effects = EntityCustomEffectsClass.getCustomEffects(target, false);
		for (int i = 0; i < ticks; i++) {
			effects.tick();
		}
	}

	private static void discard(LivingEntity target) {
		TRIALS.remove(target);
		target.discard();
	}

	private static final class GiverTrial {
		private final float chance;
		private final float stopHealth;
		private final float extraDamage;
		private int rolls;
		private int grantAttempts;

		private GiverTrial(float chance, float stopHealth, float extraDamage) {
			this.chance = chance;
			this.stopHealth = stopHealth;
			this.extraDamage = extraDamage;
		}
	}

	private static final class TestArrow extends StandArrowEntity {
		private TestArrow(Level level, Vec3 pos) {
			super(level, pos.x, pos.y, pos.z, new ItemStack(ModItems.STAND_ARROW.get()), null);
			setBaseDamage(2.0);
			setCritArrow(false);
			setDeltaMovement(4.0, 0.0, 0.0);
		}

		private void hit(LivingEntity target) {
			onHitEntity(new EntityHitResult(target));
		}
	}
}
