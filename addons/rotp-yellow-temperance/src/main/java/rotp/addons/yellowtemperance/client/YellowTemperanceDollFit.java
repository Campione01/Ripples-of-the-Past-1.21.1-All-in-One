package rotp.addons.yellowtemperance.client;

/** The HUD doll's size: a look taller or wider than a player shrinks into the player's box. */
public final class YellowTemperanceDollFit {
    private YellowTemperanceDollFit() {}

    /** The factor for a model {@code width} x {@code height} blocks, drawn at {@code scale} pixels a block, in a box. */
    public static float fit(float width, float height, float scale, int boxWidth, int boxHeight) {
        if (!(width > 0.0F) || !(height > 0.0F)) {
            return 1.0F;
        }
        return Math.min(1.0F, Math.min(boxHeight / (scale * height), boxWidth / (scale * width)));
    }
}
