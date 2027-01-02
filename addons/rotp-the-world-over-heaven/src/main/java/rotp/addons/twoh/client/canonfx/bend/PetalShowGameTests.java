package rotp.addons.twoh.client.canonfx.bend;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** The times of an erased and of a written body, without a client: sheet 152b's, and those writes have had before. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PetalShowGameTests {
    private PetalShowGameTests() {}

    @GameTest(template = "empty", batch = "twoh_petal_show")
    public static void anErasedBodyTurnsThenCloses(GameTestHelper helper) {
        // the sheet's moments, 0.08, 0.20 and 0.27 s
        near(helper, "turned at 0.08 s", PetalShow.turned(1.6), 0.5F);
        near(helper, "closed at 0.08 s", PetalShow.closed(1.6), 0.0F);
        near(helper, "turned at 0.20 s", PetalShow.turned(4.0), 1.0F);
        near(helper, "closed at 0.20 s", PetalShow.closed(4.0), 7.0F / 27.0F);
        near(helper, "closed at 0.27 s", PetalShow.closed(5.4), 0.68359375F);
        helper.assertTrue(PetalShow.VANISH_TICKS == 7 && PetalShow.closed(7.0) > 0.99F, "It is not closed when it goes at tick 7");
        for (int tenth = 0; tenth < 70; tenth++) {
            helper.assertTrue(PetalShow.turned((tenth + 1) / 10.0) >= PetalShow.turned(tenth / 10.0)
                    && PetalShow.closed((tenth + 1) / 10.0) >= PetalShow.closed(tenth / 10.0), "It turns or opens back at " + tenth);
            near(helper, "the copy that is not bent at " + tenth, PetalShow.left(tenth / 10.0), 1.0F - PetalShow.closed(tenth / 10.0));
        }
        helper.assertTrue(PetalShow.left(-3.0) == 1.0F, "A corpse shrinks while it is held");
        for (double waited : new double[] {0.0, 0.3, 1.9}) {
            helper.assertTrue(PetalShow.caughtUp(waited, waited) == 0.0 && Math.abs(PetalShow.caughtUp(7.0, waited) - 7.0) < 1.0E-9,
                    "One that stood whole for " + waited + " ticks does not begin whole, or does not end with the others");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_petal_show")
    public static void aWrittenBodyComesBack(GameTestHelper helper) {
        helper.assertTrue(PetalShow.written(0.0) == 0.0F && PetalShow.written(8.0) == 0.0F && PetalShow.written(-1.0) == 0.0F
                && PetalShow.written(20.0) == 0.0F, "It is bent before or after its eight ticks");
        near(helper, "its height", PetalShow.written(4.0), 0.45F);
        for (int tenth = 1; tenth < 40; tenth++) {
            near(helper, "back as it came at " + tenth, PetalShow.written(8.0 - tenth / 10.0), PetalShow.written(tenth / 10.0));
        }
        helper.succeed();
    }

    private static void near(GameTestHelper helper, String what, float is, float shouldBe) {
        helper.assertTrue(Math.abs(is - shouldBe) < 1.0E-4F, what + ": " + is + ", not " + shouldBe);
    }
}
