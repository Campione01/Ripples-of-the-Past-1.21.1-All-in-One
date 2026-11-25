package rotp.core.gametest;

import rotp.core.api.creature.MobCombatStyle;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.creature.StandCombatControl.Decision;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Who moves a mob that fights with its Stand (StandCombatControl): its own way of fighting decides; one without an
 * attack of its own is brought to its target and faces it; hurt below a quarter of its health it lets go, healed to
 * half it comes back, and it never changes its mind within a second.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandCombatStyleGameTests {
	private StandCombatStyleGameTests() {}

	@GameTest(template = "empty", batch = CreatureBondRelationGameTests.BATCH)
	public static void aMobsOwnWayOfFightingIsReadFromItsGoalsAndBrain(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 122);
		helper.assertTrue(StandCombatControl.styleOf(scene.mob(EntityType.ZOMBIE, scene.at(0, 0), false)) == MobCombatStyle.MELEE_NATIVE,
				"CREATURE: a zombie does not walk to its target by itself");
		helper.assertTrue(StandCombatControl.styleOf(scene.mob(EntityType.SKELETON, scene.at(1, 0), false)) == MobCombatStyle.RANGED_NATIVE,
				"CREATURE: a skeleton does not shoot");
		helper.assertTrue(StandCombatControl.styleOf(scene.mob(EntityType.COW, scene.at(2, 0), false)) == MobCombatStyle.NO_NATIVE_ATTACK,
				"CREATURE: a cow has an attack of its own");
		helper.assertTrue(StandCombatControl.styleOf(scene.mob(EntityType.HOGLIN, scene.at(3, 0), false)) == MobCombatStyle.MELEE_NATIVE,
				"CREATURE: a hoglin's brain does not attack");
		helper.assertTrue(StandCombatControl.styleOf(scene.mob(EntityType.WOLF, scene.at(4, 0), false)) == MobCombatStyle.MELEE_NATIVE,
				"CREATURE: a wolf does not bite");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "jojo_ripples_stand_combat_approach", timeoutTicks = 220)
	public static void aMobWithoutAnAttackIsBroughtToItsTargetAndFacesIt(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 123);
		Cow cow = scene.mob(EntityType.COW, scene.at(0, 0), true);
		CreatureScene.TestPlayer target = scene.player("CombatTarget", scene.at(8, 0));
		int[] arrivedAt = { -1 };
		helper.onEachTick(() -> {
			if (arrivedAt[0] >= 0 && helper.getTick() > arrivedAt[0] + 15) {
				return;
			}
			Decision decision = StandCombatControl.engage(cow, target, false, true);
			if (decision != Decision.APPROACH) {
				helper.fail("CREATURE: a healthy cow fighting with a close-range Stand is not brought to its target: " + decision);
			}
			if (arrivedAt[0] < 0 && MobControlArbiterGameTests.horizontal(cow.position(), target.position()) <= 3.0D) {
				arrivedAt[0] = (int) helper.getTick();
			}
			if (arrivedAt[0] >= 0 && helper.getTick() == arrivedAt[0] + 15) {
				Vec3 toTarget = target.position().subtract(cow.position());
				float yaw = (float) (Mth.atan2(toTarget.z, toTarget.x) * Mth.RAD_TO_DEG) - 90.0F;
				float off = Math.abs(Mth.wrapDegrees(cow.getYHeadRot() - yaw));
				helper.assertTrue(off <= 35.0F, "CREATURE: the cow brought to its target does not face it (" + off + " degrees off)");
				StandCombatControl.disengage(cow);
				helper.succeed();
			}
		});
		helper.runAfterDelay(200, () -> helper.assertTrue(arrivedAt[0] >= 0,
				"CREATURE: the cow was not brought within 3 blocks of its target in 10 seconds: " + cow.position()));
	}

	@GameTest(template = "empty", batch = CreatureBondRelationGameTests.BATCH, timeoutTicks = 80)
	public static void hurtItLetsGoHealedItComesBackNeverWithinASecond(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 124);
		Cow cow = scene.mob(EntityType.COW, scene.at(0, 0), false);
		CreatureScene.TestPlayer target = scene.player("HealthTarget", scene.at(6, 0));
		helper.runAtTickTime(1, () -> helper.assertTrue(StandCombatControl.engage(cow, target, false, true) == Decision.APPROACH,
				"CREATURE premise: a healthy cow engages"));
		helper.runAtTickTime(6, () -> {
			cow.setHealth(cow.getMaxHealth() * 0.2F);
			helper.assertTrue(StandCombatControl.engage(cow, target, false, true) == Decision.APPROACH,
					"CREATURE: the cow let go 5 ticks after it engaged");
		});
		helper.runAtTickTime(11, () -> helper.assertTrue(StandCombatControl.engage(cow, target, false, true) == Decision.APPROACH,
				"CREATURE: the cow let go 10 ticks after it engaged"));
		helper.runAtTickTime(21, () -> helper.assertTrue(StandCombatControl.engage(cow, target, false, true) == Decision.RETREAT,
				"CREATURE: a cow at a fifth of its health still fights a second after it engaged"));
		helper.runAtTickTime(46, () -> {
			cow.setHealth(cow.getMaxHealth() * 0.3F);
			helper.assertTrue(StandCombatControl.engage(cow, target, false, true) == Decision.RETREAT,
					"CREATURE: a cow below half of its health fights again");
		});
		helper.runAtTickTime(51, () -> {
			cow.setHealth(cow.getMaxHealth() * 0.55F);
			helper.assertTrue(StandCombatControl.engage(cow, target, false, true) == Decision.APPROACH,
					"CREATURE: a cow healed past half of its health does not fight again");
			StandCombatControl.disengage(cow);
			helper.succeed();
		});
	}
}
