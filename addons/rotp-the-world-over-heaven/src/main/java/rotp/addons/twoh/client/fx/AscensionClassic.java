package rotp.addons.twoh.client.fx;

import java.util.List;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * Draws AscensionRelics' things with the canon FX's quads: the relics as full-bright pixel-toned boxes (a pale top with a
 * white-gold rim, gold sides lit at the top and deep at the bottom, a deep gold underside), the halo and the press's
 * star as camera-facing pixel sprites of added light (one quad per run of equal texels), the gold squares as added
 * camera-facing squares.
 */
@OnlyIn(Dist.CLIENT)
public final class AscensionClassic {
    private static final float[][] HALO = AscensionRelics.halo();
    private static final float[][] STAR = AscensionRelics.star();

    private AscensionClassic() {}

    public static void render(FxDraw.Ctx ctx, List<AscensionRelics.Prim> prims) {
        VertexConsumer added = null;
        VertexConsumer solid = null;
        for (AscensionRelics.Prim p : prims) {
            switch (p.kind()) {
                case HALO, STAR -> {
                    added = added != null ? added : ctx.additive();
                    sprite(added, ctx, p.at(), (float) p.size(), p.kind() == AscensionRelics.Kind.HALO ? HALO : STAR,
                            p.kind() == AscensionRelics.Kind.HALO ? 16 : 32, (float) p.amount());
                }
                case MOTE -> {
                    added = added != null ? added : ctx.additive();
                    if (p.amount() > 0.0) {
                        FxDraw.squareAt(added, ctx, p.at().x, p.at().y, p.at().z, (float) p.size() * 0.5F,
                                FxDraw.premultiply(p.rgb(), (float) p.amount()));
                    }
                }
                case RELIC -> {
                    solid = solid != null ? solid : ctx.opaque();
                    relic(solid, ctx, p.index(), p.at(), p.size(), p.params());
                }
                default -> { }
            }
        }
    }

    /** A camera-facing n x n sprite of size blocks at a world point; each texel's colour times its alpha and strength. */
    static void sprite(VertexConsumer out, FxDraw.Ctx ctx, Vec3 at, float size, float[][] texels, int n, float strength) {
        if (strength <= 0.0F || size <= 0.0F) {
            return;
        }
        float cell = size / n;
        Vector3f r = new Vector3f(ctx.left()).negate();
        Vector3f u = new Vector3f(ctx.up());
        float ox = ctx.rx(at.x);
        float oy = ctx.ry(at.y);
        float oz = ctx.rz(at.z);
        PoseStack.Pose pose = ctx.pose();
        for (int j = 0; j < n; j++) {
            int i = 0;
            while (i < n) {
                float[] c = texels[j * n + i];
                int i1 = i + 1;
                while (i1 < n && java.util.Arrays.equals(texels[j * n + i1], c)) {
                    i1++;
                }
                if (c[3] > 0.0F) {
                    float k = c[3] * strength;
                    int argb = 0xFF000000 | clamp(c[0] * k) << 16 | clamp(c[1] * k) << 8 | clamp(c[2] * k);
                    float x0 = (i - n / 2.0F) * cell;
                    float x1 = (i1 - n / 2.0F) * cell;
                    float y0 = (n / 2.0F - j - 1) * cell;
                    float y1 = (n / 2.0F - j) * cell;
                    // counter-clockwise as seen from the camera, as FxDraw.square
                    corner(out, pose, ox, oy, oz, r, u, x0, y1, argb);
                    corner(out, pose, ox, oy, oz, r, u, x0, y0, argb);
                    corner(out, pose, ox, oy, oz, r, u, x1, y0, argb);
                    corner(out, pose, ox, oy, oz, r, u, x1, y1, argb);
                }
                i = i1;
            }
        }
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, float ox, float oy, float oz, Vector3f r, Vector3f u,
                               float x, float y, int argb) {
        FxDraw.vertex(out, pose, ox + r.x() * x + u.x() * y, oy + r.y() * x + u.y() * y, oz + r.z() * x + u.z() * y, 0, 0,
                argb, 0, 1, 0);
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255.0F)));
    }

    /**
     * Relic k, its largest side size blocks, turned by m (3 x 3, row-major), at a world point: every face of its boxes,
     * wound outward as FxDraw.box, toned as the prototype's face_texture (realm55_ascension.py).
     */
    static void relic(VertexConsumer out, FxDraw.Ctx ctx, int k, Vec3 at, double size, double[] m) {
        if (size <= 0.0) {
            return;
        }
        double sc = size / AscensionRelics.extent(k);
        for (double[] b : AscensionRelics.boxes(k)) {
            double x0 = b[0];
            double y0 = b[1];
            double z0 = b[2];
            double x1 = b[3];
            double y1 = b[4];
            double z1 = b[5];
            // top: pale gold, a white-gold rim one texel wide
            top(out, ctx, at, sc, m, x0, z0, x1, z0 + 1, y1, AscensionRelics.WHITE_GOLD);
            top(out, ctx, at, sc, m, x0, z1 - 1, x1, z1, y1, AscensionRelics.WHITE_GOLD);
            top(out, ctx, at, sc, m, x0, z0 + 1, x0 + 1, z1 - 1, y1, AscensionRelics.WHITE_GOLD);
            top(out, ctx, at, sc, m, x1 - 1, z0 + 1, x1, z1 - 1, y1, AscensionRelics.WHITE_GOLD);
            top(out, ctx, at, sc, m, x0 + 1, z0 + 1, x1 - 1, z1 - 1, y1, AscensionRelics.GOLD_HI);
            // underside: deep gold
            quad(out, ctx, at, sc, m, new double[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}},
                    AscensionRelics.GOLD_DEEP);
            // sides: gold, the top texel row pale, the bottom one deep (one row high: deep)
            for (double[] row : rows(y0, y1)) {
                double lo = row[0];
                double hi = row[1];
                int c = (int) row[2];
                quad(out, ctx, at, sc, m, new double[][] {{x0, lo, z0}, {x0, hi, z0}, {x1, hi, z0}, {x1, lo, z0}}, c);
                quad(out, ctx, at, sc, m, new double[][] {{x0, lo, z1}, {x1, lo, z1}, {x1, hi, z1}, {x0, hi, z1}}, c);
                quad(out, ctx, at, sc, m, new double[][] {{x0, lo, z0}, {x0, lo, z1}, {x0, hi, z1}, {x0, hi, z0}}, c);
                quad(out, ctx, at, sc, m, new double[][] {{x1, lo, z0}, {x1, hi, z0}, {x1, hi, z1}, {x1, lo, z1}}, c);
            }
        }
    }

    /** The side rows of a box y0..y1 in texels: {from, to, colour}. */
    static double[][] rows(double y0, double y1) {
        double h = y1 - y0;
        if (h >= 3) {
            return new double[][] {{y0, y0 + 1, AscensionRelics.GOLD_DEEP}, {y0 + 1, y1 - 1, AscensionRelics.GOLD},
                    {y1 - 1, y1, AscensionRelics.GOLD_HI}};
        }
        if (h >= 2) {
            return new double[][] {{y0, y0 + 1, AscensionRelics.GOLD_DEEP}, {y1 - 1, y1, AscensionRelics.GOLD_HI}};
        }
        return new double[][] {{y0, y1, AscensionRelics.GOLD_DEEP}};
    }

    /** Part of a box's top at height y: the rectangle x0..x1, z0..z1 (nothing when empty). */
    private static void top(VertexConsumer out, FxDraw.Ctx ctx, Vec3 at, double sc, double[] m, double x0, double z0, double x1,
                            double z1, double y, int rgb) {
        if (x1 <= x0 || z1 <= z0) {
            return;
        }
        quad(out, ctx, at, sc, m, new double[][] {{x0, y, z0}, {x0, y, z1}, {x1, y, z1}, {x1, y, z0}}, rgb);
    }

    private static void quad(VertexConsumer out, FxDraw.Ctx ctx, Vec3 at, double sc, double[] m, double[][] corners, int rgb) {
        float[] p = new float[12];
        for (int i = 0; i < 4; i++) {
            double x = corners[i][0] * sc;
            double y = corners[i][1] * sc;
            double z = corners[i][2] * sc;
            p[i * 3] = ctx.rx(at.x + m[0] * x + m[1] * y + m[2] * z);
            p[i * 3 + 1] = ctx.ry(at.y + m[3] * x + m[4] * y + m[5] * z);
            p[i * 3 + 2] = ctx.rz(at.z + m[6] * x + m[7] * y + m[8] * z);
        }
        int argb = 0xFF000000 | rgb;
        FxDraw.quad(out, ctx.pose(), p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8], p[9], p[10], p[11], argb, 0, 1, 0);
    }
}
