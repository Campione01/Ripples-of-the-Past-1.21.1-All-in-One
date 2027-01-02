package rotp.addons.twoh.client.hud;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * US-D26 (R773f2: with a seven-digit soul count the marks-off sign and the last pips of the corpse showed no tooltip):
 * the core offers a HUD element's tooltip only while the cursor is inside the element's rectangle (HudElement.render),
 * and SoulHud sizes that rectangle to the row it draws, from {@link SoulRowMeasure}. Each case is a row as the HUD
 * draws it and the cursor over the marks-off sign and over the last pip. Where the row goes is the core's HUD layout's
 * call now (its stacks are tested in the core); TwohSourceContract checks that a row the player moved is hovered where
 * it is drawn.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulRowHoverGameTests {
    /** Where SoulHud puts its element (its constructor). */
    private static final int X = 81;
    private static final int Y = 28;
    private static final int H = SoulRowMeasure.HEIGHT;

    private SoulRowHoverGameTests() {}

    /** HudElement.render's own test for a hover. */
    private record Rect(int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && py >= y && px < x + w && py < y + h;
        }
    }

    /** The default font: a digit is six pixels with its spacing, a comma three. */
    private static int countWidth(String souls) {
        int w = 0;
        for (char c : souls.toCharArray()) {
            w += c == ',' ? 3 : 6;
        }
        return w;
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void aTwoDigitCountShowsTheSignAndPipsTooltips(GameTestHelper helper) {
        for (int parts : new int[] {0, 61}) {
            check(helper, "42 souls, " + parts + " px of parts", countWidth("42"), parts);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void aSevenDigitCountShowsTheSignAndPipsTooltips(GameTestHelper helper) {
        for (int parts : new int[] {0, 61}) {
            check(helper, "6,325,026 souls, " + parts + " px of parts", countWidth("6,325,026"), parts);
            // the R773f2 session's font drew that count 32 pixels wide
            check(helper, "6,325,026 souls in the narrow font, " + parts + " px of parts", 32, parts);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void theRowIsWhereThePlayerSawItInR773f2(GameTestHelper helper) {
        // four pixels further right than that session saw them: the Corpse has an eleventh part since R778
        SoulRowMeasure row = SoulRowMeasure.of(32, true, true, 0);
        helper.assertValueEqual(X + row.signX(), 179, "the marks-off sign's left edge");
        helper.assertValueEqual(X + row.pipsX() + CorpsePower.pipX(CorpsePower.PARTS - 1), 172, "the last pip's left edge");
        helper.assertTrue(X + row.width() >= 179 + SoulRowMeasure.SIGN_SIZE,
                "the row ends before its own sign: " + row);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void aRowWithoutPipsOrWithoutTheSignKeepsOnlyWhatIsThere(GameTestHelper helper) {
        for (int cw : new int[] {countWidth("42"), countWidth("6,325,026")}) {
            SoulRowMeasure noPips = SoulRowMeasure.of(cw, false, true, 0);
            Rect element = new Rect(X, Y, noPips.width(), H);
            double signMid = X + noPips.signX() + 4;
            helper.assertTrue(element.contains(signMid, Y + 4)
                            && noPips.hitAt(signMid - X, 4) == SoulRowMeasure.Hit.SIGN,
                    "without the corpse the sign was not hoverable at count width " + cw);
            SoulRowMeasure noSign = SoulRowMeasure.of(cw, true, false, 0);
            Rect pipsOnly = new Rect(X, Y, noSign.width(), H);
            double lastPip = X + noSign.pipsX() + CorpsePower.pipX(CorpsePower.PARTS - 1) + 1;
            helper.assertTrue(pipsOnly.contains(lastPip, Y + 4)
                            && noSign.hitAt(lastPip - X, 4) == SoulRowMeasure.Hit.PIPS,
                    "with marking on the last pip was not hoverable at count width " + cw);
            helper.assertTrue(noSign.hitAt(noSign.width() - 1, 4) == SoulRowMeasure.Hit.NONE,
                    "a row with no sign named a sign at its end at count width " + cw);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void theRowKeepsTheLayoutItHadBeforeItWasMeasured(GameTestHelper helper) {
        for (int cw : new int[] {0, 12, 32, 48}) {
            for (boolean pips : new boolean[] {true, false}) {
                for (boolean sign : new boolean[] {true, false}) {
                    for (int parts : new int[] {0, 61}) {
                        SoulRowMeasure row = SoulRowMeasure.of(cw, pips, sign, parts);
                        String what = "count " + cw + " px, pips " + pips + ", sign " + sign + ", parts " + parts + ": " + row;
                        int pipsAt = 11 + cw + 4;
                        int signAt = pipsAt + (pips ? CorpsePower.WIDTH + 4 : 0);
                        helper.assertValueEqual(row.pipsX(), pips ? pipsAt : -1, "pips offset, " + what);
                        helper.assertValueEqual(row.signX(), sign ? signAt : -1, "sign offset, " + what);
                        helper.assertValueEqual(row.partsX(), signAt + (sign ? 11 : 0), "parts offset, " + what);
                        helper.assertValueEqual(row.width(), signAt + (sign ? 11 : 0) + parts, "row width, " + what);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void aRowIsHoveredWhereItIsDrawn(GameTestHelper helper) {
        SoulRowMeasure row = SoulRowMeasure.of(countWidth("1,250"), true, true, 0);
        rowAt(helper, "the row at its own place", new SoulRowPlace(X, Y, row), Y, 43, 47);
        helper.succeed();
    }

    private static void check(GameTestHelper helper, String label, int countWidth, int partsWidth) {
        SoulRowMeasure row = SoulRowMeasure.of(countWidth, true, true, partsWidth);
        Rect element = new Rect(X, Y, row.width(), H);
        int signX = X + row.signX();
        for (int dx = -1; dx <= SoulRowMeasure.SIGN_SIZE; dx++) {
            over(helper, label + ": marks-off sign, column " + dx, row, element, signX + dx, Y + 4, SoulRowMeasure.Hit.SIGN);
        }
        over(helper, label + ": sign's last fraction", row, element, signX + SoulRowMeasure.SIGN_SIZE + 0.99, Y + 4,
                SoulRowMeasure.Hit.SIGN);
        over(helper, label + ": sign's top row", row, element, signX + 4, Y, SoulRowMeasure.Hit.SIGN);
        over(helper, label + ": sign's bottom row", row, element, signX + 4, Y + H - 0.01, SoulRowMeasure.Hit.SIGN);
        int pipsX = X + row.pipsX();
        int lastPip = pipsX + CorpsePower.pipX(CorpsePower.PARTS - 1);
        for (int dx = 0; dx < CorpsePower.PIP; dx++) {
            over(helper, label + ": last pip, column " + dx, row, element, lastPip + dx, Y + 4, SoulRowMeasure.Hit.PIPS);
        }
        over(helper, label + ": first pip", row, element, pipsX, Y + 4, SoulRowMeasure.Hit.PIPS);
        over(helper, label + ": pips' right margin", row, element, pipsX + CorpsePower.WIDTH, Y + 4,
                SoulRowMeasure.Hit.PIPS);
        over(helper, label + ": the count", row, element, X + SoulRowMeasure.COUNT_X + 1, Y + 4, SoulRowMeasure.Hit.NONE);
        if (partsWidth > 0) {
            over(helper, label + ": the last of the parts", row, element, X + row.width() - 1, Y + 4, SoulRowMeasure.Hit.NONE);
        }
        over(helper, label + ": the gap between pips and sign", row, element, pipsX + CorpsePower.WIDTH + 2, Y + 4,
                SoulRowMeasure.Hit.NONE);
        helper.assertTrue(element.contains(X + row.width() - 1, Y + 4) && !element.contains(X + row.width(), Y + 4),
                label + ": the element is not as wide as the row: " + row);
        helper.assertTrue(row.hitAt(signX - X + 4, -0.5) == SoulRowMeasure.Hit.NONE
                        && row.hitAt(signX - X + 4, H) == SoulRowMeasure.Hit.NONE,
                label + ": the sign answered above or below the row");
    }

    private static void over(GameTestHelper helper, String what, SoulRowMeasure row, Rect element, double mx, double my,
            SoulRowMeasure.Hit expected) {
        helper.assertTrue(element.contains(mx, my),
                "US-D26: " + what + " (" + mx + ", " + my + ") is outside the element's rectangle " + element
                        + " for the row " + row);
        SoulRowMeasure.Hit hit = row.hitAt(mx - X, my - Y);
        helper.assertTrue(hit == expected, "US-D26: " + what + " (" + mx + ", " + my + ") shows " + hit + ", not " + expected
                + ", for the row " + row);
    }

    /**
     * The row as placed: its top is {@code top}, the cursor hovers it across its own rectangle and nowhere else, and the
     * sign and the pips are found where they are drawn. {@code elsewhere} are rows (y) off the row, over which it must
     * not answer.
     */
    private static void rowAt(GameTestHelper helper, String what, SoulRowPlace place, int top, double... elsewhere) {
        helper.assertValueEqual(place.y(), top, "US-D26: the row's top, " + what);
        helper.assertValueEqual(place.x(), X, "US-D26: the row's left edge, " + what);
        SoulRowMeasure row = place.row();
        double signMid = X + row.signX() + 4;
        double lastPip = X + row.pipsX() + CorpsePower.pipX(CorpsePower.PARTS - 1) + 1;
        double count = X + SoulRowMeasure.COUNT_X + 1;
        at(helper, what + ": the sign", place, signMid, top + 4, true, SoulRowMeasure.Hit.SIGN);
        at(helper, what + ": the last pip", place, lastPip, top + 4, true, SoulRowMeasure.Hit.PIPS);
        at(helper, what + ": the count", place, count, top + 4, true, SoulRowMeasure.Hit.NONE);
        at(helper, what + ": the top edge", place, count, top, true, SoulRowMeasure.Hit.NONE);
        at(helper, what + ": the bottom edge", place, count, top + H - 0.01, true, SoulRowMeasure.Hit.NONE);
        at(helper, what + ": a hair above the row", place, signMid, top - 0.01, false, SoulRowMeasure.Hit.NONE);
        at(helper, what + ": the pixel under the row", place, signMid, top + H, false, SoulRowMeasure.Hit.NONE);
        at(helper, what + ": the first column", place, X, top + 4, true, SoulRowMeasure.Hit.NONE);
        at(helper, what + ": the column before the row", place, X - 0.01, top + 4, false, SoulRowMeasure.Hit.NONE);
        at(helper, what + ": the last column", place, X + row.width() - 0.01, top + 4, true, SoulRowMeasure.Hit.NONE);
        at(helper, what + ": the column after the row", place, X + row.width(), top + 4, false, SoulRowMeasure.Hit.NONE);
        for (double y : elsewhere) {
            at(helper, what + ": over the sign's column at y " + y, place, signMid, y, false, SoulRowMeasure.Hit.NONE);
            at(helper, what + ": over the count's column at y " + y, place, count, y, false, SoulRowMeasure.Hit.NONE);
        }
    }

    /** The core's hover test on the place the row is drawn, and what the row shows under the cursor there. */
    private static void at(GameTestHelper helper, String what, SoulRowPlace place, double mx, double my, boolean hovered,
            SoulRowMeasure.Hit hit) {
        helper.assertTrue(place.contains(mx, my) == hovered, "US-D26: " + what + " (" + mx + ", " + my + ") is "
                + (hovered ? "outside" : "inside") + " the row placed at " + place);
        SoulRowMeasure.Hit found = place.hitAt(mx, my);
        helper.assertTrue(found == hit, "US-D26: " + what + " (" + mx + ", " + my + ") shows " + found + ", not " + hit
                + ", for the row placed at " + place);
    }
}
