package rotp.addons.heavensdoor;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.heavensdoor.client.HeavensDoorPickerMath;

/** The player picker's rows end above its page buttons at every GUI height; the book counts its time down in seconds. */
@GameTestHolder(HeavensDoorAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeavensDoorPickerGameTests {
    private HeavensDoorPickerGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void pickerRowsStayAboveThePageButtons(GameTestHelper helper) {
        for (int height = 120; height <= 1080; height++) {
            int rows = HeavensDoorPickerMath.rowsPerPage(height);
            int lastBottom = HeavensDoorPickerMath.FIRST_ROW_Y + (rows - 1) * HeavensDoorPickerMath.ROW_STEP
                    + HeavensDoorPickerMath.ROW_HEIGHT;
            int footer = height - HeavensDoorPickerMath.FOOTER_FROM_BOTTOM;
            helper.assertTrue(rows == 1 || lastBottom < footer,
                    "at GUI height " + height + " row " + rows + " ends at " + lastBottom + ", under the buttons at "
                            + footer);
            helper.assertTrue(lastBottom + HeavensDoorPickerMath.ROW_STEP >= footer - 1,
                    "at GUI height " + height + " a row more would still fit: " + rows);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void bookTimeCountsDownInSeconds(GameTestHelper helper) {
        helper.assertTrue(HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1000L) == 30L,
                "600 ticks at opening shows " + HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1000L));
        helper.assertTrue(HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1200L) == 20L,
                "ten seconds later shows " + HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1200L));
        helper.assertTrue(HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1599L) == 1L
                        && HeavensDoorPickerMath.remainingSeconds(600L, 1000L, 1700L) == 0L,
                "the last tick or after the end");
        helper.succeed();
    }
}
