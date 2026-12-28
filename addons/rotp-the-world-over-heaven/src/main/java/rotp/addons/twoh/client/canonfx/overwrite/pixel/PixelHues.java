package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import rotp.addons.twoh.client.canonfx.refvideo.RefAura;

/**
 * The colours of the finer pixels: six steps from the lightest violet of the pixel aura to its deepest, and its ink for the
 * inner shade, all mixed from the four it has ({@link RefAura}). As a NativeImage has them, 0xAABBGGRR. Pure.
 */
final class PixelHues {
    /** Below each of these a value has the next deeper step. */
    private static final double[] STEPS = {0.80, 0.64, 0.49, 0.33, 0.17};
    private static final int OPAQUE = 0xFF000000;
    private static final int RGB = 0xFFFFFF;
    /** What a body whose time stands still pales to, for the lightest hue; the deeper ones less of it. */
    private static final int FROZEN = 0xC7C2E6;
    private static final float FROZEN_MID = 0.78F;
    private static final float FROZEN_DEEP = 0.55F;
    /**
     * What is seen through, the deepest first: how much of it covers what lies behind, 0 to 1. Skin and clothes stay to be
     * known at once, the face above all, by night too. There is hardly any green in it, or on a green shirt it would be grey.
     */
    private static final double[] VEIL_STEPS = {0.12, 0.24};
    private static final int[] VEIL_VIOLETS = {0x3A1284, 0x5216B4, 0x661ED2};
    private static final double[] VEIL_COVERS = {0.18, 0.27, 0.36};
    private static final double[] VEIL_COVERS_FACE = {0.05, 0.08, 0.12};
    private static final float[] VEIL_FROZEN = {0.55F, 0.66F, 0.78F};
    private static final double SHINING_COVERS = 0.45;

    static final PixelHues PLAIN = new PixelHues(0.0F);

    final int ink;
    /** Between the ink and the deepest violet: where something black goes over into it. */
    final int dusk;
    final int deep;
    private final int[] ramp;
    private final int[] veil = new int[VEIL_VIOLETS.length];

    /** @param pale 0 to 1: how far the violets have paled, as FlameStance has it */
    PixelHues(float pale) {
        int lite = mix(RefAura.LITE, FROZEN, pale);
        int mid = mix(RefAura.MID, mix(0, FROZEN, FROZEN_MID), pale);
        int deepest = mix(RefAura.DEEP, mix(0, FROZEN, FROZEN_DEEP), pale);
        ramp = new int[] {abgr(lite), abgr(mix(mid, lite, 0.62F)), abgr(mix(mid, lite, 0.28F)), abgr(mid), abgr(mix(deepest, mid, 0.45F)),
                abgr(deepest)};
        ink = abgr(RefAura.INK);
        dusk = abgr(mix(RefAura.INK, deepest, 0.5F));
        deep = ramp[STEPS.length];
        for (int i = 0; i < veil.length; i++) {
            veil[i] = abgr(mix(VEIL_VIOLETS[i], mix(0, FROZEN, VEIL_FROZEN[i]), pale));
        }
    }

    /** What the veil has in a cell: 0 the deepest and thinnest; {@code face}: the features under it stay to be read. */
    int veil(double value, boolean face) {
        int step = 0;
        while (step < VEIL_STEPS.length && value > VEIL_STEPS[step]) {
            step++;
        }
        long covers = Math.round(255.0 * (face ? VEIL_COVERS_FACE : VEIL_COVERS)[step]);
        return (int) covers << 24 | veil[step] & RGB;
    }

    /** The deepest violet in place of the ink. */
    int withoutInk(int colour) {
        return colour == ink || colour == dusk ? deep : colour;
    }

    /** A light of this colour that shines through the veil. */
    int shining(int colour) {
        return (int) Math.round(255.0 * SHINING_COVERS) << 24 | colour & RGB;
    }

    /** Another colour that covers as much as this one does. */
    static int inPlaceOf(int colour, int other) {
        return colour & OPAQUE | other & RGB;
    }

    /** 1 the lightest, 0 the deepest. */
    int of(double value) {
        int step = 0;
        while (step < STEPS.length && value <= STEPS[step]) {
            step++;
        }
        return ramp[step];
    }

    /** One of the violets so many steps deeper, the deepest of them at most: no black where a flame was. */
    int deeper(int colour, int steps) {
        for (int i = 0; i < ramp.length; i++) {
            if (ramp[i] == colour) {
                return ramp[Math.min(i + steps, ramp.length - 1)];
            }
        }
        for (int i = 0; i < veil.length; i++) {
            if ((colour & RGB) == (veil[i] & RGB)) {
                return inPlaceOf(colour, veil[Math.max(i - steps, 0)]);
            }
        }
        return colour;
    }

    private static int mix(int from, int to, float share) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = from >> shift & 255;
            int b = to >> shift & 255;
            out |= Math.round(a + (b - a) * share) << shift;
        }
        return out;
    }

    /** One of these colours as the GUI wants it. */
    static int argb(int abgr) {
        return abgr & 0xFF00FF00 | (abgr & 255) << 16 | abgr >> 16 & 255;
    }

    private static int abgr(int rgb) {
        return OPAQUE | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >> 16 & 255;
    }
}
