package rotp.addons.lonesomeme.client;

/**
 * The rules of Oh! Lonesome Me's HUD and clicks apart from drawing: the rope gauge only while a rope is out, on the
 * hotbar's row right of the hotbar and its attack indicator, under the subtitles; the Arm View line on each change and
 * before the action bar fades; the detached arm takes attack and use, not pick-block.
 */
public final class LonesomeHudRules {
    public static final int GAUGE_WIDTH = 100;
    /** Right of the hotbar (91 from the middle) and the attack indicator it may have beside it. */
    public static final int RIGHT_OF_MIDDLE = 91 + 6 + 18 + 6;
    public static final int EDGE = 4;
    /** Vanilla's subtitles end 30 above the bottom; the label and the bar stay under that line. */
    public static final int SUBTITLES_BOTTOM_FROM_BOTTOM = 30;
    public static final int LABEL_FROM_BOTTOM = 22;
    public static final int BAR_FROM_BOTTOM = 11;
    public static final int REPEAT_TICKS = 40;

    private LonesomeHudRules() {}

    public static boolean gaugeShown(boolean ownsStand, boolean ropeOut) {
        return ownsStand && ropeOut;
    }

    public static int gaugeLeft(int guiWidth) {
        return guiWidth / 2 + RIGHT_OF_MIDDLE;
    }

    public static int gaugeWidth(int guiWidth) {
        return Math.max(0, Math.min(GAUGE_WIDTH, guiWidth - EDGE - gaugeLeft(guiWidth)));
    }

    public static boolean cancelsClick(boolean cannotMove, boolean armOut, boolean pickBlock) {
        return cannotMove || armOut && !pickBlock;
    }

    public static boolean showArmView(boolean before, boolean now, int ticksSinceShown) {
        return now && (!before || ticksSinceShown >= REPEAT_TICKS);
    }
}
