package rotp.addons.twoh.client.overwrite;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChargeProgressGameTests {
    private ChargeProgressGameTests() {}

    @GameTest(template = "empty", batch = "twoh_charge_progress")
    public static void overwriteChargeNeedsServerConfirmation(GameTestHelper helper) {
        int requiredTicks = 154;
        long startedAt = 20;
        long readyAt = startedAt + requiredTicks;
        var start = new OwModel.Charge(true, 1, 2250, requiredTicks, 0, true, null, Group.VITAL, startedAt, false);
        var ready = new OwModel.Charge(true, 1, 2250, requiredTicks, requiredTicks, true, null, Group.VITAL, readyAt, false);
        float predicted = start.progress(readyAt, 0F);
        helper.assertTrue(predicted > 0.99F && predicted < 1F,
                "The predicted fill reached Ready without confirmation: " + predicted);
        helper.assertTrue(ready.progress(readyAt, 0F) == 1F, "The server's full charge must show Ready");
        helper.succeed();
    }
}
