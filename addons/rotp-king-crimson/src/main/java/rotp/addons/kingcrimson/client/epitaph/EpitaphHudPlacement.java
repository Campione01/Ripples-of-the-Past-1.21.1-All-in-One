package rotp.addons.kingcrimson.client.epitaph;

/**
 * Where Epitaph's HUD draws clear of vanilla's: the notice under the boss bars the last frame drew (NeoForge's per-bar
 * event fires as they draw), the countdown under the crosshair's attack indicator, which spans 9 to 25 below the
 * screen's middle.
 */
public final class EpitaphHudPlacement {
    public static final int NOTICE_TOP = 12;
    /** A boss bar's height under the y NeoForge reports. */
    public static final int BOSS_BAR_HEIGHT = 5;
    public static final int ATTACK_INDICATOR_BOTTOM = 25;
    public static final int ICON_SIZE = 12;
    /** The countdown's text line under the screen's middle; its icon starts 2 above it. */
    public static final int COUNTDOWN_BELOW_MIDDLE = ATTACK_INDICATOR_BOTTOM + 5;

    private static int frameBossBottom;
    private static int lastBossBottom;

    private EpitaphHudPlacement() {}

    public static void startFrame() {
        lastBossBottom = frameBossBottom;
        frameBossBottom = 0;
    }

    public static void bossBar(int y) {
        frameBossBottom = Math.max(frameBossBottom, y + BOSS_BAR_HEIGHT);
    }

    public static int bossBarsBottom() {
        return lastBossBottom;
    }

    public static int noticeTop(int bossBarsBottom) {
        return Math.max(NOTICE_TOP, bossBarsBottom + 4);
    }

    public static int countdownTop(int guiHeight) {
        return guiHeight / 2 + COUNTDOWN_BELOW_MIDDLE;
    }
}
