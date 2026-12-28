package rotp.addons.killerqueen.client.btd;

import rotp.core.client.ui.hud_layout.HudBox;

/**
 * Where the host HUD draws by default: the eye at the top of the screen, beside the Stand toggles' row where it would lie
 * on it, the identity title under the eye and no wider than the screen. The core's top-centre stack moves both under the
 * boss bars and the rows packed under them.
 */
public final class BtdHudPlacement {
    public static final float EYE = 32.0F;
    public static final float EYE_TOP = 4.0F;
    public static final float IDENTITY_SCALE = 2.0F;
    public static final float IDENTITY_MIN_SCALE = 0.5F;
    public static final int IDENTITY_MARGIN = 8;
    /** The eye's gap to the toggles' row beside it: the core's top-centre stack's. */
    public static final int EYE_GAP = 4;

    private BtdHudPlacement() {}

    /**
     * The eye's default box: centred at the top, or right of the Stand toggles' row ({@code toggles}) by the gap where
     * centred it would lie on the row or within the gap of it (the R775 look on a screen 522 to 639 or 650 to 831 wide).
     * The row comes for two seconds when a toggle flips: the eye on it went down under it and back up each time; beside
     * it, it stays.
     */
    public static HudBox eyeBox(int guiWidth, HudBox toggles) {
        int size = (int) EYE;
        int x = guiWidth / 2 - size / 2;
        if (x < toggles.right() + EYE_GAP && x + size > toggles.x() - EYE_GAP) {
            x = toggles.right() + EYE_GAP;
        }
        return new HudBox(x, (int) EYE_TOP, size, size);
    }

    public static float identityScale(int textWidth, int guiWidth) {
        if (textWidth <= 0) {
            return IDENTITY_SCALE;
        }
        float fit = (guiWidth - 2.0F * IDENTITY_MARGIN) / textWidth;
        return Math.max(IDENTITY_MIN_SCALE, Math.min(IDENTITY_SCALE, fit));
    }

    public static float identityTop(int guiHeight) {
        return Math.max(guiHeight * 0.28F, EYE_TOP + EYE + 6.0F);
    }
}
