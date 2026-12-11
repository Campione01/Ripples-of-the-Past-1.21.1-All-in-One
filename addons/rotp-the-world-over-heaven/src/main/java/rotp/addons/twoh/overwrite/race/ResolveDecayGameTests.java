package rotp.addons.twoh.overwrite.race;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.race.ResolveDecay.Reading;

/**
 * UF4-DS-D01 (R773f4, the real client): the price the player confirmed for writing a Stand's resolve gauge is made from
 * a reading the gauge leaves each tick, and the write came back as a changed quote. The confirmed reading stands for
 * what decay alone took off since: a gauge that did not grow, lost no more than the core's decay takes in the time
 * between (2 of the bar's units a tick, so 0.08 of a percent a tick on the smallest bar), within thirty seconds, of a bar
 * of the same size. A holder whose own clock runs faster than the server's (an individual time above x1) takes that
 * decay once for each tick it runs, so the ticks between count at the faster of the two clocks the readings saw, a part
 * of a tick as a tick, and a slow clock never counts for less than the server's. Anything else is a changed quote.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ResolveDecayGameTests {
    private static final float BAR = 2500F;
    private static final long START = 1_000;

    private ResolveDecayGameTests() {}

    /** The charge the tests hold unless they say another: three seconds, so the decay of 160 ticks counts at most. */
    private static final int CHARGE = 60;

    private static boolean decayed(Reading was, Reading now) { return decayed(was, now, CHARGE); }

    private static boolean decayed(Reading was, Reading now, int charge) { return ResolveDecay.decayedOnly(was, now, charge); }

    private static Reading confirmed(double percent) { return new Reading(START, percent, BAR); }

    private static Reading later(long ticks, double percent) { return new Reading(START + ticks, percent, BAR); }

    private static Reading confirmed(double percent, double rate) { return new Reading(START, percent, BAR, rate); }

    private static Reading later(long ticks, double percent, double rate) { return new Reading(START + ticks, percent, BAR, rate); }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeThatLostNoMoreThanTheCoreTakesIsOnlyDecayed(GameTestHelper helper) {
        Reading was = confirmed(40);
        helper.assertTrue(decayed(was, later(0, 40)), "D01 a gauge that did not move was a changed quote");
        helper.assertTrue(decayed(was, later(100, 40)),
                "D01 a gauge that did not decay in a hundred ticks (a fight's no-decay time) was a changed quote");
        helper.assertTrue(decayed(was, later(100, 36)), "D01 half of the decay of a hundred ticks was a changed quote");
        helper.assertTrue(decayed(was, later(100, 32)),
                "D01 the whole decay of a hundred ticks (200 of 2500 units: 8 percent) was a changed quote");
        helper.assertTrue(decayed(was, later(1, 39.92)), "D01 the decay of one tick (0.08 percent) was a changed quote");
        helper.assertTrue(decayed(confirmed(2), later(100, 0)),
                "D01 a gauge that ran out within the decay of the time between was a changed quote");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeThatLostMoreThanTheCoreTakesIsAChangedQuote(GameTestHelper helper) {
        Reading was = confirmed(40);
        helper.assertTrue(!decayed(was, later(100, 31.9)),
                "D01 a loss of 8.1 percent in a hundred ticks (8 is what decay takes) was taken for decay");
        helper.assertTrue(!decayed(was, later(1, 39.9)),
                "D01 a loss of 0.1 percent in one tick (0.08 is what decay takes) was taken for decay");
        helper.assertTrue(!decayed(was, later(0, 39.9)), "D01 a loss in no time at all was taken for decay");
        helper.assertTrue(!decayed(was, later(100, 0)), "D01 a gauge emptied in a hundred ticks was taken for decay");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeThatGrewIsNotDecayed(GameTestHelper helper) {
        Reading was = confirmed(40);
        helper.assertTrue(!decayed(was, later(100, 40.5)), "D01 a gauge that grew half a percent was taken for decay");
        helper.assertTrue(!decayed(was, later(0, 41)), "D01 a gauge that grew in no time was taken for decay");
        helper.assertTrue(!decayed(was, later(100, 40.0002)),
                "D01 a gauge that grew past the float noise of a reading was taken for decay");
        helper.assertTrue(decayed(was, later(100, 40.00005)),
                "D01 the float noise of a reading (a twenty thousandth of a percent) was taken for a growth");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aConfirmedPriceIsHeldForThirtySeconds(GameTestHelper helper) {
        Reading was = confirmed(90);
        helper.assertTrue(decayed(was, later(600, 90)), "D01 thirty seconds after was out of the window");
        helper.assertTrue(decayed(was, later(600, 90 - 12.8)),
                "D01 the decay a charge of three seconds and the grace allow (12.8 percent) was a changed quote thirty seconds after");
        helper.assertTrue(!decayed(was, later(601, 90)), "D01 a tick past thirty seconds was still in the window");
        helper.assertTrue(!decayed(was, later(601, 90 - 12.8)),
                "D01 a gauge that lost what a charge and its grace allow but past the window was taken for decay");
        helper.assertTrue(!decayed(was, later(-1, 90)), "D01 a reading from before the confirmed one was taken for decay");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aBarOfAnotherSizeOrNoBarIsNotTheSameGauge(GameTestHelper helper) {
        Reading was = confirmed(40);
        helper.assertTrue(!decayed(was, new Reading(START + 100, 32, 10_000F)),
                "D01 a gauge on a bar four times the size (the Stand levelled up) was taken for the same gauge");
        helper.assertTrue(!decayed(was, new Reading(START + 100, 32, BAR + 1)),
                "D01 a gauge on a bar a unit larger was taken for the same gauge");
        helper.assertTrue(!decayed(new Reading(START, 0, 0), new Reading(START + 1, 0, 0)),
                "D01 a bar of no size was taken for a gauge");
        helper.assertTrue(!decayed(was, later(100, Double.NaN)), "D01 a reading that is no number was taken for decay");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aHolderOnAFasterClockMayLoseMoreToDecayInTheSameTime(GameTestHelper helper) {
        Reading was = confirmed(40, 2);
        helper.assertTrue(decayed(was, later(100, 24, 2)),
                "D01 the decay of a hundred ticks on a clock of x2 (400 of 2500 units: 16 percent) was a changed quote");
        helper.assertTrue(!decayed(was, later(100, 23.9, 2)),
                "D01 a loss of 16.1 percent in a hundred ticks on a clock of x2 (16 is what decay takes) was taken for decay");
        helper.assertTrue(decayed(confirmed(90, 8), later(100, 26, 8)),
                "D01 the decay of a hundred ticks on a clock of x8 (1600 of 2500 units: 64 percent) was a changed quote");
        helper.assertTrue(!decayed(confirmed(90, 8), later(100, 25.9, 8)),
                "D01 a loss of 64.1 percent in a hundred ticks on a clock of x8 was taken for decay");
        helper.assertTrue(decayed(was, later(1, 39.84, 2)),
                "D01 the decay of one tick on a clock of x2 (0.16 percent) was a changed quote");
        helper.assertTrue(!decayed(was, later(0, 39.9, 2)), "D01 a loss in no time at all on a clock of x2 was taken for decay");
        helper.assertTrue(!decayed(was, later(100, 40.5, 2)), "D01 a gauge that grew on a clock of x2 was taken for decay");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void theFasterOfTheTwoClocksTheReadingsSawCounts(GameTestHelper helper) {
        helper.assertTrue(decayed(confirmed(40, 1), later(100, 24, 2)),
                "D01 a clock that was raised after the price was confirmed was not counted when the gauge was read again");
        helper.assertTrue(decayed(confirmed(40, 2), later(100, 24, 1)),
                "D01 a clock that was lowered after the price was confirmed was not counted for the time it ran fast");
        helper.assertTrue(!decayed(confirmed(40, 1), later(100, 23.9, 2)),
                "D01 a loss of 16.1 percent in a hundred ticks was taken for decay by the raised clock");
        helper.assertTrue(!decayed(confirmed(40, 2), later(100, 23.9, 1)),
                "D01 a loss of 16.1 percent in a hundred ticks was taken for decay by the lowered clock");
        helper.assertTrue(!decayed(confirmed(40, 1), later(100, 31.9, 1)),
                "D01 a clock of x1 on both readings let through more than the decay of a hundred ticks");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aClockThatRunsSlowOrStandsStillDoesNotTightenTheRule(GameTestHelper helper) {
        for (double rate : new double[] {0.5, 0.125, 0}) {
            helper.assertTrue(decayed(confirmed(40, rate), later(100, 32, rate)),
                    "D01 the decay of a hundred ticks on a clock of x" + rate + " (what the server's clock takes) was a changed quote");
            helper.assertTrue(!decayed(confirmed(40, rate), later(100, 31.9, rate)),
                    "D01 a loss of 8.1 percent in a hundred ticks on a clock of x" + rate + " was taken for decay");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aPartOfATickOnAFastClockIsATick(GameTestHelper helper) {
        helper.assertTrue(decayed(confirmed(40, 1.5), later(3, 39.6, 1.5)),
                "D01 five ticks of decay in three ticks of a clock of x1.5 (10 of 2500 units: 0.4 percent) was a changed quote");
        helper.assertTrue(!decayed(confirmed(40, 1.5), later(3, 39.59, 1.5)),
                "D01 a loss of 0.41 percent in three ticks of a clock of x1.5 was taken for decay");
        helper.assertTrue(decayed(confirmed(40, 1.125), later(1, 39.84, 1.125)),
                "D01 two ticks of decay in one tick of a clock of x1.125 (4 of 2500 units: 0.16 percent) was a changed quote");
        helper.assertTrue(!decayed(confirmed(40, 1.125), later(1, 39.83, 1.125)),
                "D01 a loss of 0.17 percent in one tick of a clock of x1.125 was taken for decay");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void theDrainOfTheResolveEffectIsNotTakenForDecayOnAFastClockToo(GameTestHelper helper) {
        double drain = 100.0 * BAR / 300 / BAR;
        helper.assertTrue(!decayed(confirmed(40, 2), later(1, 40 - drain, 2)),
                "D01 the drain of the resolve effect in one tick (a three hundredth of the bar) was taken for the decay of a clock of x2");
        helper.assertTrue(!decayed(confirmed(40, 2), later(30, 40 - 30 * drain, 2)),
                "D01 the drain of the resolve effect in thirty ticks was taken for the decay of a clock of x2");
        helper.assertTrue(!decayed(confirmed(40, 4), later(30, 40 - 30 * drain, 4)),
                "D01 the drain of the resolve effect in thirty ticks was taken for the decay of a clock of x4");
        helper.assertTrue(decayed(confirmed(40, 2), later(30, 40 - 30 * 4 * 100.0 / BAR, 2)),
                "D01 the decay of thirty ticks on a clock of x2 was a changed quote");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void theDecayOfTheChargeAndFiveSecondsIsTheMostAConfirmedPriceStandsOver(GameTestHelper helper) {
        Reading was = confirmed(90);
        helper.assertTrue(decayed(was, later(160, 90 - 12.8), 60),
                "D01 the whole decay of a charge of three seconds and the grace (160 ticks: 320 of 2500 units, 12.8 percent) was a changed quote");
        helper.assertTrue(!decayed(was, later(161, 90 - 12.88), 60),
                "D01 the decay of a tick past the charge and the grace was taken for decay");
        helper.assertTrue(decayed(was, later(600, 90 - 12.8), 60),
                "D01 what the charge and the grace allow was a changed quote when the confirmed price was used thirty seconds after");
        helper.assertTrue(!decayed(was, later(600, 90 - 12.88), 60),
                "D01 a tick of decay past what the charge and the grace allow was taken for decay thirty seconds after");
        helper.assertTrue(!decayed(was, later(500, 90 - 40), 60),
                "D01 the decay of twenty-five seconds (40 percent) was taken for the decay of a charge of three seconds");
        helper.assertTrue(!decayed(was, later(600, 90 - 48), 60),
                "D01 the whole decay of thirty seconds (1200 of 2500 units: 48 percent) was taken for the decay of a charge of three seconds");
        helper.assertTrue(decayed(was, later(30, 90 - 2.4), 60), "D01 the decay of thirty ticks of a charge of sixty was a changed quote");
        helper.assertTrue(!decayed(was, later(30, 90 - 2.48), 60), "D01 a loss of 2.48 percent in thirty ticks was taken for decay");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void theLongestChargeNoChargeAndAFastClockBoundTheDecayTheSameWay(GameTestHelper helper) {
        Reading was = confirmed(90);
        helper.assertTrue(decayed(was, later(600, 90 - 20.8), 160),
                "D01 the decay of the longest charge (160 ticks) and the grace (260 ticks: 20.8 percent) was a changed quote");
        helper.assertTrue(!decayed(was, later(600, 90 - 20.88), 160),
                "D01 a tick of decay past the longest charge and the grace was taken for decay");
        helper.assertTrue(!decayed(was, later(600, 90 - 48), 160),
                "D01 the whole decay of thirty seconds (48 percent) was taken for the decay of the longest charge");
        helper.assertTrue(decayed(was, later(600, 90 - 8), 0), "D01 the grace alone (100 ticks: 8 percent) was a changed quote");
        helper.assertTrue(!decayed(was, later(600, 90 - 8.08), 0), "D01 a tick of decay past the grace alone was taken for decay");
        helper.assertTrue(decayed(confirmed(90, 2), later(600, 90 - 25.6, 2), 60),
                "D01 the decay of a charge and its grace on a clock of x2 (160 ticks twice: 25.6 percent) was a changed quote");
        helper.assertTrue(!decayed(confirmed(90, 2), later(600, 90 - 25.68, 2), 60),
                "D01 a tick of decay past a charge and its grace on a clock of x2 was taken for decay");
        helper.assertTrue(!decayed(confirmed(90, 2), later(600, 90 - 48, 2), 60),
                "D01 the whole decay of thirty seconds on a clock of x2 was taken for the decay of a charge of three seconds");
        helper.succeed();
    }
}
