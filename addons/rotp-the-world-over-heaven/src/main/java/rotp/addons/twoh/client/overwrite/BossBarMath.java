package rotp.addons.twoh.client.overwrite;

/**
 * The numbers of the overtime and process boss bars (owner, 2026-11-26: the HUD in the vanilla way), kept free of
 * rendering so they can be checked on their own. A doubling kind's bar empties toward the next doubling; a flat one
 * toward its cap. Notches use vanilla's overlays only where one divides the span evenly.
 */
public final class BossBarMath {
    /** Vanilla's notched overlays, most segments first. */
    static final int[] NOTCHES = {20, 12, 10, 6};

    private BossBarMath() {}

    /** Whole seconds since a line arrived (it counts down on the client between updates). */
    public static int elapsed(long receivedAt, long now) {
        return (int) Math.max(0, (now - receivedAt) / 20);
    }

    public static int remaining(int secondsThen, int elapsed) {
        return Math.max(0, secondsThen - elapsed);
    }

    /** A doubling kind: the share of the period still to go before the price doubles. */
    public static float doublingProgress(int toDoublingNow, int period) {
        if (period <= 0) {
            return 0F;
        }
        return Math.max(0F, Math.min(1F, toDoublingNow / (float) period));
    }

    /** A flat kind: the share of its whole span (seconds in plus seconds left, as last sent) still to go. */
    public static float flatProgress(int leftNow, int secondsIn, int secondsLeft) {
        int total = secondsIn + secondsLeft;
        if (total <= 0) {
            return 0F;
        }
        return Math.max(0F, Math.min(1F, leftNow / (float) total));
    }

    /** The notched overlay for a span in seconds: the most segments that split it evenly, or 0 for none. */
    public static int notches(int seconds) {
        if (seconds <= 0) {
            return 0;
        }
        for (int n : NOTCHES) {
            if (seconds % n == 0) {
                return n;
            }
        }
        return 0;
    }

    /** The width of vanilla's progress sprite for a share, as BossHealthOverlay draws it. */
    public static int progressWidth(float progress) {
        return Math.max(0, Math.min(182, (int) (progress * 183.0F)));
    }

    /** Gui.renderEffects: an icon is 25 apart from the right edge, the beneficial row on top, the others under it. */
    static final int ICON_STEP = 25;
    static final int ICON_ROW = 26;
    /** A bar's title sits this far above the bar. */
    static final int TITLE_ABOVE = 9;

    /**
     * Where a bar whose title or bar ends at {@code right} goes so that neither it nor its title runs under the status
     * effect icons at the top right (final acceptance G6-D10: eleven corpse effects reached under a realm overtime
     * title): {@code y} as it is when the icons leave that span free, else just under the lowest row that reaches it.
     */
    public static int belowIcons(int y, int right, int guiWidth, int beneficial, int harmful) {
        int out = y;
        if (beneficial > 0 && right > guiWidth - ICON_STEP * beneficial) {
            out = Math.max(out, ICON_ROW + TITLE_ABOVE);
        }
        if (harmful > 0 && right > guiWidth - ICON_STEP * harmful) {
            out = Math.max(out, 2 * ICON_ROW + TITLE_ABOVE);
        }
        return out;
    }

    /** Vanilla stops adding bars at a third of the screen's height. */
    public static boolean fits(int y, int screenHeight) {
        return y < screenHeight / 3;
    }
}
