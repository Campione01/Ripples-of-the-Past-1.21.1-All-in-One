package rotp.addons.lonesomeme.compat.mwp;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.lonesomeme.LonesomeCreatureGameTests;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.lonesomeme.rope.RopeBindEffect;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

@GameTestHolder(LonesomeMeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LonesomeMeTacticGameTests {
    @GameTest(template = "empty", batch = "lonesome_creature_tactic", timeoutTicks = 35)
    public static void combatRopeReelsThreeTimesAndWaitsForCooldown(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_mwp"), "MWP game-test runtime is missing");
        var scene = new LonesomeCreatureGameTests.Fixture(helper);
        var tactic = MobStandTactics.forStand(LonesomeMeAddon.id("oh_lonesome_me"));
        var fight = new MobStandTacticContext(scene.owner, scene.target, scene.power, true);
        try {
            helper.assertTrue(tactic != null, "Oh! Lonesome Me did not register its tactic");
            helper.assertTrue(!tactic.think(new MobStandTacticContext(scene.owner, scene.target, scene.power, false))
                            && !tactic.think(new MobStandTacticContext(scene.owner, null, scene.power, false)),
                    "The rope acted out of combat");
            var start = scene.target.position();
            scene.target.setPos(scene.owner.getX() + 5, scene.owner.getY(), scene.owner.getZ());
            helper.assertTrue(!tactic.think(fight), "The rope cast too close");
            scene.target.setPos(scene.owner.getX() + 13, scene.owner.getY(), scene.owner.getZ());
            helper.assertTrue(!tactic.think(fight), "The rope cast too far");
            scene.target.setPos(start);
            helper.assertTrue(tactic.think(fight), "The rope did not cast in range");
        }
        catch (RuntimeException failure) {
            scene.close();
            throw failure;
        }
        helper.runAfterDelay(20, () -> {
            try {
                scene.assertBound(helper);
                double x = scene.target.getX();
                for (int i = 1; i <= 3; i++) {
                    helper.assertTrue(tactic.think(fight) && Math.abs(scene.target.getX() - (x - i)) < 0.001,
                            "The rope did not pull one block at think " + i);
                }
                helper.assertTrue(!RopeBindEffect.isBound(scene.target), "The rope stayed bound after three pulls");
                rotp.addons.lonesomeme.rope.LonesomeRopeEntity.getRopeOf(scene.owner).discard();
                helper.assertTrue(!tactic.think(fight), "The tactic cast again during the cooldown");
            }
            finally {
                scene.close();
            }
            helper.succeed();
        });
    }
}
