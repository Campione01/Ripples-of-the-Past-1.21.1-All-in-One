package rotp.addons.twoh.client.canonfx.wind;

import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The whirlwind's and the wind pressure's shapes and times (CANON-FX.md 3.2, 3.3), pure; the same sequences as
 * realm/tools/canon_mock.py.
 */
public final class WindShapes {
    public static final int MOTES = 120;
    public static final int ARCS = 3;
    public static final int ARC_POINTS = 40;
    public static final float COLUMN_HEIGHT = 7.0F;
    public static final float TURN_TICKS = 8.0F;
    public static final float RISE_PER_TICK = 0.45F;
    public static final int STREAKS = 9;
    public static final int RING_POINTS = 32;
    public static final float WIND_TICKS = 4.0F;
    public static final float WIND_ALPHA = 0.45F;

    private WindShapes() {}

    /** The lead-in ring's radius at tick t of a lead of {@code lead} ticks, easing from 0.6 r to r. */
    public static float ringRadius(float r, float t, float lead) {
        if (lead <= 0.0F) {
            return r;
        }
        float k = Math.min(1.0F, Math.max(0.0F, t / lead));
        return r * (0.6F + 0.4F * (1.0F - (1.0F - k) * (1.0F - k)));
    }

    /** Bright for 2 ticks of every 5. */
    public static float ringPulse(float t) {
        return ((int) Math.floor(t)) % 5 < 2 ? 1.0F : 0.6F;
    }

    /** The column's opacity at tick tc after it rose: in over 3 ticks, out over the last 5; 0 outside. */
    public static float columnFade(float tc, float live) {
        if (tc < 0.0F || tc > live) {
            return 0.0F;
        }
        return Math.min(1.0F, tc / 3.0F) * Math.min(1.0F, (live - tc) / 5.0F);
    }

    /**
     * Mote i of the column at tick tc: x and z from the centre, height, size in texels, colour index (0 white, 1 grey, 2
     * the ground's dust).
     */
    public static float[] mote(long seed, int count, float r, float tc) {
        CanonRandom rng = new CanonRandom(seed);
        float[] out = new float[count * 5];
        for (int i = 0; i < count; i++) {
            int band = i % 3;
            float phase0 = rng.f() * (float) (2 * Math.PI);
            float h0 = rng.f() * COLUMN_HEIGHT;
            float h = (h0 + RISE_PER_TICK * tc) % COLUMN_HEIGHT;
            float rad = r * (0.55F + 0.45F * h / COLUMN_HEIGHT) * (0.85F + 0.3F * rng.f());
            float ang = phase0 + band * 2.094F + (float) (2 * Math.PI) * tc / TURN_TICKS + h * 0.5F;
            float k = rng.f();
            int colour = k < 0.6F ? 0 : (k < 0.85F ? 1 : 2);
            int size = 2 + (int) (rng.f() * 3);
            out[i * 5] = (float) Math.cos(ang) * rad;
            out[i * 5 + 1] = (float) Math.sin(ang) * rad;
            out[i * 5 + 2] = h;
            out[i * 5 + 3] = size;
            out[i * 5 + 4] = colour;
        }
        return out;
    }

    /** The wind pressure's front at tick t: fast, then slow (an ease-out over 4 ticks). */
    public static float windFront(float reach, float t) {
        float k = Math.min(1.0F, Math.max(0.0F, t / WIND_TICKS));
        return reach * (1.0F - (1.0F - k) * (1.0F - k));
    }

    public static float windAlpha(float t) {
        float k = Math.min(1.0F, Math.max(0.0F, t / WIND_TICKS));
        return t > WIND_TICKS ? 0.0F : WIND_ALPHA * (1.0F - k * 0.8F);
    }

    /** The cone's half-width at distance x along a reach of {@code reach}: 0.15 at the fist, 0.75 (the 1.5 box) at the end. */
    public static float spread(float x, float reach) {
        return 0.15F + (0.75F - 0.15F) * Math.min(1.0F, x / Math.max(reach, 1.0E-3F));
    }
}
