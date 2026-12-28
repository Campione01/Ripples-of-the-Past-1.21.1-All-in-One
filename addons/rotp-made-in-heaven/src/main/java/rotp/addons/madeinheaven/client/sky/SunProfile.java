package rotp.addons.madeinheaven.client.sky;

/**
 * The round sun over a shader pack's picture as a table, reckoned once (PFB-17): how much of its light has gone over a place, when the place
 * lies so far beside its path and its middle has gone on so far, in radians. celestial_smear.fsh makes the whole trail of two looks into it
 * instead of adding up the sun's discs for every pixel. Places are closer together near the middle, where the core has its edge.
 *
 * <p>Four numbers a place: the core, and the glow high up, half way to the horizon and at it, where the air spreads it (the program's
 * {@code low} 0, 0.5 and 1).</p>
 */
public final class SunProfile {
    /** Along the path, from WIDEST before the sun's middle to WIDEST behind it. */
    public static final int ALONG = 256;
    /** Beside the path, from its middle to WIDEST. */
    public static final int BESIDE = 128;
    public static final int NUMBERS = 4;
    /** How far the sun's light reaches, in radians. */
    public static final double WIDEST = 0.30D;
    private static final int DISCS = 96;
    /** What the program calls low, for the three glows. */
    private static final double[] LOW = {0.0D, 0.5D, 1.0D};

    private SunProfile() {}

    /** The place a step stands for: the square of its share, so that the middle has most of them. @param share -1 to 1 */
    public static double place(double share) {
        return Math.signum(share) * share * share * WIDEST;
    }

    /** The light at a distance from the sun's middle. @param number 0 the core, 1 to 3 the glows */
    public static double light(int number, double r) {
        if (number == 0) {
            double even = r * r / 0.0013D;
            return 2.6D * Math.exp(-even * even);
        }
        double low = LOW[number - 1];
        double wide = r / (1.0D + 0.8D * low);
        double edge = Math.max(0.0D, Math.min(1.0D, (r - 0.12D) / (WIDEST - 0.12D)));
        return (0.52D * Math.exp(-wide / 0.042D) + 0.18D * Math.exp(-wide / 0.13D)) * (1.0D + 0.8D * low)
                * (1.0D - edge * edge * (3.0D - 2.0D * edge));
    }

    /** @return NUMBERS for each of ALONG places, for each of BESIDE rows */
    public static float[] table() {
        double[] radius = new double[DISCS];
        double[][] adds = new double[DISCS][NUMBERS];
        for (int disc = 0; disc < DISCS; disc++) {
            radius[disc] = WIDEST * Math.pow((disc + 1.0D) / DISCS, 1.5D);
        }
        for (int disc = 0; disc < DISCS; disc++) {
            double inside = 0.5D * (radius[disc] + (disc == 0 ? 0.0D : radius[disc - 1]));
            for (int number = 0; number < NUMBERS; number++) {
                adds[disc][number] = light(number, inside)
                        - (disc + 1 < DISCS ? light(number, 0.5D * (radius[disc] + radius[disc + 1])) : 0.0D);
            }
        }
        float[] table = new float[ALONG * BESIDE * NUMBERS];
        double[] sums = new double[NUMBERS];
        for (int row = 0; row < BESIDE; row++) {
            double beside = place(row / (BESIDE - 1.0D));
            for (int step = 0; step < ALONG; step++) {
                double gone = place(2.0D * step / (ALONG - 1.0D) - 1.0D);
                java.util.Arrays.fill(sums, 0.0D);
                for (int disc = 0; disc < DISCS; disc++) {
                    double across = radius[disc] * radius[disc] - beside * beside;
                    if (across > 0.0D) {
                        double half = Math.sqrt(across);
                        double over = Math.max(0.0D, Math.min(2.0D * half, gone + half));
                        for (int number = 0; number < NUMBERS; number++) {
                            sums[number] += adds[disc][number] * over;
                        }
                    }
                }
                for (int number = 0; number < NUMBERS; number++) {
                    table[(row * ALONG + step) * NUMBERS + number] = (float) sums[number];
                }
            }
        }
        return table;
    }

    /** How wide the sun is by its light, against its brightest channel in the middle, for the three glows: the program's gain goes by it. */
    public static double[] widths() {
        double[] widths = new double[LOW.length];
        int samples = 3000;
        for (int number = 1; number <= LOW.length; number++) {
            double sum = 0.0D;
            for (int i = 0; i < samples; i++) {
                double r = (i + 0.5D) * WIDEST / samples;
                sum += light(0, r) + light(number, r);
            }
            widths[number - 1] = 2.0D * sum * WIDEST / samples / (light(0, 0.0D) + light(number, 0.0D));
        }
        return widths;
    }
}
