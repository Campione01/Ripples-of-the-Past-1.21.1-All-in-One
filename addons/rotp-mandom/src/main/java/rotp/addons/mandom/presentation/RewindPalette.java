package rotp.addons.mandom.presentation;

/**
 * Colours of the rewind presentation per skin route (the routes of {@code RewindEffectPayload}: default, acid,
 * gray, purple). World colours are muted greys with a little of the skin's hue, never neon; only the small watch
 * hand carries the skin's own colour.
 */
public final class RewindPalette {
    public static final int ROUTES = 4;

    private static final int[] PULSE = {0xB39AA2, 0x93AE9E, 0xA6A6A6, 0xA497B8};
    private static final int[] AFTERIMAGE = {0xE6DADF, 0xD8E6DE, 0xDEDEDE, 0xDDD8EA};
    private static final int[] WATCH_HAND = {0xD8473C, 0x5BB084, 0x7E7E7E, 0x9A6AE0};

    private RewindPalette() {}

    public static int route(int route) {
        return route < 0 || route >= ROUTES ? 0 : route;
    }

    public static int pulse(int route) {
        return PULSE[route(route)];
    }

    public static int afterimage(int route) {
        return AFTERIMAGE[route(route)];
    }

    public static int watchHand(int route) {
        return WATCH_HAND[route(route)];
    }

    /** HSV saturation of an RGB colour, 0 to 1. */
    public static float saturation(int rgb) {
        int r = rgb >> 16 & 0xFF;
        int g = rgb >> 8 & 0xFF;
        int b = rgb & 0xFF;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return max == 0 ? 0.0F : (max - min) / (float) max;
    }
}
