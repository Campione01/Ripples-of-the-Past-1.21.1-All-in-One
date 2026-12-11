package rotp.addons.twoh.client.canonfx.bolt.real;

import rotp.addons.twoh.client.canonfx.real.RealFxTables;

/** Colours of the electric effects in linear light, as the prototype makes them (realfx.hexlin, realfx.blackbody). */
public final class ElectricColours {
    private ElectricColours() {}

    /** A hex colour (sRGB) in linear light: each channel ^2.2. */
    public static float[] hexLinear(int rgb) {
        return new float[] {lin((rgb >> 16) & 255), lin((rgb >> 8) & 255), lin(rgb & 255)};
    }

    /** The same with its largest channel at 1. */
    public static float[] hexUnit(int rgb) {
        return unit(hexLinear(rgb));
    }

    /** A blackbody at {@code kelvin}, its largest channel at 1 (the shared table's spectral sums). */
    public static float[] blackbody(double kelvin) {
        double[] c = RealFxTables.blackbody(Math.max(500.0, Math.min(kelvin, 79000.0)));
        return new float[] {(float) c[0], (float) c[1], (float) c[2]};
    }

    public static float[] unit(float[] c) {
        float m = Math.max(c[0], Math.max(c[1], c[2]));
        return new float[] {c[0] / m, c[1] / m, c[2] / m};
    }

    /** {@code a * (1 - k) + b * k}. */
    public static float[] mix(float[] a, float[] b, float k) {
        return new float[] {a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }

    private static float lin(int c) {
        return (float) Math.pow(c / 255.0, 2.2);
    }
}
