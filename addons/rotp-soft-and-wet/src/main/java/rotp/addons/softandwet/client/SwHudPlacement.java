package rotp.addons.softandwet.client;

/**
 * Where Soft and Wet's HUD goes, free of client classes for SoftAndWetPureTest. The shooting meters flank the crosshair
 * on its middle line, heat to the left and Explosive Spin to the right, each with its mark at the outer end: clear of
 * the core's windup (on the crosshair) and of vanilla's attack indicator (under it). The plundered tiles go under the
 * vanilla effect rows that are showing.
 */
public final class SwHudPlacement {
    public static final int CROSSHAIR = 15;
    public static final int GAP = 4;
    public static final int BAR_HEIGHT = 5;
    public static final int MARK = 8;
    public static final int MARK_GAP = 2;
    /** Vanilla's effect rows: 24-pixel tiles, the harmful row 26 under the beneficial one, 15 lower in a demo. */
    public static final int EFFECT_ROW = 26;
    public static final int EFFECT_TOP = 1;
    public static final int DEMO_OFFSET = 15;

    private SwHudPlacement() {}

    private static int crosshairLeft(int guiWidth) {
        return (guiWidth - CROSSHAIR) / 2;
    }

    public static int barTop(int guiHeight) {
        return (guiHeight - CROSSHAIR) / 2 + (CROSSHAIR - BAR_HEIGHT) / 2;
    }

    public static int heatLeft(int guiWidth, int length) {
        return crosshairLeft(guiWidth) - GAP - length;
    }

    public static int spinLeft(int guiWidth) {
        return crosshairLeft(guiWidth) + CROSSHAIR + GAP;
    }

    public static int heatMarkLeft(int guiWidth, int length) {
        return heatLeft(guiWidth, length) - MARK_GAP - MARK;
    }

    public static int spinMarkLeft(int guiWidth, int length) {
        return spinLeft(guiWidth) + length + MARK_GAP;
    }

    public static int plunderedTop(boolean beneficialShown, boolean harmfulShown, boolean demo) {
        int top = EFFECT_TOP + (demo ? DEMO_OFFSET : 0);
        return top + (harmfulShown ? 2 * EFFECT_ROW : beneficialShown ? EFFECT_ROW : 0);
    }
}
