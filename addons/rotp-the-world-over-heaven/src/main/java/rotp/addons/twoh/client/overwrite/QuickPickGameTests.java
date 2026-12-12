package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.OptionalInt;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class QuickPickGameTests {
    private QuickPickGameTests() {}

    private static List<Preset> slots() {
        // slot 1 and slot 4 hold quick-writes, the rest are empty
        return List.of(new Preset(0, -1, 0, 0, 0), new Preset(1, 2, 0, 0, 0), new Preset(2, -1, 0, 0, 0),
                new Preset(3, -1, 0, 0, 0), new Preset(4, 5, 0, 0, 0), new Preset(5, -1, 0, 0, 0),
                new Preset(6, -1, 0, 0, 0), new Preset(7, -1, 0, 0, 0));
    }

    @GameTest(template = "empty", batch = "twoh_quick_pick")
    public static void theHubGoesBackToMarksOnly(GameTestHelper helper) {
        helper.assertTrue(QuickPick.wheel(QuickPick.MARKS_ONLY, slots()).equals(OptionalInt.of(-1)),
                "Letting go over the hub must ask for marks only");
        helper.assertTrue(QuickPick.wheel(4, slots()).equals(OptionalInt.of(4)), "A filled sector is picked");
        helper.assertTrue(QuickPick.wheel(2, slots()).isEmpty(), "An empty sector asks for nothing");
        helper.assertTrue(QuickPick.wheel(Integer.MIN_VALUE, slots()).isEmpty(), "Off the wheel asks for nothing");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_quick_pick")
    public static void theKeysStepThroughFilledSlots(GameTestHelper helper) {
        helper.assertTrue(QuickPick.cycle(-1, slots(), 1) == 1, "Next from marks only is the first filled slot");
        helper.assertTrue(QuickPick.cycle(1, slots(), 1) == 4, "Next skips the empty slots");
        helper.assertTrue(QuickPick.cycle(4, slots(), 1) == -1, "Next after the last comes back to marks only");
        helper.assertTrue(QuickPick.cycle(-1, slots(), -1) == 4, "Previous from marks only is the last filled slot");
        helper.succeed();
    }
}
