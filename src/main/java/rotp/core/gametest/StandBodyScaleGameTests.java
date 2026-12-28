package rotp.core.gametest;

import java.util.function.Consumer;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUserSize;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Check the Stand an action gets before the level sees it, then the same Stand as its user changes. */
@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class StandBodyScaleGameTests {
	private static final String CHILD_ACTIVE = "maidmarriage_child_active";
	private static final String GROWTH_STAGE = "maidmarriage_child_growth_stage";
	private static final Size ADULT = new Size(1, 1, false);

	private StandBodyScaleGameTests() {}

	@GameTest(template = "empty")
	public static void aBabyZombiesStandIsHalfSizeOnceAndGrowsUpWithIt(GameTestHelper helper) {
		Zombie user = EntityType.ZOMBIE.create(helper.getLevel());
		user.setBaby(true);
		withStand(helper, user, ModStands.STAR_PLATINUM.get(), "baby zombie", new Size(0.5, 0.35, true), stand -> {
			checkBody(helper, user, "baby zombie", 0.35);
			user.setBaby(false);
			stand.tick();
			checkStand(helper, stand, "grown zombie", ADULT);
			checkBody(helper, user, "grown zombie", 1);
		});
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void maidGrowthDataResizesTheSameStandUntilAdulthood(GameTestHelper helper) {
		Zombie user = EntityType.ZOMBIE.create(helper.getLevel());
		user.getPersistentData().putBoolean(CHILD_ACTIVE, true);
		user.getPersistentData().putString(GROWTH_STAGE, "INFANT");
		withStand(helper, user, ModStands.STAR_PLATINUM.get(), "infant", new Size(0.56, 0.25, true), stand -> {
			checkBody(helper, user, "infant", 0.25);
			checkStage(helper, stand, "JUVENILE", new Size(0.72, 0.40, true));
			checkStage(helper, stand, "MIDDLE", new Size(0.86, 0.65, true));
			checkStage(helper, stand, "CHILD", new Size(0.86, 0.65, true));
			checkStage(helper, stand, "ADULT", ADULT);
			checkStage(helper, stand, "INFANT", new Size(0.56, 0.25, true));
			user.getPersistentData().putBoolean(CHILD_ACTIVE, false);
			stand.tick();
			checkStand(helper, stand, "inactive child data", ADULT);
			checkBody(helper, user, "inactive child data", 1);
		});
		helper.succeed();
	}

	private static void checkStage(GameTestHelper helper, StandEntity stand, String stage, Size expected) {
		LivingEntity user = stand.getUser();
		user.getPersistentData().putString(GROWTH_STAGE, stage);
		stand.tick();
		checkStand(helper, stand, stage, expected);
		checkBody(helper, user, stage, expected.stat);
	}

	@GameTest(template = "empty")
	public static void innateSizeEnlargesAWardenAndGolemStandButLeavesAHorseAtNormalSize(GameTestHelper helper) {
		checkSpecies(helper, EntityType.HORSE, ADULT);
		double warden = speciesSize(EntityType.WARDEN);
		checkSpecies(helper, EntityType.WARDEN, new Size(warden, warden, false));
		double golem = speciesSize(EntityType.IRON_GOLEM);
		checkSpecies(helper, EntityType.IRON_GOLEM, new Size(golem, 2 - 0.4 * Math.exp((1.6 - golem) / 0.4), false));
		checkSpecies(helper, EntityType.CHICKEN, new Size(speciesSize(EntityType.CHICKEN), 1, false, 1));
		helper.succeed();
	}

	private static double speciesSize(EntityType<?> type) {
		EntityDimensions adult = type.getDimensions();
		return Math.sqrt((adult.width() / 0.6) * (adult.height() / 1.8));
	}

	private static void checkSpecies(GameTestHelper helper, EntityType<? extends Mob> species, Size expected) {
		Mob user = species.create(helper.getLevel());
		String name = EntityType.getKey(species).toString();
		withStand(helper, user, ModStands.STAR_PLATINUM.get(), name, expected, stand -> checkBody(helper, user, name, 1));
	}

	@GameTest(template = "empty")
	public static void crouchingChangesThePlayerHitboxAndKeepsTheStandAtStandingSize(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		withStand(helper, user, ModStands.STAR_PLATINUM.get(), "standing player", ADULT, stand -> {
			user.setPose(Pose.CROUCHING);
			near(helper, "crouching player height", user.getBbHeight(), 1.5);
			stand.tick();
			checkStand(helper, stand, "crouching player", ADULT);
			resize(user, 0.5);
			stand.tick();
			checkStand(helper, stand, "half-size crouching player", new Size(0.5, 0.5, false));
			user.setPose(Pose.STANDING);
			stand.tick();
			checkStand(helper, stand, "half-size standing player", new Size(0.5, 0.5, false));
		});
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void giantStandCapsItsHitboxAndStatsSeparatelyAndCanShrinkBack(GameTestHelper helper) {
		Zombie user = EntityType.ZOMBIE.create(helper.getLevel());
		withStand(helper, user, ModStands.STAR_PLATINUM.get(), "giant", new Size(16, 2, false), stand -> {
			// An action can prepare the Stand before the user grows and add it afterwards.
			checkStand(helper, stand, "before growth", ADULT);
			resize(user, 16);
		}, stand -> {
			checkBody(helper, user, "giant", 2);
			Vec3 offset = stand.position().subtract(user.position());
			double gap = Math.max(Math.abs(offset.x), Math.abs(offset.z)) - (user.getBbWidth() + stand.getBbWidth()) * 0.5;
			helper.assertTrue(gap + 1.0E-4 >= StandUserSize.giantClearance(), "Giant idle gap was " + gap);
			checkResize(helper, stand, 2, 2 - 0.4 / Math.E);
			checkResize(helper, stand, 1.6, 1.6);
			checkResize(helper, stand, 0.0625, 0.2);
			checkResize(helper, stand, 1, 1);
		});
		helper.succeed();
	}

	private static void checkResize(GameTestHelper helper, StandEntity stand, double scale, double expectedStat) {
		resize(stand.getUser(), scale);
		stand.tick();
		checkStand(helper, stand, "direct scale " + scale, new Size(scale, expectedStat, false));
		checkBody(helper, stand.getUser(), "direct scale " + scale, expectedStat);
	}

	private static void resize(LivingEntity user, double scale) {
		user.getAttribute(Attributes.SCALE).setBaseValue(scale);
		user.refreshDimensions();
	}

	@GameTest(template = "empty")
	public static void punchesUseBodySizeOnceForReachBlastAndDamage(GameTestHelper helper) {
		// Star Platinum reaches as far as the holder. The World's own range wins the same comparison.
		checkPunches(helper, ModStands.STAR_PLATINUM.get(), 5);
		checkPunches(helper, ModStands.THE_WORLD.get(), 10);
		helper.succeed();
	}

	private static void checkPunches(GameTestHelper helper, EntityStandType type, double baseReach) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		withStand(helper, user, type, type.getId().toString(), ADULT, stand -> {
			// Removing the size multiplier for the blast must preserve other live power modifiers.
			stand.getAttribute(Attributes.ATTACK_DAMAGE).addTransientModifier(new AttributeModifier(
					JojoMod.resLoc("gametest_stand_strength"), -2, AttributeModifier.Operation.ADD_VALUE));
			double power = stand.getAttackDamage();
			helper.assertTrue(power > 3, "Expected a Stand strong enough to create a wall impact");
			checkPunch(helper, stand, baseReach, power, 0.5, 0.5);
			checkPunch(helper, stand, baseReach, power, 2, 2 - 0.4 / Math.E);
		});
	}

	private static void checkPunch(GameTestHelper helper, StandEntity stand, double baseReach, double power,
			double scale, double stat) {
		LivingEntity user = stand.getUser();
		resize(user, scale);
		stand.tick();
		String name = stand.getStandType() + " at " + scale;
		double reach = Math.pow(scale, 0.75);
		helper.assertTrue(StandMeleeReach.isCloseRange(stand), name + " changed control class");
		near(helper, name + " aim", StandEntityPunchAbility.userAimReach(user, stand), 5 * reach);
		near(helper, name + " base reach", StandMeleeReach.baseReach(stand, user), baseReach * reach);
		near(helper, name + " punch reach", StandMeleeReach.maxReach(stand, user, false), baseReach * 1.25 * reach);
		near(helper, name + " remote reach", StandMeleeReach.maxReach(stand, user, true), baseReach * 1.5 * reach);
		double blastPower = Math.min(power, 21);
		float heavy = StandEntityHeavyPunchAbility.calcExplosionRadius(stand);
		near(helper, name + " heavy blast", heavy, blastPower * 0.175 * reach);
		near(helper, name + " charged blast", StandEntityHeavyPunchChargedAbility.calcExplosionRadius(stand),
				blastPower * 0.25 * reach);
		near(helper, name + " wall impact", StandStatFormulas.getHeavyImpactBlastRadius(stand, heavy),
				(blastPower * 0.175 - 0.5) * reach);
		near(helper, name + " blast damage", StandEntityHeavyPunchAbility.calcExplosionDamage(stand), power * stat * 0.4);
	}

	@GameTest(template = "empty")
	public static void aColonyKeepsItsSizeReachAndPowerWhileItsUserShrinksAndGrows(GameTestHelper helper) {
		// The core has no registered colony. Use its entity Stand policy without changing the registry.
		EntityStandType colony = new EntityStandType(new StandStats(8, 8, 4, 12, 8, 8), new MovesetBuilder(),
				JojoMod.resLoc("gametest_body_scale_colony"), StandControlType.COLONY, 4, 12, false, false);
		Zombie user = EntityType.ZOMBIE.create(helper.getLevel());
		resize(user, 0.5);
		withStand(helper, user, colony, "colony of a shrunk user", ADULT, stand -> {
			helper.assertTrue(colony.isExemptFromBodyScale(), "The colony control policy lost its exemption");
			checkBody(helper, user, "shrunk colony user", 0.5);
			resize(user, 1.6);
			stand.tick();
			checkStand(helper, stand, "colony of an enlarged user", ADULT);
			checkBody(helper, user, "enlarged colony user", 1.6);
			helper.assertTrue(StandUserSize.IDENTITY.equals(StandUserSize.stand(user))
					&& StandUserSize.IDENTITY.equals(StandUserSize.of(stand)), "The user's scale leaked into the colony");
		});
		helper.succeed();
	}

	private static void withStand(GameTestHelper helper, LivingEntity user, EntityStandType type, String name,
			Size initial, Consumer<StandEntity> afterFirstTick) {
		withStand(helper, user, type, name, initial,
				stand -> checkStand(helper, stand, name + " before add", initial), afterFirstTick);
	}

	private static void withStand(GameTestHelper helper, LivingEntity user, EntityStandType type, String name,
			Size initial, Consumer<StandEntity> beforeAdd, Consumer<StandEntity> afterFirstTick) {
		StandPower power = null;
		try {
			// Keep even the giant's idle Stand inside the user's ticking chunk and above the test structures.
			BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			ChunkPos chunk = new ChunkPos(origin);
			user.moveTo(chunk.getMiddleBlockX() + 0.5, origin.getY() + 12, chunk.getMiddleBlockZ() + 0.5, 0, 0);
			user.setNoGravity(true);
			if (user instanceof Mob mob) mob.setNoAi(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add " + name);
			power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give the Stand to " + name);
			power.setStamina(power.getMaxStamina());
			helper.assertTrue(type.summon(user, power, stand -> {}, false), "Could not summon for " + name);
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.getUser() == user && !stand.isAddedToLevel(),
					"Expected a linked Stand before adding it for " + name);
			beforeAdd.accept(stand);
			type.finalizeStandSummonFromAction(user, power, stand, true);
			helper.assertTrue(stand.isAddedToLevel(), "Could not add the Stand for " + name);
			checkStand(helper, stand, name + " at add", initial);
			stand.tick();
			checkStand(helper, stand, name + " first tick", initial);
			afterFirstTick.accept(stand);
		}
		finally {
			if (power != null && power.isSummoned()) type.forceUnsummon(user, power);
			user.discard();
		}
	}

	private record Size(double raw, double stat, boolean juvenile, double rangeBase) {
		Size(double raw, double stat, boolean juvenile) {
			this(raw, stat, juvenile, raw);
		}
	}

	private static void checkBody(GameTestHelper helper, LivingEntity user, String name, double expected) {
		StandUserSize.Snapshot size = StandUserSize.of(user);
		near(helper, name + " body stats", size.bodyScale(), expected);
		near(helper, name + " body health", size.bodyHealthScale(), expected);
	}

	private static void checkStand(GameTestHelper helper, StandEntity stand, String name, Size expected) {
		double visual = Math.clamp(expected.raw, 0.15, 4);
		double reach = Math.clamp(Math.pow(expected.raw, 0.75), 0.3, 2.5);
		double range = Math.clamp(Math.sqrt(expected.rangeBase), 0.35, 2);
		double movement = Math.clamp(Math.pow(expected.raw, 0.35), 0.5, 1.5);
		StandUserSize.Snapshot size = StandUserSize.of(stand);
		helper.assertTrue(size.equals(StandUserSize.of((LivingEntity) stand)), name + " lost Stand dispatch");
		near(helper, name + " visual scale", size.visualScale(), visual);
		near(helper, name + " stat scale", size.statScale(), expected.stat);
		helper.assertTrue(size.juvenile() == expected.juvenile && stand.isBaby() == expected.juvenile,
				name + " has incorrect juvenile state");
		EntityDimensions base = ((EntityStandType) stand.getUserPower().getPowerType()).standDimensions;
		near(helper, name + " age factor outside SCALE", stand.getAgeScale(), 1);
		near(helper, name + " scale attribute", stand.getScale(), visual);
		near(helper, name + " eye height", stand.getEyeHeight(), base.eyeHeight() * visual);
		near(helper, name + " width", stand.getBoundingBox().getXsize(), base.width() * visual);
		near(helper, name + " height", stand.getBoundingBox().getYsize(), base.height() * visual);
		LivingEntity user = stand.getUser();
		double strength = user.getAttributeValue(ModEntityAttributes.STAND_STRENGTH);
		double durability = user.getAttributeValue(ModEntityAttributes.STAND_DURABILITY);
		double speed = user.getAttributeValue(ModEntityAttributes.STAND_SPEED);
		helper.assertTrue(strength > 0 && durability > 0 && speed > 0, name + " needs nonzero Stand stats");
		near(helper, name + " damage", stand.getAttributeValue(Attributes.ATTACK_DAMAGE), strength * expected.stat);
		near(helper, name + " durability", stand.getAttributeValue(ModEntityAttributes.STAND_DURABILITY),
				durability * expected.stat);
		near(helper, name + " movement", stand.getAttributeValue(Attributes.MOVEMENT_SPEED),
				StandStatFormulas.getMovementSpeed(speed) * movement);
		near(helper, name + " effective range", stand.getEffectiveRange(),
				user.getAttributeValue(ModEntityAttributes.STAND_EFFECTIVE_RANGE) * range);
		near(helper, name + " max range", stand.getMaxRange(), user.getAttributeValue(ModEntityAttributes.STAND_MAX_RANGE) * range);
		near(helper, name + " entity reach", stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE),
				stand.getAttributeBaseValue(Attributes.ENTITY_INTERACTION_RANGE) * reach);
		near(helper, name + " block reach", stand.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE),
				stand.getAttributeBaseValue(Attributes.BLOCK_INTERACTION_RANGE) * reach);
	}

	private static void near(GameTestHelper helper, String what, double actual, double expected) {
		helper.assertTrue(Math.abs(actual - expected) < 1.0E-4, what + " expected " + expected + ", got " + actual);
	}
}
