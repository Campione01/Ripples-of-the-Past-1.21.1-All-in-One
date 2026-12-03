package rotp.core.client.ui.marker;

import javax.annotation.Nullable;

/**
 * A world marker under the action bar's message fades while the message shows, so both read (G5-D8: a lifeform's badge
 * under a refusal). Markers are drawn with the world, before the HUD, so the message is on top already; but it fades out
 * over its last second and is never backed, so a bright badge under it hid its letters. The message's box is where
 * vanilla puts it (Gui.renderOverlayMessage, with NeoForge's shift over a taller row of hearts or armour).
 */
public final class ActionBarClearance {
    /** How much of a marker under the message still shows while the message is at full strength. */
    public static final float UNDER_MESSAGE = 0.25F;

    private ActionBarClearance() {}

    /** A box in GUI pixels. */
    public record Box(float left, float top, float right, float bottom) {
        public boolean overlaps(Box other) {
            return left < other.right && other.left < right && top < other.bottom && other.top < bottom;
        }
    }

    /**
     * The message's box: its text centred at {@code guiHeight - max(max(leftHeight, rightHeight) + 9, 68)}, as
     * drawStringWithBackdrop would back it (2 pixels round a 9-pixel line).
     */
    public static Box messageBox(int guiWidth, int guiHeight, int leftHeight, int rightHeight, int textWidth) {
        int y = guiHeight - Math.max(Math.max(leftHeight, rightHeight) + (68 - 59), 68);
        int x = guiWidth / 2 + -textWidth / 2;
        return new Box(x - 2, y - 4 - 2, x + textWidth + 2, y - 4 + 9 + 2);
    }

    /** The message's strength, 0 to 1, as vanilla fades it: full until its last second, nothing below 9 of 255. */
    public static float messageStrength(int ticksLeft, float partialTick) {
        if (ticksLeft <= 0) {
            return 0.0F;
        }
        int alpha = Math.min(255, (int) ((ticksLeft - partialTick) * 255.0F / 20.0F));
        return alpha > 8 ? alpha / 255.0F : 0.0F;
    }

    /** How much of a marker shows: less the stronger the message it lies under. */
    public static float markerAlpha(@Nullable Box marker, @Nullable Box message, float strength) {
        return marker != null && message != null && marker.overlaps(message) ? 1.0F - (1.0F - UNDER_MESSAGE) * strength : 1.0F;
    }

    /** The GUI pixel of a point in clip space, or null for one behind the camera. */
    @Nullable
    public static float[] toGui(float clipX, float clipY, float clipW, int guiWidth, int guiHeight) {
        if (clipW <= 1e-6F) {
            return null;
        }
        return new float[] {(clipX / clipW + 1.0F) / 2.0F * guiWidth, (1.0F - clipY / clipW) / 2.0F * guiHeight};
    }

    /** The box round these GUI points, or null when any is behind the camera. */
    @Nullable
    public static Box around(float[]... points) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (float[] point : points) {
            if (point == null) {
                return null;
            }
            left = Math.min(left, point[0]);
            right = Math.max(right, point[0]);
            top = Math.min(top, point[1]);
            bottom = Math.max(bottom, point[1]);
        }
        return new Box(left, top, right, bottom);
    }
}
