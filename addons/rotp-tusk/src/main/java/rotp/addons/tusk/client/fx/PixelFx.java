package rotp.addons.tusk.client.fx;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Code-drawn effects on a square pixel grid in the effect's own plane (the project art rule: no smooth curves, no
 * soft falloff). A ring or arc is rasterised cell by cell; each lit cell is one flat quad.
 */
public final class PixelFx {
    /** The grid an effect of this extent uses: 32 cells across its full diameter, like a 32x32 texture. */
    public static float gridFor(float maxRadius) {
        return Math.max(1.0E-4F, maxRadius * 2.0F / 32.0F);
    }

    /** Alpha in quarter steps, so a fade reads as hard tiers. */
    public static float stepAlpha(float alpha) {
        float clamped = Math.max(0.0F, Math.min(1.0F, alpha));
        return Math.round(clamped * 4.0F) / 4.0F;
    }

    public static int color(int rgb, float alpha) {
        return FastColor.ARGB32.color(FastColor.as8BitChannel(stepAlpha(alpha)), rgb & 0xFFFFFF);
    }

    /**
     * A ring band: every cell whose centre lies between {@code radius - halfWidth} and {@code radius + halfWidth}
     * (both in world units) and whose angle is inside {@code [start, start + length]} (radians; length 2*PI or more
     * means the full circle). {@code u} and {@code v} span the plane; {@code pose} places it.
     */
    public static void arc(Matrix4f pose, VertexConsumer consumer, Vector3f origin, Vector3f u, Vector3f v,
            float radius, float halfWidth, float start, float length, float cell, int argb) {
        if (FastColor.ARGB32.alpha(argb) == 0) {
            return;
        }
        arcCells(radius, halfWidth, start, length, cell,
                (x, y) -> cellQuad(pose, consumer, origin, u, v, x, y, cell, argb));
    }

    /** Receives the lower-left corner of each lit cell, in plane units. */
    @FunctionalInterface
    public interface CellSink {
        void cell(float x, float y);
    }

    /** The cells of {@link #arc}, for callers with their own vertex format (particles). */
    public static void arcCells(float radius, float halfWidth, float start, float length, float cell, CellSink sink) {
        if (radius <= 0.0F || halfWidth <= 0.0F) {
            return;
        }
        float outer = radius + halfWidth;
        float inner = Math.max(0.0F, radius - halfWidth);
        int reach = (int) Math.ceil(outer / cell);
        boolean full = length >= Math.PI * 2.0;
        double from = normalise(start);
        for (int gx = -reach; gx < reach; gx++) {
            for (int gy = -reach; gy < reach; gy++) {
                float cx = (gx + 0.5F) * cell;
                float cy = (gy + 0.5F) * cell;
                float d = (float) Math.sqrt(cx * cx + cy * cy);
                if (d < inner || d > outer) {
                    continue;
                }
                if (!full) {
                    double offset = normalise(Math.atan2(cy, cx) - from);
                    if (offset > length) {
                        continue;
                    }
                }
                sink.cell(gx * cell, gy * cell);
            }
        }
    }

    /** Receives a lit cell of {@link #discBands} with its band. */
    @FunctionalInterface
    public interface BandSink {
        void cell(float x, float y, int band);
    }

    /**
     * The cells of {@code bands} equal concentric rings filling a disc of {@code radius}, in one walk of the grid: band
     * b is the ring {@link #arc} lights at radius (b + 0.5) / bands * radius with half width radius / bands / 2.
     */
    public static void discBands(float radius, int bands, float cell, BandSink sink) {
        if (radius <= 0.0F || bands <= 0) {
            return;
        }
        int reach = (int) Math.ceil(radius / cell);
        for (int gx = -reach; gx < reach; gx++) {
            for (int gy = -reach; gy < reach; gy++) {
                float cx = (gx + 0.5F) * cell;
                float cy = (gy + 0.5F) * cell;
                float d = (float) Math.sqrt(cx * cx + cy * cy);
                if (d > radius) {
                    continue;
                }
                sink.cell(gx * cell, gy * cell, Math.min(bands - 1, (int) (d / radius * bands)));
            }
        }
    }

    /** One lit cell with its lower-left corner at (x, y) in plane units. */
    public static void cellQuad(Matrix4f pose, VertexConsumer consumer, Vector3f origin, Vector3f u, Vector3f v,
            float x, float y, float cell, int argb) {
        corner(pose, consumer, origin, u, v, x, y, argb);
        corner(pose, consumer, origin, u, v, x + cell, y, argb);
        corner(pose, consumer, origin, u, v, x + cell, y + cell, argb);
        corner(pose, consumer, origin, u, v, x, y + cell, argb);
    }

    /** A run of whole cells merged into one quad: the rectangle (x0, y0)-(x1, y1) in plane units. */
    public static void rect(Matrix4f pose, VertexConsumer consumer, Vector3f origin, Vector3f u, Vector3f v,
            float x0, float y0, float x1, float y1, int argb) {
        if (FastColor.ARGB32.alpha(argb) == 0) {
            return;
        }
        corner(pose, consumer, origin, u, v, x0, y0, argb);
        corner(pose, consumer, origin, u, v, x1, y0, argb);
        corner(pose, consumer, origin, u, v, x1, y1, argb);
        corner(pose, consumer, origin, u, v, x0, y1, argb);
    }

    /** A straight band of whole cells from (x0, y0) to (x1, y1) in plane units, {@code thickness} cells wide. */
    public static void line(Matrix4f pose, VertexConsumer consumer, Vector3f origin, Vector3f u, Vector3f v,
            float x0, float y0, float x1, float y1, int thickness, float cell, int argb) {
        int ax = Math.round(x0 / cell);
        int ay = Math.round(y0 / cell);
        int bx = Math.round(x1 / cell);
        int by = Math.round(y1 / cell);
        int dx = Math.abs(bx - ax);
        int dy = -Math.abs(by - ay);
        int sx = ax < bx ? 1 : -1;
        int sy = ay < by ? 1 : -1;
        int err = dx + dy;
        int width = Math.max(1, thickness);
        int half = (width - 1) / 2;
        while (true) {
            for (int t = -half; t < width - half; t++) {
                if (dx >= -dy) {
                    cellQuad(pose, consumer, origin, u, v, ax * cell, (ay + t) * cell, cell, argb);
                } else {
                    cellQuad(pose, consumer, origin, u, v, (ax + t) * cell, ay * cell, cell, argb);
                }
            }
            if (ax == bx && ay == by) {
                break;
            }
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                ax += sx;
            }
            if (e2 <= dx) {
                err += dx;
                ay += sy;
            }
        }
    }

    private static void corner(Matrix4f pose, VertexConsumer consumer, Vector3f origin, Vector3f u, Vector3f v,
            float x, float y, int argb) {
        // the whole entity vertex the flat type takes; a position-colour glow skips what it lacks
        consumer.addVertex(pose, origin.x + u.x * x + v.x * y, origin.y + u.y * x + v.y * y,
                origin.z + u.z * x + v.z * y).setColor(argb).setUv(0.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
    }

    private static double normalise(double angle) {
        double full = Math.PI * 2.0;
        double result = angle % full;
        return result < 0.0 ? result + full : result;
    }

    private PixelFx() {}
}
