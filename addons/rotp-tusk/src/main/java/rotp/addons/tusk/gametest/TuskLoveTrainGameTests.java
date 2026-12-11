package rotp.addons.tusk.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskLoveTrain;
import rotp.addons.tusk.effect.InfiniteSpinEffect;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskLoveTrainGameTests {
    private TuskLoveTrainGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b5_l0", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void ordinaryImpactDoesNotBreach(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            boolean d4cLoaded = ModList.get().isLoaded("rotp_d4c");
            helper.assertTrue(TuskLoveTrain.available() == d4cLoaded,
                    "The D4C breach bridge did not match the loaded mod set");
            var attacker = TuskAct4NailGameTests.act4(helper, "TuskB5Attacker");
            var defender = new TuskFixture(helper, "TuskB5Defender");
            Vec3 target = attacker.feet.add(0, 0, 6);
            defender.owner.moveTo(target.x, target.y, target.z, 0.0F, 0.0F);
            var server = attacker.level.getServer();
            boolean previousPvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            TuskAct4NailGameTests.onFinish(helper, () -> server.setPvpAllowed(previousPvp));
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(defender.owner));
            helper.assertTrue(attacker.owner.canHarmPlayer(defender.owner), "The mock players cannot damage each other");
            var stand = attacker.stand();
            float health = defender.owner.getHealth();
            helper.runAfterDelay(65, () -> TuskAct4NailGameTests.fire(helper, attacker, 35, true, nail -> {
                helper.assertTrue(nail.isInfiniteNail() && stand.carriesNail(nail),
                        "The ACT4 shot must start as a ridden Golden Spin nail");
                helper.assertTrue(nail.getHomingTargetId() == defender.owner.getId(),
                        "The ridden nail did not acquire the mock defender");
                boolean[] breached = {false};
                helper.runAfterDelay(30, () -> helper.fail("No B4 impact against the mock defender: phase="
                        + stand.getNailPhase() + ", carrier=" + nail.getRemovalReason()
                        + ", health=" + defender.owner.getHealth()
                        + ", spin=" + InfiniteSpinEffect.active(defender.owner)));
                helper.startSequence().thenWaitUntil(() -> {
                    breached[0] |= stand.isLoveTrainBreach();
                    helper.assertTrue(nail.isRemoved() && stand.getNailPhase() == 3
                                    && defender.owner.getHealth() < health && InfiniteSpinEffect.active(defender.owner),
                            "Waiting for the B4 impact");
                }).thenExecute(() -> helper.assertFalse(breached[0],
                        "A ridden nail entered the Love Train breach phase against an unprotected defender")).thenSucceed();
            }));
        });
    }
}
