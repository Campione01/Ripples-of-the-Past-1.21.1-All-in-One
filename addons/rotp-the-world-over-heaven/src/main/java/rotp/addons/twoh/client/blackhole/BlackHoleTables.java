package rotp.addons.twoh.client.blackhole;

import rotp.addons.twoh.client.gl.GlUnpack;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;

/**
 * The three small tables the shader reads, made once at start-up (BLACKHOLE-FX.md 6.2; no texture files): the exact
 * weak-field bending, the blackbody colours, and the disc's turbulence. The tables are pure and tested by the contract;
 * {@link #upload} turns them into textures on the render thread.
 */
public final class BlackHoleTables {
    public static final int WEAK_SIZE = 512;
    public static final double WEAK_B_MIN = 3.2;
    public static final double WEAK_B_MAX = 40000.0;
    public static final int BLACKBODY_SIZE = 512;
    public static final double T_MIN = 500.0;
    public static final double T_MAX = 80000.0;
    public static final int NOISE_WIDTH = 512;
    public static final int NOISE_HEIGHT = 256;
    /** Lattice cells across the noise texture's width and height at its first octave. */
    public static final int NOISE_CELLS_X = 64;
    public static final int NOISE_CELLS_Y = 18;

    private static int weakTexture;
    private static int blackbodyTexture;
    private static int noiseTexture;

    private BlackHoleTables() {}

    // ---- weak field ----

    /** The exact total bending (radians) of a path from infinity to infinity with impact parameter {@code b} (rs). */
    public static double weakBend(double b) {
        double u1 = 1.0 / b;
        for (int k = 0; k < 60; k++) {
            u1 = Math.sqrt(1.0 / (b * b) + u1 * u1 * u1);
        }
        int m = 4000;
        double sum = 0.0;
        for (int k = 0; k < m; k++) {
            double th = (k + 0.5) / m * Math.PI / 2.0;
            double u = u1 * Math.sin(th);
            sum += u1 * Math.cos(th) / Math.sqrt(1.0 / (b * b) - u * u + u * u * u);
        }
        return 2.0 * sum * Math.PI / 2.0 / m - Math.PI;
    }

    /** The impact parameter of table entry {@code i}. */
    public static double weakB(int i) {
        return Math.exp(Math.log(WEAK_B_MIN) + (Math.log(WEAK_B_MAX) - Math.log(WEAK_B_MIN)) * i / (WEAK_SIZE - 1));
    }

    public static float[] weakTable() {
        float[] out = new float[WEAK_SIZE];
        for (int i = 0; i < WEAK_SIZE; i++) {
            out[i] = (float) weakBend(weakB(i));
        }
        return out;
    }

    // ---- blackbody: Planck x CIE 1931 (Wyman et al. fit) -> linear sRGB ----

    private static double lobe(double x, double mu, double s1, double s2) {
        double s = x < mu ? s1 : s2;
        return Math.exp(-0.5 * ((x - mu) / s) * ((x - mu) / s));
    }

    /** Linear sRGB of a blackbody at {@code t} kelvin, unnormalised, and its luminance: {r, g, b, Y}. */
    public static double[] blackbody(double t) {
        double x = 0.0;
        double y = 0.0;
        double z = 0.0;
        for (double l = 380.0; l <= 780.0; l += 2.0) {
            double b = 1.0 / (Math.pow(l, 5) * Math.expm1(1.4388e7 / (l * t)));
            x += b * (1.056 * lobe(l, 599.8, 37.9, 31.0) + 0.362 * lobe(l, 442.0, 16.0, 26.7)
                    - 0.065 * lobe(l, 501.1, 20.4, 26.2));
            y += b * (0.821 * lobe(l, 568.8, 46.9, 40.5) + 0.286 * lobe(l, 530.9, 16.3, 31.1));
            z += b * (1.217 * lobe(l, 437.0, 11.8, 36.0) + 0.681 * lobe(l, 459.0, 26.0, 13.8));
        }
        double r = Math.max(0.0, 3.2406 * x - 1.5372 * y - 0.4986 * z);
        double g = Math.max(0.0, -0.9689 * x + 1.8758 * y + 0.0415 * z);
        double bl = Math.max(0.0, 0.0557 * x - 0.2040 * y + 1.0570 * z);
        return new double[] {r, g, bl, 0.2126 * r + 0.7152 * g + 0.0722 * bl};
    }

    public static double blackbodyT(int i) {
        return Math.exp(Math.log(T_MIN) + (Math.log(T_MAX) - Math.log(T_MIN)) * i / (BLACKBODY_SIZE - 1));
    }

    /** RGBA per entry: the colour with luminance 1, and its luminance relative to the disc's inner edge (T_IN). */
    public static float[] blackbodyTable() {
        float[] out = new float[BLACKBODY_SIZE * 4];
        double yIn = blackbody(BlackHoleTimeline.T_IN)[3];
        for (int i = 0; i < BLACKBODY_SIZE; i++) {
            double[] c = blackbody(blackbodyT(i));
            out[i * 4] = (float) (c[0] / c[3]);
            out[i * 4 + 1] = (float) (c[1] / c[3]);
            out[i * 4 + 2] = (float) (c[2] / c[3]);
            out[i * 4 + 3] = (float) (c[3] / yIn);
        }
        return out;
    }

    /** A blackbody colour with its largest channel at {@code peak}, in display (sRGB) values: for the motes. */
    public static int displayColor(double t, double peak) {
        double[] c = blackbody(Math.max(T_MIN, Math.min(t, 79000.0)));
        double max = Math.max(c[0], Math.max(c[1], c[2]));
        int rgb = 0;
        for (int k = 0; k < 3; k++) {
            double v = Math.pow(Math.min(1.0, Math.max(0.0, c[k] / max * peak)), 1.0 / 2.2);
            rgb = rgb << 8 | (int) Math.round(v * 255.0);
        }
        return rgb;
    }

    // ---- the disc's turbulence: four octaves of value noise, tileable ----

    private static int hash(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 2147483647;
        h = (h ^ (h >>> 13)) * 1274126177;
        return h ^ (h >>> 16);
    }

    private static double vnoise(double x, double y, int px, int py, int seed) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        double fx = x - ix;
        double fy = y - iy;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double[] c = new double[4];
        for (int k = 0; k < 4; k++) {
            int xx = Math.floorMod(ix + (k & 1), px);
            int yy = Math.floorMod(iy + (k >> 1), py);
            c[k] = (hash(xx, yy, seed) & 0xFFFFFF) / 16777216.0;
        }
        return (c[0] * (1 - fx) + c[1] * fx) * (1 - fy) + (c[2] * (1 - fx) + c[3] * fx) * fy;
    }

    /** 0..255 per texel, row by row. */
    public static byte[] noiseTable() {
        byte[] out = new byte[NOISE_WIDTH * NOISE_HEIGHT];
        for (int y = 0; y < NOISE_HEIGHT; y++) {
            for (int x = 0; x < NOISE_WIDTH; x++) {
                double t = 0.0;
                double amp = 1.0;
                double ws = 0.0;
                int px = NOISE_CELLS_X;
                int py = NOISE_CELLS_Y;
                for (int o = 0; o < 4; o++) {
                    t += amp * vnoise(x * px / (double) NOISE_WIDTH, y * py / (double) NOISE_HEIGHT, px, py, 7 * o);
                    ws += amp;
                    amp *= 0.55;
                    px *= 2;
                    py *= 2;
                }
                out[y * NOISE_WIDTH + x] = (byte) Math.round(t / ws * 255.0);
            }
        }
        return out;
    }

    // ---- textures ----

    static boolean ready() {
        return weakTexture != 0 && blackbodyTexture != 0 && noiseTexture != 0;
    }

    static int weak() {
        return weakTexture;
    }

    static int blackbodyLut() {
        return blackbodyTexture;
    }

    static int noise() {
        return noiseTexture;
    }

    /** On the render thread, once: the three textures. */
    static void upload() {
        RenderSystem.assertOnRenderThread();
        if (ready()) {
            return;
        }
        weakTexture = floatTexture(GL30C.GL_R32F, GL11C.GL_RED, WEAK_SIZE, weakTable());
        blackbodyTexture = floatTexture(GL30C.GL_RGBA32F, GL11C.GL_RGBA, BLACKBODY_SIZE, blackbodyTable());
        byte[] n = noiseTable();
        ByteBuffer buf = MemoryUtil.memAlloc(n.length);
        try {
            buf.put(n).flip();
            noiseTexture = GlStateManager._genTexture();
            GlStateManager._bindTexture(noiseTexture);
            GlUnpack.texImage2D(GL11C.GL_TEXTURE_2D, 0, GL30C.GL_R8, NOISE_WIDTH, NOISE_HEIGHT, GL11C.GL_RED,
                    GL11C.GL_UNSIGNED_BYTE, buf, 1);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR_MIPMAP_LINEAR);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL11C.GL_REPEAT);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL11C.GL_REPEAT);
            GL30C.glGenerateMipmap(GL11C.GL_TEXTURE_2D);
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    private static int floatTexture(int internal, int format, int width, float[] data) {
        FloatBuffer buf = MemoryUtil.memAllocFloat(data.length);
        try {
            buf.put(data).flip();
            int id = GlStateManager._genTexture();
            GlStateManager._bindTexture(id);
            GlUnpack.texImage2D(GL11C.GL_TEXTURE_2D, 0, internal, width, 1, format, GL11C.GL_FLOAT, buf, 4);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
            return id;
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    static void close() {
        RenderSystem.assertOnRenderThread();
        for (int id : new int[] {weakTexture, blackbodyTexture, noiseTexture}) {
            if (id != 0) {
                GlStateManager._deleteTexture(id);
            }
        }
        weakTexture = 0;
        blackbodyTexture = 0;
        noiseTexture = 0;
    }
}
