package rotp.addons.twoh.client.canonfx.refvideo.real;

/** The classic pictures' colours for the realistic pass, which reckons in linear light. */
final class LinearColours {
    private LinearColours() {}

    /** sRGB hex to linear, largest channel 1 (the prototype's lin()). */
    static float[] linear(int rgb) {
        float[] c = linearRaw(rgb);
        float m = Math.max(c[0], Math.max(c[1], c[2]));
        return new float[] {c[0] / m, c[1] / m, c[2] / m};
    }

    /** sRGB hex to linear (the prototype's hexlin: x^2.2). */
    static float[] linearRaw(int rgb) {
        return new float[] {(float) Math.pow(((rgb >> 16) & 255) / 255.0, 2.2), (float) Math.pow(((rgb >> 8) & 255) / 255.0,
                2.2), (float) Math.pow((rgb & 255) / 255.0, 2.2)};
    }
}
