package rotp.core.client.ui.screen_jojomenu;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where Choose Lifeform's parts go in the Hamon window: the points and the chosen one on the first line, the long bar
 * under it, the grid of slots with its scroll bar, and the bottom row (the search, the grid and list buttons, the birth
 * order slots). The grid takes as many columns as the window has room for, centred with its bar.
 */
public record GoldExperienceChooseLifeformLayout(Box window, Box inside, int barX, int barY, int barUnits, int textY,
        int gridLeft, int gridTop, int gridBottom, int columns, int scrollX, int bottomY, int searchWidth, int viewX,
        int birthX, int birthWidth) {
    public static final int PITCH = HamonLayout.SLOT_PITCH;
    public static final int SLOT = HamonLayout.SLOT;
    /** A group's heading line: the mod's name, or the genes' count. */
    public static final int HEADING = 12;
    public static final int CONTROL = 20;
    public static final int GAP = 4;
    public static final int VIEW_BUTTONS = 2 * CONTROL + 2;
    /** The birth order button: wide beside a long bar, narrow beside a short one; two half slots at least so wide each. */
    public static final int BIRTH_WIDE = 105;
    public static final int BIRTH_NARROW = 70;
    public static final int BIRTH_SLOT_WIDE = 60;
    public static final int BIRTH_SLOT_NARROW = 44;
    public static final int NARROW_BAR = 250;
    /** The bar's text above it, the bar, and the grid's top, from the inside's top. */
    public static final int TEXT_Y = 5;
    public static final int BAR_Y = 16;
    public static final int GRID_Y = 28;
    /** The strip's two-state toggle: two cells of the grid. */
    public static final int TOGGLE_CELLS = 2;

    public static GoldExperienceChooseLifeformLayout forScreen(int screenWidth, int screenHeight, int birthSlots) {
        Box window = HamonLayout.window(screenWidth, screenHeight);
        Box inside = window.inside();
        int units = HamonLayout.barUnitsFor(inside.width() - 16);
        int barLength = HamonLayout.barLength(units);
        int barX = inside.x() + (inside.width() - barLength) / 2;
        int columns = Math.max(TOGGLE_CELLS + 1, (inside.width() - 24) / PITCH);
        int gridWidth = columns * PITCH - 2;
        int block = gridWidth + GAP + HamonLayout.SCROLL_BAR_WIDTH;
        int gridLeft = inside.x() + (inside.width() - block) / 2;
        int bottomY = inside.bottom() - 26;
        boolean narrow = barLength < NARROW_BAR;
        int birth = birthSlots <= 0 ? 0 : Math.max(birthSlots * ((narrow ? BIRTH_SLOT_NARROW : BIRTH_SLOT_WIDE) + 2) - 2,
                narrow ? BIRTH_NARROW : BIRTH_WIDE);
        int search = barLength - VIEW_BUTTONS - GAP - (birth > 0 ? birth + GAP : 0);
        int viewX = barX + search + GAP;
        int birthX = viewX + VIEW_BUTTONS + GAP;
        return new GoldExperienceChooseLifeformLayout(window, inside, barX, inside.y() + BAR_Y, units,
                inside.y() + TEXT_Y, gridLeft, inside.y() + GRID_Y, bottomY - GAP, columns,
                gridLeft + gridWidth + GAP, bottomY, search, viewX, birth > 0 ? birthX : 0,
                birth > 0 ? barX + barLength - birthX : 0);
    }

    public int barLength() {
        return HamonLayout.barLength(barUnits);
    }

    public int barRight() {
        return barX + barLength();
    }

    /** The slots' width: a list row is as wide. */
    public int gridWidth() {
        return columns * PITCH - 2;
    }

    public int viewport() {
        return gridBottom - gridTop;
    }

    /** The left of birth slot {@code index} of {@code count}: they share the birth button's room, 2 apart. */
    public int birthSlotX(int index, int count) {
        return birthX + index * ((birthWidth + 2) / count);
    }

    public int birthSlotWidth(int index, int count) {
        int each = (birthWidth + 2) / count;
        return index == count - 1 ? birthWidth - index * each : each - 2;
    }

    /** Whether a birth slot starts its label with "Birth:" (創生後：): only a slot alone on the row. */
    public static boolean slotSaysBirth(int slots) {
        return slots < 2;
    }
}
