package rotp.addons.bdth.compat.mwp;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.BdthCreatureVisitGameTests;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(BdthAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BdthMobTacticGameTests {
    @GameTest(template = "empty", batch = "bdth_creature_tactic", timeoutTicks = 260)
    public static void onlyAHurtCreatureInCombatVisitsAndMustWait(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_mwp"), "MWP game-test runtime is missing");
        var scene = new BdthCreatureVisitGameTests.Fixture(helper);
        var tactic = MobStandTactics.forStand(BdthAddon.id("burning_down_the_house"));
        try {
            helper.assertTrue(tactic != null, "Burning Down the House did not register its tactic");
            var fight = new MobStandTacticContext(scene.owner, scene.target, scene.power, true);
            scene.owner.setHealth(10.0F);
            helper.assertTrue(!tactic.think(fight), "The tactic hid at half health");
            scene.owner.setHealth(8.0F);
            helper.assertTrue(!tactic.think(new MobStandTacticContext(scene.owner, scene.target, scene.power, false))
                            && !tactic.think(new MobStandTacticContext(scene.owner, null, scene.power, false)),
                    "The tactic hid out of combat");
            helper.assertTrue(tactic.think(fight), "The hurt creature did not use the ghost room");
        }
        catch (RuntimeException failure) {
            scene.close();
            throw failure;
        }
        helper.startSequence().thenWaitUntil(() -> scene.awaitHidden(helper)).thenIdle(110).thenExecute(() -> {
            try {
                var returned = scene.returned(helper);
                returned.setHealth(8.0F);
                helper.assertTrue(!tactic.think(new MobStandTacticContext(returned, scene.target, StandPower.get(returned), true)),
                        "The creature visited again within 60 seconds");
            }
            finally {
                scene.close();
            }
        }).thenSucceed();
    }
}
