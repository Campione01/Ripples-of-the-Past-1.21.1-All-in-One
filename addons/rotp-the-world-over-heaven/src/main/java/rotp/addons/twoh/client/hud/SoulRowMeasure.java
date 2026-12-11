package rotp.addons.twoh.client.hud;

/**
 * Where the parts of the soul row sit, from the widths of what it shows, in pixels from the row's left edge. The HUD
 * draws from these numbers, sizes its element to {@link #width()} and finds the part under the cursor with
 * {@link #hitAt}: the core offers a tooltip only inside the element's rectangle, and the row grows with the count
 * (US-D26: the rectangle stayed the 80 pixels it was built with, so from seven digits of souls the last pips and the
 * marks-off sign lay outside it and showed nothing). Pure.
 */
public record SoulRowMeasure(int width, int pipsX, int signX, int partsX) {
    public static final int HEIGHT = 9;
    /** The soul glyph and the gap after it, in front of the count. */
    static final int COUNT_X = 11;
    private static final int GAP = 4;
    /** The marks-off sign is 9 x 9; what follows it starts two pixels after. */
    static final int SIGN_SIZE = 9;
    private static final int SIGN_SLOT = 11;

    /** What the cursor is over inside the row, for its tooltip; the count and the rest show the souls'. */
    public enum Hit { NONE, PIPS, SIGN }

    /**
     * The row for a count of {@code countWidth} pixels, with the corpse pips and the marks-off sign when shown, and
     * {@code partsWidth} pixels of what follows them (the change, the armed or waiting overwrites). -1 offsets: not shown.
     */
    public static SoulRowMeasure of(int countWidth, boolean pips, boolean sign, int partsWidth) {
        int x = COUNT_X + countWidth + GAP;
        int pipsX = -1;
        if (pips) {
            pipsX = x;
            x += CorpsePower.WIDTH + GAP;
        }
        int signX = -1;
        if (sign) {
            signX = x;
            x += SIGN_SLOT;
        }
        return new SoulRowMeasure(x + partsWidth, pipsX, signX, x);
    }

    /** The sign, or the pips, under a point given in pixels from the row's top left; each takes a pixel's margin. */
    public Hit hitAt(double dx, double dy) {
        if (dy < 0 || dy >= HEIGHT) {
            return Hit.NONE;
        }
        if (signX >= 0 && dx >= signX - 1 && dx < signX + SIGN_SIZE + 1) {
            return Hit.SIGN;
        }
        if (pipsX >= 0 && dx >= pipsX - 1 && dx < pipsX + CorpsePower.WIDTH + 1) {
            return Hit.PIPS;
        }
        return Hit.NONE;
    }
}
