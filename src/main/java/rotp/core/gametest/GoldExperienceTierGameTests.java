package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.LifeformReflection;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Stance;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A Stand that gives life keeps its lifeforms by its tier (LifeformTier; the owner: Requiem is better in kind and in
 * numbers): how many count, how far they go, what they cost, how strong they are born, how far they defend, how strong
 * their venom and frenzy are; its own way of turning hits back (LifeformReflection's reflector); a profile's Recall that
 * brings far creatures at once. Requiem is an add-on: a core Stand stands in for it, registered the way Requiem
 * registers, in a batch of its own.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceTierGameTests {
	private static final String BATCH = "jojo_ripples_ge_tier";
	// one Stand for each test: the tests of a batch run at once, and each registers and forgets its own
	private static final ResourceLocation STAND_IN = JojoMod.resLoc("magicians_red");
	private static final ResourceLocation DEFENDING_STAND_IN = JojoMod.resLoc("hierophant_green");
	private static final ResourceLocation REFLECTING_STAND_IN = JojoMod.resLoc("crazy_diamond");
	private static final LifeformTier TIER = new LifeformTier(2, 6.0D, 0.5F, 0.5F, 1.5F, 20.0D, 1, 1.5F, 3.0F);
	// no leash: its lifeform defends from afar
	private static final LifeformTier DEFENDING_TIER = new LifeformTier(16, LifeformTier.NO_LEASH, 1.0F, 1.0F, 1.0F, 20.0D, 0,
			1.0F, 1.0F);

	private GoldExperienceTierGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLifeformTierSetsHowManyCountHowFarTheyGoAndWhatTheyCost(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 187);
		helper.assertTrue(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_LIFEFORM_TIERS_V1),
				"CREATURE: the core does not tell add-ons it has lifeform tiers");
		CreatureScene.TestPlayer owner = scene.player("TierOwner", scene.at(0, 0));
		StandPower power = scene.stand(owner, STAND_IN, false);
		power.setResolveLevel(0);
		Cow probe = scene.mob(EntityType.COW, scene.at(2, 2), false);
		// without a tier of its own, a Stand's lifeforms are kept as Gold Experience's
		float geStamina = GoldExperienceCreateLifeformAbility.getStaminaCostTicking(power, probe);
		int geTicks = GoldExperienceCreateLifeformAbility.getTicksToCreate(owner, power, probe);
		int geFollow = GoldExperienceOrders.maxTicks(CoreOrders.FOLLOW.getId(), power);
		helper.assertTrue(LifeformTier.of(power).pointCap() == 4,
				"Unregistered Stand did not inherit the GE starting budget");
		LifeformTier.register(STAND_IN, standPower -> TIER);
		scene.onClose(() -> LifeformTier.forget(STAND_IN));
		float stamina = GoldExperienceCreateLifeformAbility.getStaminaCostTicking(power, probe);
		int ticks = GoldExperienceCreateLifeformAbility.getTicksToCreate(owner, power, probe);
		int follow = GoldExperienceOrders.maxTicks(CoreOrders.FOLLOW.getId(), power);
		helper.assertTrue(geFollow > 0 && follow == geFollow * 3,
				"CREATURE: a tier's automatic and birth orders do not last as long as it says: " + follow + " of " + geFollow);
		helper.assertTrue(LifeformTier.of(power).pointCap() == 2 && stamina == geStamina * 0.5F
				&& Math.abs(ticks - geTicks * 0.5D) <= 1.0D,
				"CREATURE: a tier's numbers were not used: max " + LifeformTier.of(power).pointCap()
						+ ", stamina " + stamina + " of " + geStamina + ", ticks " + ticks + " of " + geTicks);

		Cow near = scene.mob(EntityType.COW, scene.at(2, -1), false);
		Cow far = scene.mob(EntityType.COW, scene.at(9, 0), false);
		GECreatedLifeformEffect nearRecord = scene.lifeform(power, near);
		GECreatedLifeformEffect farRecord = scene.lifeform(power, far);
		nearRecord.setLifeformPoints("minecraft:cow", 1);
		farRecord.setLifeformPoints("minecraft:cow", 1);
		helper.assertTrue(LifeformBudgets.refusal(power, 1) != null, "A full two-point budget accepted another point");
		helper.assertTrue(CreatureBonds.bondOf(near) != null && CreatureBonds.bondOf(near).defenceRadius() == TIER.defenceRadius(),
				"CREATURE: a lifeform's bond does not defend as far as its creator's tier: " + CreatureBonds.bondOf(near));
		// its creator's next tick: one past the tier's leash turns back
		power.userStandEffects.tick();
		helper.assertTrue(farRecord.isStopped() && !nearRecord.isStopped(),
				"CREATURE: the tier's leash of " + TIER.leash() + " blocks was not kept: far stopped " + farRecord.isStopped()
						+ ", near stopped " + nearRecord.isStopped());

		Pig born = scene.mob(EntityType.PIG, scene.at(-2, 2), false);
		float kindHealth = born.getMaxHealth();
		scene.lifeformBorn(power, born, null, null, List.of());
		helper.assertTrue(born.getMaxHealth() == kindHealth * 1.5F && born.getHealth() == born.getMaxHealth(),
				"CREATURE: a lifeform was not born with its creator's tier's life: " + born.getHealth() + "/"
						+ born.getMaxHealth() + " of a kind's " + kindHealth);

		Wolf wolf = scene.mob(EntityType.WOLF, scene.at(-3, -2), false);
		// a living, not undead, being: poison takes on it
		Pig bitten = scene.mob(EntityType.PIG, scene.at(-5, -2), false);
		scene.lifeform(power, wolf);
		CreatureOrders.impose(wolf, GoldExperienceOrders.VENOM.get(), OrderParam.NONE, owner.getUUID(),
				GoldExperienceOrders.PROFILE, 200, true, false);
		bitten.hurt(scene.mobAttack(wolf), 1.0F);
		MobEffectInstance poison = bitten.getEffect(MobEffects.POISON);
		helper.assertTrue(poison != null && poison.getAmplifier() == 1 && poison.getDuration() == 120,
				"CREATURE: a tier's venom is not stronger and longer: " + poison);
		CreatureOrders.impose(wolf, GoldExperienceOrders.FRENZY.get(), OrderParam.NONE, owner.getUUID(),
				GoldExperienceOrders.PROFILE, 200, false, false);
		MobEffectInstance strength = wolf.getEffect(MobEffects.DAMAGE_BOOST);
		helper.assertTrue(strength != null && strength.getAmplifier() == 1,
				"CREATURE: a tier's frenzy is not stronger: " + strength);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aTiersLifeformDefendsItsCreatorAsFarAsItsTierSays(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 188);
		CreatureScene.TestPlayer owner = scene.player("WideOwner", scene.at(-8, 0));
		CreatureScene.TestPlayer geOwner = scene.player("NarrowOwner", scene.at(-8, 8));
		StandPower power = scene.stand(owner, DEFENDING_STAND_IN, false);
		StandPower ge = scene.goldExperience(geOwner, false);
		LifeformTier.register(DEFENDING_STAND_IN, standPower -> DEFENDING_TIER);
		scene.onClose(() -> LifeformTier.forget(DEFENDING_STAND_IN));
		// 16 blocks from a monster that has its creator in sight: past Gold Experience's 12, within the tier's 20
		Wolf wide = scene.mob(EntityType.WOLF, scene.at(8, 0), true);
		Wolf narrow = scene.mob(EntityType.WOLF, scene.at(8, 8), true);
		wide.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		narrow.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(-8, 2), false);
		Zombie geZombie = scene.mob(EntityType.ZOMBIE, scene.at(-8, 10), false);
		zombie.setTarget(owner);
		geZombie.setTarget(geOwner);
		helper.assertTrue(owner.hurt(scene.mobAttack(zombie), 1.0F) && geOwner.hurt(scene.mobAttack(geZombie), 1.0F),
				"CREATURE premise: the owners were not hurt");
		scene.lifeform(power, wide);
		scene.lifeform(ge, narrow);
		List<Mob> defenders = new ArrayList<>(List.of(wide, narrow));
		// under the test profile, which takes both owners and their lifeforms
		for (Mob defender : defenders) {
			scene.imposed(defender, CoreOrders.STANCE.get(), OrderParam.mode(Stance.DEFENSIVE.id()),
					defender == wide ? owner : geOwner, 1200);
		}
		helper.runAfterDelay(60, () -> {
			double wideDistance = wide.distanceTo(zombie);
			double narrowDistance = narrow.distanceTo(geZombie);
			helper.assertTrue(wideDistance > 12 && wideDistance < 20 && narrowDistance > 12 && narrowDistance < 20,
					"CREATURE premise: expected both threats between 12 and 20 blocks: " + wideDistance + ", " + narrowDistance);
			helper.assertTrue(wide.getTarget() == zombie,
					"CREATURE: a tier's lifeform did not defend its creator within its tier's radius: " + wide.getTarget()
							+ ", bond " + CreatureBonds.bondOf(wide) + ", stance " + CreatureBonds.stanceOf(wide) + ", class "
							+ (CreatureBonds.bondOf(wide) != null ? CreatureBonds.threatClass(CreatureBonds.bondOf(wide), wide, zombie) : -9)
							+ ", distance " + wide.distanceTo(zombie));
			helper.assertTrue(narrow.getTarget() != geZombie,
					"CREATURE: a Gold Experience lifeform defended its creator past its 12 blocks");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aStandTurnsHitsBackItsOwnWayAndRecallBringsFarCreaturesAtOnce(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 189);
		CreatureScene.TestPlayer owner = scene.player("ReflectorOwner", scene.at(0, 0));
		StandPower power = scene.stand(owner, REFLECTING_STAND_IN, false);
		List<Float> reflected = new ArrayList<>();
		LifeformReflection.registerReflector(REFLECTING_STAND_IN, (creator, lifeform, attacker, source, amount) -> {
			reflected.add(amount);
			return attacker.hurt(attacker.level().damageSources().magic(), amount * 2.0F);
		});
		scene.onClose(() -> LifeformReflection.forget(REFLECTING_STAND_IN));
		Spider counting = scene.mob(EntityType.SPIDER, scene.at(3, 1), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 4), false);
		scene.lifeform(power, counting);
		float countingHealth = counting.getHealth();
		float zombieHealth = zombie.getHealth();
		counting.hurt(scene.mobAttack(zombie), 2.0F);
		helper.assertTrue(counting.getHealth() == countingHealth && reflected.equals(List.of(2.0F))
				&& zombie.getHealth() == zombieHealth - 4.0F,
				"CREATURE: a Stand's reflector did not turn the hit back its way: " + reflected + ", zombie "
						+ zombie.getHealth() + " of " + zombieHealth);
		LifeformReflection.forget(REFLECTING_STAND_IN);
		counting.invulnerableTime = 0;
		zombie.invulnerableTime = 0;
		float before = zombie.getHealth();
		counting.hurt(scene.mobAttack(zombie), 2.0F);
		// the hit itself, through the zombie's armour
		helper.assertTrue(reflected.size() == 1 && zombie.getHealth() < before && zombie.getHealth() > before - 2.0F - 1.0E-4F,
				"CREATURE: without a reflector the hit itself was not turned back: zombie " + zombie.getHealth() + " of " + before);

		// the unlimited profile brings a creature past its Recall distance to its issuer's side at once
		Wolf farOff = scene.tamed(EntityType.WOLF, owner, scene.at(0, CreatureScene.RECALL_TELEPORT + 4), false);
		Wolf close = scene.tamed(EntityType.WOLF, owner, scene.at(0, CreatureScene.RECALL_TELEPORT - 4), false);
		for (Wolf wolf : List.of(farOff, close)) {
			wolf.removeTag(CreatureScene.TEST_TAG);
			wolf.addTag(CreatureScene.UNLIMITED_TAG);
			CreatureBonds.invalidate(wolf);
		}
		double closeBefore = close.distanceTo(owner);
		helper.assertTrue(CreatureOrders.issue(owner, List.of(farOff, close), CoreOrders.RECALL.get(), OrderParam.NONE).isOrdered(),
				"CREATURE premise: the unlimited profile's Recall was refused");
		helper.assertTrue(farOff.distanceTo(owner) < 1.5D && Math.abs(close.distanceTo(owner) - closeBefore) < 0.5D
				&& CreatureOrders.has(close, CoreOrders.GO_TO.getId()),
				"CREATURE: Recall did not bring the far creature at once and let the near one walk: far "
						+ farOff.distanceTo(owner) + ", near " + close.distanceTo(owner));
		helper.succeed();
	}
}
