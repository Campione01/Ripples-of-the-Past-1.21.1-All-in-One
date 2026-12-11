package rotp.addons.twoh.client.canonfx.real;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

import org.lwjgl.system.MemoryUtil;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.blackhole.BlackHoleTables;

/**
 * The realistic FX's tables, made once (CANON-FX.md 12.3; no texture files): the 64^3 noise (realfx.noise_texture:
 * value noise on a 16^3 lattice hashed with lowbias32, quintic between lattice points, 16-bit), the 16 smoke puffs
 * (realfx.puff_atlas: the same noise's fbm over a disc), and the blackbody colours with the largest channel 1. The bakes
 * are pure and compared with the prototype by the contract; {@link #upload} makes the textures on the render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxTables {
    public static final int NOISE_SIZE = 64;
    public static final int NOISE_CELL = 4;
    public static final int PUFF_SIZE = 64;
    public static final int PUFFS = 16;
    /** Puffs are stored divided by this (their largest value is 1.3) and multiplied back in the shader. */
    public static final float PUFF_SCALE = 1.3F;
    public static final int BLACKBODY_SIZE = 512;
    public static final double T_MIN = 500.0;
    public static final double T_MAX = 80000.0;
    private static final double[][] OCTAVE_OFFSETS = {{0.0, 0.0, 0.0}, {17.3, 5.1, 29.7}, {41.9, 23.3, 7.7},
            {11.1, 37.9, 53.3}};

    private static final double[] OCTAVE_SCALE = {1.0, Math.pow(2.03, 1), Math.pow(2.03, 2), Math.pow(2.03, 3)};

    private static double[] noise;
    private static int noiseTexture;
    private static int puffTexture;
    private static int blackbodyTexture;

    private RealFxTables() {}

    static long lowbias32(long x) {
        x &= 0xFFFFFFFFL;
        x ^= x >>> 16;
        x = (x * 0x7FEB352DL) & 0xFFFFFFFFL;
        x ^= x >>> 15;
        x = (x * 0x846CA68BL) & 0xFFFFFFFFL;
        x ^= x >>> 16;
        return x;
    }

    /** The noise in [0, 1], 16-bit, indexed x + y N + z N^2 (the order GL takes a 3D texture in). */
    public static synchronized double[] noise() {
        if (noise != null) {
            return noise;
        }
        int n = NOISE_SIZE;
        int lattice = n / NOISE_CELL;
        double[] lat = new double[lattice * lattice * lattice];
        for (int z = 0; z < lattice; z++) {
            for (int y = 0; y < lattice; y++) {
                for (int x = 0; x < lattice; x++) {
                    lat[(z * lattice + y) * lattice + x] = lowbias32(z + (long) y * lattice + (long) x * lattice * lattice
                            + 0x9E3779B9L) / 4294967296.0;
                }
            }
        }
        double[] q = new double[n];
        int[] c0 = new int[n];
        for (int t = 0; t < n; t++) {
            c0[t] = t / NOISE_CELL;
            double f = (t % NOISE_CELL) / (double) NOISE_CELL;
            q[t] = f * f * f * (f * (f * 6 - 15) + 10);
        }
        double[] out = new double[n * n * n];
        for (int z = 0; z < n; z++) {
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    double v = 0.0;
                    for (int dz = 0; dz < 2; dz++) {
                        int zc = (c0[z] + dz) % lattice;
                        double wz = dz == 0 ? 1 - q[z] : q[z];
                        for (int dy = 0; dy < 2; dy++) {
                            int yc = (c0[y] + dy) % lattice;
                            double wy = dy == 0 ? 1 - q[y] : q[y];
                            for (int dx = 0; dx < 2; dx++) {
                                int xc = (c0[x] + dx) % lattice;
                                double wx = dx == 0 ? 1 - q[x] : q[x];
                                v += lat[(zc * lattice + yc) * lattice + xc] * wz * wy * wx;
                            }
                        }
                    }
                    out[(z * n + y) * n + x] = Math.round(v * 65535.0) / 65535.0;
                }
            }
        }
        noise = out;
        return out;
    }

    /** realfx.tex3: one trilinear REPEAT sample at p in texel units. */
    public static double tex3(double x, double y, double z) {
        double[] t = noise();
        int n = NOISE_SIZE;
        double qx = x - 0.5;
        double qy = y - 0.5;
        double qz = z - 0.5;
        double fx0 = Math.floor(qx);
        double fy0 = Math.floor(qy);
        double fz0 = Math.floor(qz);
        double fx = qx - fx0;
        double fy = qy - fy0;
        double fz = qz - fz0;
        int x0 = Math.floorMod((long) fx0, n);
        int y0 = Math.floorMod((long) fy0, n);
        int z0 = Math.floorMod((long) fz0, n);
        int x1 = (x0 + 1) % n;
        int y1 = (y0 + 1) % n;
        int z1 = (z0 + 1) % n;
        double c00 = t[(z0 * n + y0) * n + x0] * (1 - fx) + t[(z0 * n + y0) * n + x1] * fx;
        double c01 = t[(z0 * n + y1) * n + x0] * (1 - fx) + t[(z0 * n + y1) * n + x1] * fx;
        double c10 = t[(z1 * n + y0) * n + x0] * (1 - fx) + t[(z1 * n + y0) * n + x1] * fx;
        double c11 = t[(z1 * n + y1) * n + x0] * (1 - fx) + t[(z1 * n + y1) * n + x1] * fx;
        return (c00 * (1 - fy) + c01 * fy) * (1 - fz) + (c10 * (1 - fy) + c11 * fy) * fz;
    }

    /**
     * realfx.fbm: p in noise features, octaves at x2.03 with gains 0.5, in [0, 1]; the same table and formula the
     * shaders' fbm1..fbm4 sample (realfx_noise.glsl), for an effect that needs the noise on the CPU (1 to 4 octaves).
     */
    public static double fbm(double x, double y, double z, int octaves) {
        x *= NOISE_CELL;
        y *= NOISE_CELL;
        z *= NOISE_CELL;
        double s = 0.0;
        double a = 1.0;
        double tot = 0.0;
        for (int k = 0; k < octaves; k++) {
            double m = OCTAVE_SCALE[k];
            double[] o = OCTAVE_OFFSETS[k];
            s += a * tex3(x * m + o[0], y * m + o[1], z * m + o[2]);
            tot += a;
            a *= 0.5;
        }
        return s / tot;
    }

    static double smoothstep(double e0, double e1, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - e0) / (e1 - e0)));
        return t * t * (3 - 2 * t);
    }

    /** realfx.puff_atlas: puff k at texel (x, y) over the disc [-1, 1]^2 (y down the image), before the storage scale. */
    public static double puff(int k, int x, int y) {
        double u = (x + 0.5) / (PUFF_SIZE / 2.0) - 1.0;
        double v = (y + 0.5) / (PUFF_SIZE / 2.0) - 1.0;
        double r = Math.hypot(u, v);
        double n = fbm(u * 1.3 + k * 7.1, v * 1.3 + k * 3.3, k * 0.37, 3);
        return (1.0 - smoothstep(0.25, 1.0, r + 0.35 * (n - 0.5))) * (0.55 + 0.75 * n);
    }

    public static double blackbodyT(int i) {
        return Math.exp(Math.log(T_MIN) + (Math.log(T_MAX) - Math.log(T_MIN)) * i / (BLACKBODY_SIZE - 1));
    }

    /** Linear rgb of a blackbody at {@code kelvin}, its largest channel 1 (the black hole's spectral sums). */
    public static double[] blackbody(double kelvin) {
        double[] c = BlackHoleTables.blackbody(kelvin);
        double m = Math.max(c[0], Math.max(c[1], c[2]));
        return new double[] {c[0] / m, c[1] / m, c[2] / m};
    }

    // ---- textures ----

    /** Makes the three textures once (render thread). */
    public static void upload() {
        if (noiseTexture != 0) {
            return;
        }
        double[] n = noise();
        ShortBuffer nb = MemoryUtil.memAllocShort(n.length);
        ShortBuffer pb = MemoryUtil.memAllocShort(PUFF_SIZE * PUFF_SIZE * PUFFS);
        FloatBuffer bb = MemoryUtil.memAllocFloat(BLACKBODY_SIZE * 3);
        try {
            for (double v : n) {
                nb.put((short) Math.round(v * 65535.0));
            }
            nb.flip();
            for (int k = 0; k < PUFFS; k++) {
                for (int y = 0; y < PUFF_SIZE; y++) {
                    for (int x = 0; x < PUFF_SIZE; x++) {
                        double v = Math.max(0.0, Math.min(1.0, puff(k, x, y) / PUFF_SCALE));
                        pb.put((short) Math.round(v * 65535.0));
                    }
                }
            }
            pb.flip();
            for (int i = 0; i < BLACKBODY_SIZE; i++) {
                double[] c = blackbody(blackbodyT(i));
                bb.put((float) c[0]).put((float) c[1]).put((float) c[2]);
            }
            bb.flip();
            noiseTexture = RealFxGl.texture3d(NOISE_SIZE, nb);
            puffTexture = RealFxGl.textureArray(PUFF_SIZE, PUFF_SIZE, PUFFS, pb);
            blackbodyTexture = RealFxGl.table(BLACKBODY_SIZE, bb);
        } finally {
            MemoryUtil.memFree(nb);
            MemoryUtil.memFree(pb);
            MemoryUtil.memFree(bb);
        }
    }

    public static int noiseTexture() {
        return noiseTexture;
    }

    public static int puffTexture() {
        return puffTexture;
    }

    public static int blackbodyTexture() {
        return blackbodyTexture;
    }

    public static void close() {
        RealFxGl.deleteTexture(noiseTexture);
        RealFxGl.deleteTexture(puffTexture);
        RealFxGl.deleteTexture(blackbodyTexture);
        noiseTexture = 0;
        puffTexture = 0;
        blackbodyTexture = 0;
    }
}
