package rotp.addons.twoh.client.hud;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * US-D26 (R773f2: with a seven-digit soul count the marks-off sign and the last pips of the corpse showed no tooltip):
 * the core offers a HUD element's tooltip only while the cursor is inside the element's rectangle (HudElement.render),
 * and SoulHud sizes that rectangle to the row it draws, from {@link SoulRowMeasure}. Each case is a row as the HUD
 * draws it and the cursor over the marks-off sign and over the last pip.
 * The follow-up (R773f3 review): an energy bar of the core's (a vampire's blood bar at (81, 28)) moves the row below it,
 * and the hover and the tooltip have to follow it there ({@link SoulRowPlace}), not stay on the element's own place.
 * The second follow-up: the core's skill bar is under the bars too, and a hotbar line of four slots or more reaches the
 * row's column. Its element's own rectangle is never sized, so SoulHud gives the layout the rows the core drew
 * ({@link SoulRowLayout#skillBar}); the row has to stand clear of them and its hover with it.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulRowHoverGameTests {
    /** Where SoulHud puts its element (its constructor). */
    private static final int X = 81;
    private static final int Y = 28;
    private static final int H = SoulRowMeasure.HEIGHT;
    /** The core's elements where it puts them: the blood bar is where every energy bar is, the toggles under it. */
    private static final SoulRowLayout.Box STAMINA = new SoulRowLayout.Box(81, 16, 160, 8);
    private static final SoulRowLayout.Box ENERGY = new SoulRowLayout.Box(81, 28, 160, 8);
    private static final SoulRowLayout.Box TOGGLES = new SoulRowLayout.Box(81, 38, 54, 16);
    /** An energy bar covers down to y 42 with its icon, the toggles down to y 54; the row keeps a pixel clear. */
    private static final int BELOW_ENERGY = 43;
    private static final int BELOW_TOGGLES = 55;
    /** The core's skill bar: PowerHud puts it at (4, 44), its rows are 22 high and a hotbar line starts 8 below the row before. */
    private static final int BAR_X = 4;
    private static final int BAR_Y = 44;
    private static final int SLOT = 20;
    /** The default font's line height, which the core adds to a hotbar line that selects or shows a switch hint. */
    private static final int TEXT = 9;
    /** The first hotbar line covers y 52 to 74, so the row goes to y 75. */
    private static final int BELOW_FIRST_LINE = 75;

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
        SoulRowMeasure row = SoulRowMeasure.of(32, true, true, 0);
        helper.assertValueEqual(X + row.signX(), 175, "the marks-off sign's left edge, as the session saw it");
        helper.assertValueEqual(X + row.pipsX() + CorpsePower.pipX(CorpsePower.PARTS - 1), 168,
                "the last pip's left edge, as the session saw it");
        helper.assertTrue(X + row.width() >= 175 + SoulRowMeasure.SIGN_SIZE,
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
    public static void aVampiresBloodBarMovesTheRowAndItsHoverWithIt(GameTestHelper helper) {
        List<SoulRowLayout.Element> core = List.of(shown("stamina_bar", STAMINA), shown("energy_vampire", ENERGY));
        for (int cw : new int[] {countWidth("42"), countWidth("6,325,026")}) {
            for (int parts : new int[] {0, 61}) {
                SoulRowMeasure row = SoulRowMeasure.of(cw, true, true, parts);
                rowAt(helper, "blood bar, count " + cw + " px, parts " + parts + " px", SoulRowPlace.of(X, Y, row, core),
                        BELOW_ENERGY, 28, 32, 36.99);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void theStandTogglesPushTheRowFurtherDownAndTheHoverFollows(GameTestHelper helper) {
        List<SoulRowLayout.Element> core = List.of(shown("stamina_bar", STAMINA), shown("energy_vampire", ENERGY),
                shown("stand_toggles", TOGGLES));
        List<SoulRowLayout.Element> hidden = List.of(shown("stamina_bar", STAMINA), shown("energy_vampire", ENERGY),
                new SoulRowLayout.Element("stand_toggles", TOGGLES, false));
        for (int cw : new int[] {countWidth("42"), countWidth("6,325,026")}) {
            SoulRowMeasure row = SoulRowMeasure.of(cw, true, true, 61);
            rowAt(helper, "blood bar and toggles, count " + cw + " px", SoulRowPlace.of(X, Y, row, core), BELOW_TOGGLES,
                    28, 32, 36.99, 43, 47, 51.99);
            rowAt(helper, "blood bar and hidden toggles, count " + cw + " px", SoulRowPlace.of(X, Y, row, hidden),
                    BELOW_ENERGY, 28, 32, 36.99);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void everyEnergyBarOfTheCoreMovesTheRowAndItsHover(GameTestHelper helper) {
        SoulRowMeasure row = SoulRowMeasure.of(countWidth("1,250"), true, true, 0);
        for (String name : new String[] {"energy_hamon", "energy_vampire", "energy_zombie", "energy_pillarman"}) {
            rowAt(helper, name, SoulRowPlace.of(X, Y, row, List.of(shown(name, ENERGY))), BELOW_ENERGY, 28, 32, 36.99);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void aRowNothingMovesIsHoveredWhereItHasAlwaysBeen(GameTestHelper helper) {
        SoulRowMeasure row = SoulRowMeasure.of(countWidth("1,250"), true, true, 0);
        rowAt(helper, "no core element at all", SoulRowPlace.of(X, Y, row, List.of()), Y, 43, 47);
        rowAt(helper, "an energy bar that is not shown", SoulRowPlace.of(X, Y, row,
                List.of(new SoulRowLayout.Element("energy_vampire", ENERGY, false))), Y, 43, 47);
        rowAt(helper, "the stamina bar alone", SoulRowPlace.of(X, Y, row, List.of(shown("stamina_bar", STAMINA))), Y, 43, 47);
        rowAt(helper, "the toggles without an energy bar", SoulRowPlace.of(X, Y, row, List.of(shown("stand_toggles", TOGGLES))),
                Y, 43, 47);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void aSkillBarOfFourSlotsOrMoreKeepsTheRowOffItsSlots(GameTestHelper helper) {
        SoulRowMeasure row = SoulRowMeasure.of(countWidth("6,325,026"), true, true, 61);
        for (int keys : new int[] {10, 13, 14, 22}) {
            for (int slots = 1; slots <= 9; slots++) {
                SoulRowLayout.Box line = hotbarLine(8, keys, slots, false);
                List<SoulRowLayout.Element> core = plus(vampireAndToggles(), skillBar(true, line));
                String what = "a line of " + slots + " slots, keys " + keys + " px wide, ending at x " + (line.x() + line.w());
                // the line is in the row's way only when it reaches the row's column
                if (line.x() + line.w() > X) {
                    rowAt(helper, what, SoulRowPlace.of(X, Y, row, core), BELOW_FIRST_LINE,
                            28, 32, 36.99, 43, 47, 51.99, 52, 60, 73.99, 55, 59, 63.99);
                } else {
                    rowAt(helper, what, SoulRowPlace.of(X, Y, row, core), BELOW_TOGGLES, 28, 32, 36.99, 43, 47, 51.99);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void aTallSkillBarIsClearedWholeAndTheHoverFollows(GameTestHelper helper) {
        SoulRowMeasure row = SoulRowMeasure.of(countWidth("1,250"), true, true, 0);
        // the core's prepare stacks a bind row (y 0) and two hotbar lines (y 30 and 60) under the bar
        List<SoulRowLayout.Element> all = plus(vampireAndToggles(), skillBar(true, bindRow(0, 10, 4),
                hotbarLine(30, 10, 5, false), hotbarLine(60, 10, 4, false)));
        rowAt(helper, "a bind row and two lines, each reaching the row", SoulRowPlace.of(X, Y, row, all), 127,
                28, 32, 36.99, 43, 47, 51.99, 50, 60, 68, 80, 90, 100, 110, 120, 126.99);
        // a last line of three slots ends at x 78, short of the row's column: it is not in the way
        List<SoulRowLayout.Element> shortLast = plus(vampireAndToggles(), skillBar(true, bindRow(0, 10, 4),
                hotbarLine(30, 10, 5, false), hotbarLine(60, 10, 3, false)));
        rowAt(helper, "a bind row and two lines, the last short of the row", SoulRowPlace.of(X, Y, row, shortLast), 97,
                28, 32, 36.99, 43, 47, 51.99, 50, 60, 68, 80, 90);
        // a line that selects or shows its switch hint is the text's height and two pixels taller
        List<SoulRowLayout.Element> hint = plus(vampireAndToggles(), skillBar(true, hotbarLine(8, 10, 5, true)));
        rowAt(helper, "a line with its switch hint", SoulRowPlace.of(X, Y, row, hint), 86,
                28, 32, 36.99, 43, 47, 51.99, 52, 60, 75, 80, 84.99);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void aSkillBarNobodySeesLeavesTheRowWhereItWas(GameTestHelper helper) {
        SoulRowMeasure row = SoulRowMeasure.of(countWidth("1,250"), true, true, 0);
        SoulRowLayout.Box line = hotbarLine(8, 10, 5, false);
        rowAt(helper, "a skill bar that is not shown", SoulRowPlace.of(X, Y, row,
                plus(vampireAndToggles(), skillBar(false, line))), BELOW_TOGGLES, 28, 32, 36.99, 43, 47, 51.99);
        rowAt(helper, "a skill bar the core has not drawn lately", SoulRowPlace.of(X, Y, row,
                plus(vampireAndToggles(), skillBar(true))), BELOW_TOGGLES, 28, 32, 36.99, 43, 47, 51.99);
        rowAt(helper, "a skill bar without an energy bar", SoulRowPlace.of(X, Y, row,
                plus(List.of(shown("stand_toggles", TOGGLES)), skillBar(true, line))), Y, 43, 47, 52, 60, 73.99);
        rowAt(helper, "a skill bar with an energy bar nobody sees", SoulRowPlace.of(X, Y, row,
                plus(List.of(new SoulRowLayout.Element("energy_vampire", ENERGY, false)), skillBar(true, line))), Y,
                43, 47, 52, 60, 73.99);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_soul_row_hover")
    public static void spinsEnergyBarMovesTheRowBelowItsBarAndLabel(GameTestHelper helper) {
        String problem = spinRowProblem();
        helper.assertTrue(problem == null, problem);
        helper.succeed();
    }

    /**
     * The live check of R774: with Spin's power the row (souls, price, "hold to cast") was drawn over its energy bar and
     * its "100 / 100". Spin's element is rotp_spin_energy at (81, 28, 92 x 10) with the label to its right. The 640 x 400
     * window at GUI scale 5 is the last case: the stamina bar, an energy bar, Spin, the toggles and a hotbar line shown.
     * Null when every row stands where it should and clear of everything shown.
     */
    static String spinRowProblem() {
        SoulRowLayout.Box bar = new SoulRowLayout.Box(81, 28, 92, 10);
        SoulRowLayout.Box spinBox = SoulRowLayout.spinExtent(bar, 45);
        if (spinBox.x() != 81 || spinBox.y() != 28 || spinBox.w() != 92 + 4 + 45 || spinBox.h() != 10) {
            return "Spin's drawn extent is not its bar and its label: " + spinBox;
        }
        SoulRowLayout.Element spin = shown("rotp_spin_energy", spinBox);
        SoulRowLayout.Element hiddenSpin = new SoulRowLayout.Element("rotp_spin_energy", spinBox, false);
        List<SoulRowLayout.Element> blood = List.of(shown("stamina_bar", STAMINA), shown("energy_vampire", ENERGY));
        SoulRowMeasure row = SoulRowMeasure.of(countWidth("1,250"), true, true, 61);
        Object[][] cases = {
                {"Spin alone", List.of(spin), 39},
                {"Spin and the toggles", List.of(spin, shown("stand_toggles", TOGGLES)), BELOW_TOGGLES},
                {"Spin that is not shown", List.of(hiddenSpin), Y},
                {"Spin and an energy bar", plus(blood, List.of(spin)), BELOW_ENERGY},
                {"Spin, an energy bar and the toggles", plus(plus(blood, List.of(spin)),
                        List.of(shown("stand_toggles", TOGGLES))), BELOW_TOGGLES},
                {"Spin, an energy bar, the toggles and a hotbar line of five", plus(plus(plus(blood, List.of(spin)),
                        List.of(shown("stand_toggles", TOGGLES))), skillBar(true, hotbarLine(8, 10, 5, false))),
                        BELOW_FIRST_LINE}};
        for (Object[] c : cases) {
            @SuppressWarnings("unchecked")
            List<SoulRowLayout.Element> core = (List<SoulRowLayout.Element>) c[1];
            int y = SoulRowPlace.of(X, Y, row, core).y();
            if (y != (int) c[2]) {
                return c[0] + ": the row's top is " + y + ", not " + c[2];
            }
            SoulRowLayout.Box at = new SoulRowLayout.Box(X, y, row.width(), H);
            for (SoulRowLayout.Element e : core) {
                if (e.shown() && at.overlaps(SoulRowLayout.covered(e))) {
                    return c[0] + ": the row at y " + y + " is over " + e.name() + " " + SoulRowLayout.covered(e);
                }
            }
        }
        return null;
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

    private static SoulRowLayout.Element shown(String name, SoulRowLayout.Box box) {
        return new SoulRowLayout.Element(name, box, true);
    }

    /** The core's elements of a vampire with the Stand out: the bars and the toggles. */
    private static List<SoulRowLayout.Element> vampireAndToggles() {
        return List.of(shown("stamina_bar", STAMINA), shown("energy_vampire", ENERGY), shown("stand_toggles", TOGGLES));
    }

    private static List<SoulRowLayout.Element> plus(List<SoulRowLayout.Element> core, List<SoulRowLayout.Element> more) {
        List<SoulRowLayout.Element> all = new ArrayList<>(core);
        all.addAll(more);
        return all;
    }

    /** The skill bar as SoulHud gives it to the layout: the rows the core drew. */
    private static List<SoulRowLayout.Element> skillBar(boolean shown, SoulRowLayout.Box... rows) {
        return SoulRowLayout.skillBar(shown, List.of(rows));
    }

    /** What the core's barBounds gives for a hotbar line y pixels under the bar: the keys' width and the slots it has. */
    private static SoulRowLayout.Box hotbarLine(int y, int keys, int slots, boolean hint) {
        return new SoulRowLayout.Box(BAR_X, BAR_Y + y, keys + slots * SLOT + 4, SLOT + 2 + (hint ? TEXT + 2 : 0));
    }

    /** ...and for a bind row. */
    private static SoulRowLayout.Box bindRow(int y, int keys, int slots) {
        return new SoulRowLayout.Box(BAR_X, BAR_Y + y, keys + slots * SLOT + 2, SLOT + 2);
    }

    /**
     * The row as placed: its top is where the core's bars leave it, the cursor hovers it across its own rectangle and
     * nowhere else, and the sign and the pips are found where they are drawn. {@code elsewhere} are rows (y) where the
     * element's own place or another element of the core is, over which the row must not answer.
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
