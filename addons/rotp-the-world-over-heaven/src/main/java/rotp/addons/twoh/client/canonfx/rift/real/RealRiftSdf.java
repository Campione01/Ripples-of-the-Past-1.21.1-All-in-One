package rotp.addons.twoh.client.canonfx.rift.real;

import java.util.Arrays;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.rift.RiftAtlas;

/**
 * The rifts' distance field (CANON-FX.md 12.4.7; realfx_items.sprite_sdf), pure: for each sprite of the mask atlas, its
 * opening mask (alpha 128 and over) made four times finer, smoothed twice over half a texel (a 5-wide box, edges
 * repeated), cut at one half, and the exact distance from each sample to the nearest outline cell's centre, in texels,
 * positive inside; two samples a texel. Laid out as the atlas is (512 x 512), every sample outside a sprite at
 * {@link #OUTSIDE}. The distances come from a squared distance transform on an eight-times-finer lattice where the
 * outline centres and the samples are both lattice points, so they are the prototype's brute-force distances exactly.
 */
@OnlyIn(Dist.CLIENT)
public final class RealRiftSdf {
    public static final int UP = 4;
    public static final int STORE = 2;
    public static final int SIZE = RiftAtlas.SIZE * STORE;
    public static final float OUTSIDE = -1000.0F;
    private static final int LATTICE = 8;

    /** The field (row 0 first, as the atlas's row 0) and each sprite's largest value. */
    public record Field(float[] values, float[] maxima) {}

    private RealRiftSdf() {}

    /** {@code alpha}: the atlas's alpha, 256 x 256, row 0 first. */
    public static Field bake(int[] alpha) {
        float[] out = new float[SIZE * SIZE];
        Arrays.fill(out, OUTSIDE);
        float[] maxima = new float[RiftAtlas.COUNT];
        for (int s = 0; s < RiftAtlas.COUNT; s++) {
            int[] c = cell(s);
            float[] f = sprite(alpha, c[0], c[1], c[2], c[3]);
            float m = -Float.MAX_VALUE;
            int ww = c[2] * STORE;
            int hh = c[3] * STORE;
            for (int y = 0; y < hh; y++) {
                for (int x = 0; x < ww; x++) {
                    float v = f[y * ww + x];
                    out[(c[1] * STORE + y) * SIZE + c[0] * STORE + x] = v;
                    m = Math.max(m, v);
                }
            }
            maxima[s] = m;
        }
        return new Field(out, maxima);
    }

    /** The atlas cell of a sprite: x, y, w, h in texels. */
    public static int[] cell(int sprite) {
        int x0 = Math.round(RiftAtlas.u0(sprite) * RiftAtlas.SIZE);
        int y0 = Math.round(RiftAtlas.v0(sprite) * RiftAtlas.SIZE);
        int x1 = Math.round(RiftAtlas.u1(sprite) * RiftAtlas.SIZE);
        int y1 = Math.round(RiftAtlas.v1(sprite) * RiftAtlas.SIZE);
        return new int[] {x0, y0, x1 - x0, y1 - y0};
    }

    /** One sprite's field, (2h) x (2w), row 0 first. */
    static float[] sprite(int[] alpha, int x0, int y0, int w, int h) {
        int uw = w * UP;
        int uh = h * UP;
        double[] up = new double[uw * uh];
        for (int y = 0; y < uh; y++) {
            for (int x = 0; x < uw; x++) {
                up[y * uw + x] = alpha[(y0 + y / UP) * RiftAtlas.SIZE + x0 + x / UP] >= 128 ? 1.0 : 0.0;
            }
        }
        for (int pass = 0; pass < 2; pass++) {
            up = box(up, uw, uh, UP / 2, true);
            up = box(up, uw, uh, UP / 2, false);
        }
        boolean[] inside = new boolean[uw * uh];
        for (int i = 0; i < inside.length; i++) {
            inside[i] = up[i] > 0.5;
        }
        // outline cells: inside with a 4-neighbour outside (beyond the sprite counts as outside)
        int lw = uw * 2;
        int lh = uh * 2;
        double[] d2 = new double[lw * lh];
        Arrays.fill(d2, Double.POSITIVE_INFINITY);
        boolean any = false;
        for (int y = 0; y < uh; y++) {
            for (int x = 0; x < uw; x++) {
                if (!inside[y * uw + x]) continue;
                boolean edge = !at(inside, uw, uh, x - 1, y) || !at(inside, uw, uh, x + 1, y) || !at(inside, uw, uh, x, y - 1)
                        || !at(inside, uw, uh, x, y + 1);
                if (edge) {
                    d2[(2 * y + 1) * lw + 2 * x + 1] = 0.0;
                    any = true;
                }
            }
        }
        float[] out = new float[(h * STORE) * (w * STORE)];
        if (!any) {
            Arrays.fill(out, OUTSIDE);
            return out;
        }
        transform(d2, lw, lh);
        int ww = w * STORE;
        for (int gy = 0; gy < h * STORE; gy++) {
            for (int gx = 0; gx < ww; gx++) {
                // the sample at (g + 0.5) / 2 texels: lattice point 4g + 2, its fine cell 2g + 1
                double dist = Math.sqrt(d2[(4 * gy + 2) * lw + 4 * gx + 2]) / LATTICE;
                boolean in = inside[Math.min(2 * gy + 1, uh - 1) * uw + Math.min(2 * gx + 1, uw - 1)];
                out[gy * ww + gx] = (float) (in ? dist : -dist);
            }
        }
        return out;
    }

    private static boolean at(boolean[] m, int w, int h, int x, int y) {
        return x >= 0 && y >= 0 && x < w && y < h && m[y * w + x];
    }

    /** blackhole_fx.box_blur along one axis: the mean of 2r + 1 cells, the edge cells repeated. */
    private static double[] box(double[] a, int w, int h, int r, boolean alongY) {
        double[] out = new double[a.length];
        int n = alongY ? h : w;
        int lines = alongY ? w : h;
        for (int l = 0; l < lines; l++) {
            for (int i = 0; i < n; i++) {
                double sum = 0.0;
                for (int k = -r; k <= r; k++) {
                    int j = Math.max(0, Math.min(n - 1, i + k));
                    sum += alongY ? a[j * w + l] : a[l * w + j];
                }
                if (alongY) out[i * w + l] = sum / (2 * r + 1); else out[l * w + i] = sum / (2 * r + 1);
            }
        }
        return out;
    }

    /** Squared Euclidean distance transform (Felzenszwalb and Huttenlocher), columns then rows, in place. */
    static void transform(double[] f, int w, int h) {
        double[] col = new double[Math.max(w, h)];
        double[] res = new double[Math.max(w, h)];
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) col[y] = f[y * w + x];
            line(col, res, h);
            for (int y = 0; y < h; y++) f[y * w + x] = res[y];
        }
        for (int y = 0; y < h; y++) {
            System.arraycopy(f, y * w, col, 0, w);
            line(col, res, w);
            System.arraycopy(res, 0, f, y * w, w);
        }
    }

    private static void line(double[] f, double[] d, int n) {
        int[] v = new int[n];
        double[] z = new double[n + 1];
        int k = 0;
        int first = -1;
        for (int q = 0; q < n; q++) {
            if (f[q] != Double.POSITIVE_INFINITY) {
                first = q;
                break;
            }
        }
        if (first < 0) {
            Arrays.fill(d, 0, n, Double.POSITIVE_INFINITY);
            return;
        }
        v[0] = first;
        z[0] = Double.NEGATIVE_INFINITY;
        z[1] = Double.POSITIVE_INFINITY;
        for (int q = first + 1; q < n; q++) {
            if (f[q] == Double.POSITIVE_INFINITY) continue;
            double s;
            while (true) {
                s = ((f[q] + (double) q * q) - (f[v[k]] + (double) v[k] * v[k])) / (2.0 * q - 2.0 * v[k]);
                if (s <= z[k]) {
                    k--;
                } else {
                    break;
                }
            }
            k++;
            v[k] = q;
            z[k] = s;
            z[k + 1] = Double.POSITIVE_INFINITY;
        }
        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) k++;
            double dq = q - v[k];
            d[q] = dq * dq + f[v[k]];
        }
    }
}
