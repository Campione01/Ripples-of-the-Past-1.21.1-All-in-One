package rotp.addons.killerqueen.client.btd;

/**
 * Where the host HUD draws: the eye under the boss bars the last frame drew, the identity title under the eye and no
 * wider than the screen. The boss bars come from NeoForge's per-bar event, which fires after this layer in a frame.
 */
public final class BtdHudPlacement {
    public static final float EYE = 32.0F;
    public static final float EYE_TOP = 4.0F;
    /** A boss bar's height under the y NeoForge reports. */
    public static final int BOSS_BAR_HEIGHT = 5;
    public static final float IDENTITY_SCALE = 2.0F;
    public static final float IDENTITY_MIN_SCALE = 0.5F;
    public static final int IDENTITY_MARGIN = 8;

    private static int frameBossBottom;
    private static int lastBossBottom;

    private BtdHudPlacement() {}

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

    public static float eyeTop(int bossBarsBottom) {
        return Math.max(EYE_TOP, bossBarsBottom + EYE_TOP);
    }

    public static float identityScale(int textWidth, int guiWidth) {
        if (textWidth <= 0) {
            return IDENTITY_SCALE;
        }
        float fit = (guiWidth - 2.0F * IDENTITY_MARGIN) / textWidth;
        return Math.max(IDENTITY_MIN_SCALE, Math.min(IDENTITY_SCALE, fit));
    }

    public static float identityTop(int guiHeight, int bossBarsBottom) {
        return Math.max(guiHeight * 0.28F, eyeTop(bossBarsBottom) + EYE + 6.0F);
    }
}
