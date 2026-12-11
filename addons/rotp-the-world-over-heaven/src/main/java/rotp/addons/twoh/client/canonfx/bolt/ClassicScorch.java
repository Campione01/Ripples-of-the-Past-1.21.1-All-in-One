package rotp.addons.twoh.client.canonfx.bolt;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * The classic bolt's scorch (CANON-FX.md 13.2; the lane's a50_proto classic_scorch), pure but for {@link #draw}: a dark
 * blob on the world's 1/16 grid round the strike's texel, two tones, its edge pushed in and out by a coarse value noise
 * of 5-texel cells and frayed by a per-texel one; half at tick 1, full from 2, held to 40, then a quarter less every 5
 * ticks, gone at 60 (the realistic scorch's 3 s).
 */
public final class ClassicScorch {
    public static final int COLOUR = 0x1E1712;
    public static final float INNER = 0.42F;
    public static final float OUTER = 0.80F;
    public static final float ALPHA_INNER = 0.62F;
    public static final float ALPHA_OUTER = 0.36F;
    public static final float LIFE = 60.0F;
    /** Texels from the strike's texel the blob can reach: OUTER x (1 + 0.225) + 0.05, rounded up. */
    static final int REACH = 17;
    static final float LIFT = 0.012F;

    private ClassicScorch() {}

    public static float level(float age) {
        if (age < 1.0F || age >= LIFE) {
            return 0.0F;
        }
        if (age < 2.0F) {
            return 0.5F;
        }
        if (age < 40.0F) {
            return 1.0F;
        }
        return (float) Math.ceil((LIFE - age) / 5.0F) / 4.0F;
    }

    /** The alpha (before the level) of the texel (dx, dz) texels from the strike's texel. */
    public static float alpha(int dx, int dz, long seed) {
        int s = (int) (seed & 0xFFFF);
        double r = Math.hypot(dx + 0.5, dz + 0.5) / 16.0;
        int cx = Math.floorDiv(dx, 5);
        int cz = Math.floorDiv(dz, 5);
        double fx = (dx - cx * 5) / 5.0;
        double fz = (dz - cz * 5) / 5.0;
        double c00 = hash01(cx, cz, s + 1);
        double c10 = hash01(cx + 1, cz, s + 1);
        double c01 = hash01(cx, cz + 1, s + 1);
        double c11 = hash01(cx + 1, cz + 1, s + 1);
        double coarse = (c00 * (1 - fx) + c10 * fx) * (1 - fz) + (c01 * (1 - fx) + c11 * fx) * fz;
        double fine = hash01(dx, dz, s + 2);
        double rr = r * (1.0 + 0.45 * (coarse - 0.5)) + 0.10 * (fine - 0.5);
        return rr < INNER ? ALPHA_INNER : rr < OUTER ? ALPHA_OUTER : 0.0F;
    }

    /** A texel's hash in [0, 1) (realm_bg.hash2's mix on 32 bits). */
    public static double hash01(long ix, long iz, long seed) {
        long h = (ix * 374761393L + iz * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >>> 13)) * 1274126177L) & 0xFFFFFFFFL;
        h = h ^ (h >>> 16);
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** The scorch at this age: one flat run per texel row and tone, just over the ground. Returns the quads drawn. */
    static int draw(VertexConsumer out, FxDraw.Ctx ctx, Vec3 ground, long seed, float age) {
        float level = level(age);
        if (level <= 0.0F) {
            return 0;
        }
        int tx0 = (int) Math.floor(ground.x * 16.0);
        int tz0 = (int) Math.floor(ground.z * 16.0);
        float y = ctx.ry(ground.y + LIFT);
        int quads = 0;
        for (int dz = -REACH; dz <= REACH; dz++) {
            int runStart = -REACH;
            float runAlpha = alpha(-REACH, dz, seed);
            for (int dx = -REACH + 1; dx <= REACH + 1; dx++) {
                float a = dx <= REACH ? alpha(dx, dz, seed) : -1.0F;
                if (a != runAlpha) {
                    if (runAlpha > 0.0F) {
                        float x0 = ctx.rx((tx0 + runStart) / 16.0);
                        float x1 = ctx.rx((tx0 + dx) / 16.0);
                        float z0 = ctx.rz((tz0 + dz) / 16.0);
                        float z1 = ctx.rz((tz0 + dz + 1) / 16.0);
                        FxDraw.quad(out, ctx.pose(), x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0,
                                FxDraw.argb(COLOUR, runAlpha * level), 0, 1, 0);
                        quads++;
                    }
                    runStart = dx;
                    runAlpha = a;
                }
            }
        }
        return quads;
    }
}
