package rotp.addons.killerqueen.btd;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustZeroGameTests.Scene;

@GameTestHolder(KillerQueenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BitesTheDustLandingGameTests {
    private BitesTheDustLandingGameTests() {}

    @GameTest(template = "empty", batch = "btdRefusedRewindDeath", timeoutTicks = 180)
    public static void aRefusedRewindLeavesTheLoopsDeadAndTheirDropsAlone(GameTestHelper helper) {
        BitesTheDustSafetyGameTests.aRefusedRewindLeavesTheLoopsDeadAndTheirDropsAlone(helper);
    }

    @GameTest(template = "empty", batch = "btdZeroDiamonds", timeoutTicks = 260)
    public static void everyDiamondHasOnePlaceAcrossTheBlastAndZero(GameTestHelper helper) {
        new Scene(helper).play(true, false);
    }

    @GameTest(template = "empty", batch = "btdZeroApples", timeoutTicks = 520)
    public static void theHolderSetsItOffAndTheBystanderPaysForThreeApplesOnce(GameTestHelper helper) {
        new Scene(helper).apples();
    }
}
