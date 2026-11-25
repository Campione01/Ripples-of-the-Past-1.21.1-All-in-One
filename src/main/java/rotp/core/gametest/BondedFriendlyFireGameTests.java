package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.projectile.Snowball;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A bonded creature never hurts its owner, his Stand or his other creatures: its Stand's blows leave them out
 * (DamageUtil.isNotFriendlyFire, which StandEntity.canAttack asks), and any hit whose origin it is (its projectile, its
 * explosion) is cancelled; a sibling's hit on a Gold Experience lifeform is cancelled, not turned back.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BondedFriendlyFireGameTests {
	private BondedFriendlyFireGameTests() {}

	@GameTest(template = "empty", batch = CreatureBondRelationGameTests.BATCH)
	public static void aCreaturesStandBlowsSpareItsOwnerAndHisCreatures(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 112);
		CreatureScene.TestPlayer owner = scene.player("BlowOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("BlowStranger", scene.at(5, 0));
		StandPower power = scene.goldExperience(owner, false);
		Wolf wolf = scene.mob(EntityType.WOLF, scene.at(1, 1), false);
		scene.lifeform(power, wolf);
		Cat cat = scene.tamed(EntityType.CAT, owner, scene.at(2, 1), false);
		helper.assertTrue(!DamageUtil.isNotFriendlyFire(wolf, owner),
				"CREATURE: a lifeform's Stand blows may hit its creator");
		helper.assertTrue(!DamageUtil.isNotFriendlyFire(wolf, cat),
				"CREATURE: a lifeform's Stand blows may hit its creator's cat");
		helper.assertTrue(DamageUtil.isNotFriendlyFire(wolf, stranger),
				"CREATURE: a lifeform's Stand blows spare a stranger");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = CreatureBondRelationGameTests.BATCH)
	public static void aCreaturesProjectileHurtsNeitherItsOwnerNorHisCreatures(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 113);
		CreatureScene.TestPlayer owner = scene.player("ShotOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("ShotStranger", scene.at(5, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Cat cat = scene.tamed(EntityType.CAT, owner, scene.at(2, 1), false);
		Snowball snowball = new Snowball(scene.level, wolf);
		DamageSource shot = scene.level.damageSources().thrown(snowball, wolf);
		float ownerHealth = owner.getHealth();
		float catHealth = cat.getHealth();
		helper.assertTrue(!owner.hurt(shot, 2.0F) && owner.getHealth() == ownerHealth,
				"CREATURE: a tamed wolf's snowball hurt its owner");
		helper.assertTrue(!cat.hurt(shot, 2.0F) && cat.getHealth() == catHealth,
				"CREATURE: a tamed wolf's snowball hurt its owner's cat");
		helper.assertTrue(stranger.hurt(shot, 2.0F), "CREATURE: a tamed wolf's snowball spares a stranger");
		snowball.discard();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = CreatureBondRelationGameTests.BATCH)
	public static void aSiblingsHitOnALifeformIsCancelledNotTurnedBack(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 114);
		CreatureScene.TestPlayer owner = scene.player("SiblingOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Cow hit = scene.mob(EntityType.COW, scene.at(1, 2), false);
		Cow hitter = scene.mob(EntityType.COW, scene.at(3, 2), false);
		scene.lifeform(power, hit);
		scene.lifeform(power, hitter);
		float hitHealth = hit.getHealth();
		float hitterHealth = hitter.getHealth();
		helper.assertTrue(!hit.hurt(scene.mobAttack(hitter), 2.0F) && hit.getHealth() == hitHealth,
				"CREATURE: a lifeform was hurt by its sibling");
		helper.assertTrue(hitter.getHealth() == hitterHealth, "CREATURE: a sibling's hit was turned back on it");
		helper.succeed();
	}
}
