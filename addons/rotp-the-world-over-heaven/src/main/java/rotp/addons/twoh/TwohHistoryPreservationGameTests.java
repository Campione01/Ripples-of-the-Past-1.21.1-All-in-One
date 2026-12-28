package rotp.addons.twoh;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.history.HistoryPreservation;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohHistoryPreservationGameTests {
    private TwohHistoryPreservationGameTests() {}

    @GameTest(template = "empty", batch = "twohRewindHistory")
    public static void a48WholeWorldHistoryKeepsTheOverwriteJournal(GameTestHelper helper) {
        helper.assertTrue(HistoryPreservation.isWorldDataKept(TwohRewindJournal.DATA_NAME),
                "A48 whole-world history is not preserving the overwrite journal");
        helper.assertTrue(HistoryPreservation.isWorldDataKept("rotp_twoh_created_creatures"), "Who made which creature goes back with the world");
        helper.succeed();
    }
}
