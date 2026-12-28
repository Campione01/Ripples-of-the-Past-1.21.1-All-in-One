package rotp.addons.twoh.client.overwrite.page;

import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;

/** The amount slider only offers values the server writes (the 610848.3 s / 2,443,394 souls report). */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SliderRangeGameTests {
    private SliderRangeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_slider_range")
    public static void sliderHoldsToCorpseAndTargetLimits(GameTestHelper helper) {
        Magnitude absorption = SliderRange.narrow(new Magnitude(0, Float.MAX_VALUE, 0.5, 4, "health"),
                Map.of("max", 4.0), Double.NaN);
        helper.assertTrue(absorption != null && absorption.min() == 0 && absorption.max() == 4,
                "Absorption must stop at the corpse's 4: " + absorption);
        Magnitude xp = SliderRange.narrow(new Magnitude(Integer.MIN_VALUE, Integer.MAX_VALUE, 1, 0, "levels"),
                Map.of("min", -5.0, "max", 5.0), Double.NaN);
        helper.assertTrue(xp != null && xp.min() == -5 && xp.max() == 5 && xp.steps() == 10,
                "Experience must run -5..5: " + xp);
        Magnitude points = new Magnitude(0, Float.MAX_VALUE, 1, 20, "health");
        Map<String, Double> shares = Map.of("min_health_fraction", 0.25, "max_health_fraction", 1.0);
        Magnitude health = SliderRange.narrow(points, shares, 100);
        helper.assertTrue(health != null && health.min() == 25 && health.max() == 100 && health.step() == 1
                && health.initial() == 25, "Health must run 25%..100% of 100 in whole points: " + health);
        Magnitude odd = SliderRange.narrow(points, shares, 10.5);
        helper.assertTrue(odd != null && odd.min() == 3 && odd.clamp(10.5) == 10.5 && SliderRange.nudge(odd, 10.5, -1) == 10
                && SliderRange.nudge(odd, 10, -1) == 9 && SliderRange.nudge(odd, 10, 1) == 10.5,
                "Health of 10.5 must run in whole points up to all of it: " + odd);
        Magnitude attribute = SliderRange.narrow(new Magnitude(-Double.MAX_VALUE, Double.MAX_VALUE, 0.1, 20,
                "attribute"), Map.of(), Double.NaN);
        helper.assertTrue(attribute == null, "An unbounded range must give no slider: " + attribute);
        Magnitude air = new Magnitude(0, 300, 20, 300, "ticks");
        helper.assertTrue(SliderRange.nudge(air, 300, 1) == 300 && SliderRange.nudge(air, 300, -1) == 280,
                "One step of air must be one second and stay inside the range");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_slider_range")
    public static void operationListRestsOnRowTops(GameTestHelper helper) {
        int[] rows = {22, 32, 22, 22, 32};
        helper.assertTrue(PaperScroll.rowTop(rows, 10, 60) == 0, "10 px in rests on the first row's top");
        helper.assertTrue(PaperScroll.rowTop(rows, 12, 60) == 22, "12 px in rests on the second row's top");
        helper.assertTrue(PaperScroll.rowTop(rows, 60, 60) == 60, "The list's end stays where it is");
        helper.assertTrue(PaperScroll.rowTop(rows, 50, 60) == 54, "50 px in rests on the third row's top");
        helper.succeed();
    }

    /** A list of 1000 px in an area of 100, its bar at x 50: the thumb is 18 tall, so it has 82 px for 900 px of content. */
    @GameTest(template = "empty", batch = "twoh_slider_range")
    public static void aPressOnTheBarDragsOrPages(GameTestHelper helper) {
        PaperScroll list = new PaperScroll();
        list.layout(10, 100, 1000);
        helper.assertTrue(!list.pressBar(56, 15, 50, 18) && !list.pressBar(52, 110, 50, 18) && !list.dragging(),
                "Beside and below the bar the press is not the bar's");
        helper.assertTrue(list.pressBar(52, 15, 50, 18) && list.dragging(), "On the thumb the drag begins");
        list.drag(15 + 82);
        helper.assertValueEqual(list.offset(), 900, "The content with the thumb at the foot of the bar");
        list.release();
        list.home();
        helper.assertTrue(list.pressBar(52, 100, 50, 18) && !list.dragging(), "Below the thumb nothing is dragged");
        helper.assertValueEqual(list.offset(), 82, "... but it goes on by the area less one row");
        list.layout(10, 100, 90);
        helper.assertTrue(!list.pressBar(52, 15, 50, 18), "A list that fits has no bar");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_slider_range")
    public static void hugeAmountsReadAsNumbers(GameTestHelper helper) {
        Magnitude count = new Magnitude(0, 0, 0, 0, "count");
        String huge = MagnitudeText.format(count, 3.4028234663852886E38);
        helper.assertTrue(!huge.contains("9223372036854775807") && huge.contains("e+38"),
                "A huge amount must not wrap through a long: " + huge);
        helper.assertTrue("5".equals(MagnitudeText.format(count, 5)), "A whole amount reads without decimals");
        helper.assertTrue("15".equals(MagnitudeText.slider(new Magnitude(0, 300, 20, 300, "ticks"), 300)),
                "Air in ticks must read in seconds");
        helper.succeed();
    }
}
