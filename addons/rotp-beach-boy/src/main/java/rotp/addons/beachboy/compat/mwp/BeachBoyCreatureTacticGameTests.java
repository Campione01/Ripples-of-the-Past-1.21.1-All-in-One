package rotp.addons.beachboy.compat.mwp;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.gametest.BeachBoyCreatureHookGameTests;
import rotp.addons.beachboy.util.BeachBoyCasts;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyCreatureTacticGameTests {
    @GameTest(template = "empty", batch = "beach_creature_tactic", timeoutTicks = 20)
    public static void theTacticReelsThreeThinksAndWaitsForCooldown(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_mwp"), "MWP game-test runtime is missing");
        var scene = new BeachBoyCreatureHookGameTests.Fixture(helper);
        try {
            var tactic = MobStandTactics.forStand(BeachBoyAddon.id("beach_boy"));
            helper.assertTrue(tactic != null, "Beach Boy did not register its tactic");
            var fight = new MobStandTacticContext(scene.owner, scene.target, scene.power, true);
            helper.assertTrue(!tactic.think(new MobStandTacticContext(scene.owner, scene.target, scene.power, false))
                            && !tactic.think(new MobStandTacticContext(scene.owner, null, scene.power, false)),
                    "Cast out of combat");
            var original = scene.target.position();
            scene.target.setPos(scene.owner.getX() + 16, scene.owner.getY(), scene.owner.getZ());
            helper.assertTrue(!tactic.think(fight), "Cast beyond 15 blocks");
            scene.target.setPos(original);
            helper.assertTrue(tactic.think(fight) && BeachBoyCasts.active(scene.owner) != null, "No hook in combat");
            for (int count = 1; count <= 2; count++) {
                helper.assertTrue(tactic.think(fight) && Math.abs(scene.target.getX() - (original.x - count)) < 0.001
                                && scene.target.getHealth() == 20.0F, "Incorrect reel or early heart crush at think " + count);
            }
            helper.assertTrue(tactic.think(fight) && scene.target.getHealth() <= 2 && BeachBoyCasts.active(scene.owner) == null,
                    "Third reel did not crush the heart");
            helper.assertTrue(!tactic.think(fight), "Cast again before the cooldown");
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }
}
