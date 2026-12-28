package rotp.addons.echoes.client;

import rotp.addons.echoes.state.EchoesOnomatopoeia;
import rotp.core.client.ui.hamonkit.HamonColors;
import rotp.core.client.ui.hamonkit.HamonTheme;

/**
 * ACT2's word colours on the Hamon window's inside. On a light inside each word darkens as the theme's own text does
 * ({@link HamonTheme#readable}). On a dark inside the kit would mix a word toward white and fade it, so the word moves
 * in OKLCH lightness instead, its chroma and hue kept (the chroma cut only where sRGB has no such colour), until it
 * reads at 4.5:1 on every tone of the inside. Where that would cost more than a quarter of its chroma, the word stops at
 * the lightest colour that keeps it, never under 3:1, and its kind is drawn with the heavier shadow: each kind keeps a
 * hue the player can tell, the mental words purple.
 */
public final class EchoesWordColors {
    public static final double NEED = 4.5;
    public static final double FLOOR = 3.0;
    /** The share of a word's chroma that must stay. */
    public static final double KEEP = 0.75;
    private static final double STEP = 0.005;

    /** Each word's colour by its ordinal, and per kind whether its words take the heavier shadow. */
    public record Shown(int[] colors, boolean[] heavyKinds) {}

    private EchoesWordColors() {}

    public static Shown shown(HamonTheme theme) {
        EchoesOnomatopoeia[] words = EchoesOnomatopoeia.values();
        int[] colors = new int[words.length];
        boolean[] heavy = new boolean[EchoesOnomatopoeia.Type.values().length];
        int[] tones = theme.tones();
        for (EchoesOnomatopoeia word : words) {
            if (theme.lightInside) {
                colors[word.ordinal()] = theme.readable(word.color(), NEED);
            }
            else {
                long lifted = lifted(word.color(), tones);
                colors[word.ordinal()] = (int) (lifted & 0xFFFFFF);
                heavy[word.type().ordinal()] |= (lifted >> 32) != 0;
            }
        }
        return new Shown(colors, heavy);
    }

    /** The colour in the low 24 bits; bit 32 set when it stopped short of 4.5:1 to keep its chroma. */
    static long lifted(int color, int[] tones) {
        if (HamonColors.worstContrast(color, tones) >= NEED) {
            return color;
        }
        double[] lch = oklch(color);
        double keep = lch[1] * KEEP;
        int firstFloor = -1;
        int best = -1;
        double lightness = lch[0];
        while (lightness < 1) {
            lightness = Math.min(1, lightness + STEP);
            int candidate = rgb(lightness, lch[1], lch[2]);
            double contrast = HamonColors.worstContrast(candidate, tones);
            boolean kept = oklch(candidate)[1] >= keep - 1e-9;
            if (contrast >= FLOOR && firstFloor < 0) {
                firstFloor = candidate;
            }
            if (contrast >= NEED) {
                if (kept) {
                    return candidate;
                }
                return 1L << 32 | (best >= 0 ? best : firstFloor >= 0 ? firstFloor : candidate);
            }
            if (contrast >= FLOOR && kept) {
                best = candidate;
            }
        }
        return 1L << 32 | (firstFloor >= 0 ? firstFloor : color);
    }

    /** OKLab lightness, chroma and hue (radians) of an sRGB colour. */
    public static double[] oklch(int rgb) {
        double r = linear(HamonColors.red(rgb));
        double g = linear(HamonColors.green(rgb));
        double b = linear(HamonColors.blue(rgb));
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        double lightness = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
        double a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
        double bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
        return new double[] {lightness, Math.hypot(a, bb), Math.atan2(bb, a)};
    }

    /** The sRGB colour of this lightness and hue with as much of the chroma as sRGB holds. */
    static int rgb(double lightness, double chroma, double hue) {
        double[] linear = fromOklch(lightness, chroma, hue);
        if (!inGamut(linear)) {
            double low = 0;
            double high = chroma;
            for (int i = 0; i < 30; i++) {
                double mid = (low + high) / 2;
                if (inGamut(fromOklch(lightness, mid, hue))) {
                    low = mid;
                }
                else {
                    high = mid;
                }
            }
            linear = fromOklch(lightness, low, hue);
        }
        return HamonColors.rgb(channel(linear[0]), channel(linear[1]), channel(linear[2]));
    }

    private static double[] fromOklch(double lightness, double chroma, double hue) {
        double a = chroma * Math.cos(hue);
        double b = chroma * Math.sin(hue);
        double l = cube(lightness + 0.3963377774 * a + 0.2158037573 * b);
        double m = cube(lightness - 0.1055613458 * a - 0.0638541728 * b);
        double s = cube(lightness - 0.0894841775 * a - 1.2914855480 * b);
        return new double[] {
                4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s};
    }

    private static boolean inGamut(double[] linear) {
        for (double v : linear) {
            if (v < -1e-4 || v > 1 + 1e-4) {
                return false;
            }
        }
        return true;
    }

    private static double cube(double v) {
        return v * v * v;
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static int channel(double linear) {
        double v = Math.max(0, Math.min(1, linear));
        double gamma = v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
        return (int) Math.rint(gamma * 255);
    }
}
