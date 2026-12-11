package rotp.addons.twoh.client.canonfx.refvideo;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * Seeds and the ordered dither of the reference-video effects (ADDENDUM-55; the prototype's refvideo_proto.mix and
 * kept): one 64-bit seed from a few integers, so every client draws the same cracks for the same event.
 */
@OnlyIn(Dist.CLIENT)
public final class RefSeeds {
    private static final int[][] BAYER4 = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};

    private RefSeeds() {}

    public static long mix(long... values) {
        long h = 0x243F6A8885A308D3L;
        for (long v : values) {
            h = (h ^ v) * 0x9E3779B97F4A7C15L;
            h ^= h >>> 31;
        }
        return h;
    }

    public static CanonRandom random(long... values) {
        return new CanonRandom(mix(values));
    }

    /** The texel's rank in the 4 x 4 Bayer matrix, (rank + 0.5) / 16. */
    public static float bayer(int i, int j) {
        return (BAYER4[j & 3][i & 3] + 0.5F) / 16.0F;
    }

    /** The ordered dither: the texel shows while its rank is under the density (0..1). */
    public static boolean kept(int i, int j, double density) {
        return bayer(i, j) < density;
    }
}
