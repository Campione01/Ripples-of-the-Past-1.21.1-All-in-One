package rotp.addons.twoh.client.canonfx.bolt;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The bolt's shape (CANON-FX.md 3.1), pure: a main channel from the ground point up 80 blocks in 16 steps of 5, each step a
 * vertical run then a jog along x then z, the jogs on the 1/16 grid and within 5 blocks of the axis; three branches from
 * the upper half, 3 to 5 steps of 3 blocks down and outward. The restrike keeps the channel and draws new branches.
 * Coordinates are relative to the ground point. The same sequence as realm/tools/canon_mock.py bolt_shape. A slanted bolt
 * (a cluster cast's, CANON-FX.md 13.2) leans each node toward its sky end by {@link #slant} and keeps the staircase.
 */
public final class BoltShape {
    public static final int SEGMENTS = 16;
    public static final float STEP = 5.0F;
    public static final float MAX_OFFSET = 5.0F;
    public static final int BRANCHES = 3;

    /** One axis-aligned run: axis 0 y, 1 x, 2 z; its start corner on the axis and its length; a branch or the channel. */
    public record Run(int axis, float x, float y, float z, float length, boolean branch) {}

    private BoltShape() {}

    public static List<Run> runs(long seed, int restrike) {
        return runs(seed, restrike, 0.0F, 0.0F);
    }

    /** How far node {@code i} of {@link #SEGMENTS} leans toward the sky end: offset x i / 16 on the 1/16 grid. */
    public static float slant(float skyOffset, int i) {
        return CanonRandom.snap(skyOffset * ((float) i / SEGMENTS));
    }

    /** @param skyOffsetX the sky end's horizontal offset from the ground point (0 and 0: upright), x; likewise z */
    public static List<Run> runs(long seed, int restrike, float skyOffsetX, float skyOffsetZ) {
        CanonRandom rng = new CanonRandom(seed);
        float[] nx = new float[SEGMENTS + 1];
        float[] nz = new float[SEGMENTS + 1];
        float ox = 0.0F;
        float oz = 0.0F;
        for (int i = 1; i <= SEGMENTS; i++) {
            ox = clamp(ox + CanonRandom.snap((rng.f() - 0.5F) * 3.0F));
            oz = clamp(oz + CanonRandom.snap((rng.f() - 0.5F) * 3.0F));
            nx[i] = ox + slant(skyOffsetX, i);
            nz[i] = oz + slant(skyOffsetZ, i);
        }
        List<Run> runs = new ArrayList<>(SEGMENTS * 3 + BRANCHES * 15);
        for (int i = 0; i < SEGMENTS; i++) {
            float x = nx[i];
            float z = nz[i];
            float x1 = nx[i + 1];
            float z1 = nz[i + 1];
            float y0 = i * STEP;
            runs.add(new Run(0, x, y0, z, STEP, false));
            float y1 = y0 + STEP;
            if (x1 != x) {
                runs.add(new Run(1, Math.min(x, x1), y1, z, Math.abs(x1 - x), false));
            }
            if (z1 != z) {
                runs.add(new Run(2, x1, y1, Math.min(z, z1), Math.abs(z1 - z), false));
            }
        }
        CanonRandom b = new CanonRandom(seed * 31 + 7 + restrike * 1013L);
        for (int k = 0; k < BRANCHES; k++) {
            int node = 6 + (int) (b.f() * 9);
            float sx = b.f() < 0.5F ? 1.0F : -1.0F;
            float sz = b.f() < 0.5F ? 1.0F : -1.0F;
            int steps = 3 + (int) (b.f() * 3);
            float x = nx[node];
            float z = nz[node];
            float y = node * STEP;
            for (int s = 0; s < steps; s++) {
                runs.add(new Run(0, x, y - 3.0F, z, 3.0F, true));
                y -= 3.0F;
                float jx = sx * CanonRandom.snap(0.4F + 0.8F * b.f());
                float jz = sz * CanonRandom.snap(0.2F + 0.5F * b.f());
                runs.add(new Run(1, Math.min(x, x + jx), y, z, Math.abs(jx), true));
                x += jx;
                runs.add(new Run(2, x, y, Math.min(z, z + jz), Math.abs(jz), true));
                z += jz;
            }
        }
        return runs;
    }

    private static float clamp(float v) {
        return Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, v));
    }
}
