package rotp.addons.twoh.client.canonfx;

/**
 * splitmix64, the same sequence the mock-ups use (realm/tools/canon_mock.py Rng), so a seed gives the same bolt, the same
 * rift layout and the same dust on every client and in every still.
 */
public final class CanonRandom {
    private long state;

    public CanonRandom(long seed) {
        state = seed;
    }

    public long nextLong() {
        state += 0x9E3779B97F4A7C15L;
        long z = state;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Uniform in [0, 1) with 24 bits. */
    public float f() {
        return (nextLong() >>> 40) / (float) (1 << 24);
    }

    /** Snapped to the 1/16 block texel grid. */
    public static float snap(float v) {
        return Math.round(v * 16.0F) / 16.0F;
    }
}
