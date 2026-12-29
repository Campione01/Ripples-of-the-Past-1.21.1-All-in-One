package rotp.addons.kingcrimson.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonSpinGameTests {
    private KingCrimsonSpinGameTests() {}

    private static ServerPlayer eraser(GameTestHelper helper, KingCrimsonEraseFixture fixture) {
        helper.assertTrue(ModList.get().isLoaded("rotp_t"), "The rotation test needs Tusk");
        fixture.floor(8, 5);
        var player = fixture.player("kc-spin", 1.5, 2, 1.5);
        fixture.kingCrimson(player, 4);
        fixture.onClose(() -> TuskSpinApi.clearInfiniteSpin(player));
        return player;
    }

    @GameTest(template = "empty", batch = "kc_spin_shelter")
    public static void theRotationCannotStartUntilTheEraseEnds(GameTestHelper helper) {
        var fixture = new KingCrimsonEraseFixture(helper);
        var player = eraser(helper, fixture);
        helper.runAfterDelay(2, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.startFullErase(player).isActionSuccess, "Time Erase did not start")));
        helper.runAfterDelay(8, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(player), "The erase was not running");
            InfiniteSpinEffect.applyNail(player, null, true);
            helper.assertTrue(!TuskSpinApi.isInfiniteSpinning(player), "A golden nail started a rotation during erase");
            fixture.endErase(player);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(player), "The erase did not end");
            InfiniteSpinEffect.applyNail(player, null, true);
            helper.assertTrue(TuskSpinApi.isInfiniteSpinning(player), "The shelter outlasted the erase");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", batch = "kc_spin_kept")
    public static void erasingAfterTheHitKeepsTheRotationRunning(GameTestHelper helper) {
        var fixture = new KingCrimsonEraseFixture(helper);
        var player = eraser(helper, fixture);
        int[] step = new int[1];
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            InfiniteSpinEffect.apply(player, null, true);
            helper.assertTrue(TuskSpinApi.isInfiniteSpinning(player), "The first hit did not start a rotation");
            helper.assertTrue(fixture.startFullErase(player).isActionSuccess, "Time Erase did not start");
        }));
        helper.runAfterDelay(8, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(player), "The erase was not running");
            step[0] = InfiniteSpinEffect.step(player);
            helper.assertTrue(step[0] >= 0, "Beginning the erase removed the rotation");
            player.setHealth(player.getMaxHealth());
        }));
        helper.runAfterDelay(20, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(player) && InfiniteSpinEffect.step(player) > step[0]
                    && player.getHealth() == player.getMaxHealth(), "The rotation stopped or its damage reached the eraser");
            fixture.endErase(player);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(player)
                    && TuskSpinApi.infiniteSpinAppliedWithPerfectGoldenSpin(player), "The erase lost the rotation");
            fixture.succeed();
        }));
    }
}
