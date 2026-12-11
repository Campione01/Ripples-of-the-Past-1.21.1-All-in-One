package rotp.addons.aquanecklace.compat.mwp;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.aquanecklace.AquaNecklaceAddon;
import rotp.addons.aquanecklace.gametest.AquaCreaturePossessionGameTests;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

@GameTestHolder(AquaNecklaceAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AquaCreatureTacticGameTests {
    @GameTest(template = "empty", batch = "aqua_creature_tactic", timeoutTicks = 20)
    public static void combatTacticEntersAndWaitsForCooldown(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_mwp"), "MWP game-test runtime is missing");
        var scene = AquaCreaturePossessionGameTests.fixture(helper);
        try {
            var tactic = MobStandTactics.forStand(AquaNecklaceAddon.id("aqua_necklace"));
            helper.assertTrue(tactic != null, "The installed stand did not register its tactic");
            helper.assertTrue(!tactic.think(new MobStandTacticContext(scene.mob(), scene.host(), scene.power(), false)),
                    "The tactic acted out of combat");
            helper.assertTrue(!tactic.think(new MobStandTacticContext(scene.mob(), null, scene.power(), false)),
                    "The tactic acted without a target");
            var fight = new MobStandTacticContext(scene.mob(), scene.host(), scene.power(), true);
            helper.assertTrue(tactic.think(fight) && scene.stand().getPossessedTarget() == scene.host(),
                    "The tactic did not enter a close target");
            helper.assertTrue(scene.mob().getDeltaMovement().x < 0, "The owner did not move away");
            scene.stand().clearPossession();
            helper.assertTrue(!tactic.think(fight) && !scene.stand().isPossessing(),
                    "The tactic entered again within the cooldown");
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "aqua_creature_wet_tactic", timeoutTicks = 20)
    public static void theTacticEntersAWetTargetBeyondFourBlocks(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_mwp"), "MWP game-test runtime is missing");
        var scene = AquaCreaturePossessionGameTests.fixture(helper);
        var target = scene.host();
        target.setPos(scene.mob().getX() + 6, scene.mob().getY(), scene.mob().getZ());
        var water = target.blockPosition();
        var previous = helper.getLevel().getBlockState(water);
        try {
            var tactic = new AquaNecklaceMobTactic();
            var fight = new MobStandTacticContext(scene.mob(), target, scene.power(), true);
            helper.assertTrue(!tactic.think(fight), "The tactic entered a dry target six blocks away");
            helper.getLevel().setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
        }
        catch (RuntimeException failure) {
            scene.close();
            throw failure;
        }
        helper.runAfterDelay(3, () -> {
            try {
                helper.assertTrue(target.isInWater(), "Fixture target is not wet");
                helper.assertTrue(new AquaNecklaceMobTactic().think(
                                new MobStandTacticContext(scene.mob(), target, scene.power(), true))
                                && scene.stand().getPossessedTarget() == target,
                        "The tactic did not enter the wet target");
            }
            finally {
                helper.getLevel().setBlockAndUpdate(water, previous);
                scene.close();
            }
            helper.succeed();
        });
    }
}
