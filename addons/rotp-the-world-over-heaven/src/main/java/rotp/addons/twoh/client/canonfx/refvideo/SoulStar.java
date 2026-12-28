package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * The soul of an erosion death as a star (ADDENDUM-55 section 2, rhythm from "erase-soul"; CANON-FX 3.6 keeps its arc,
 * its flight time by distance and its fallback): a gold flash at the victim for 2 ticks; a white-blue star with a cross
 * of light, twinkling every third tick, that hangs where it rose and then rushes in along the arc (k = u^2.2), its
 * arms growing as it nears; a thin pale-blue streak and eight puffs of black vapour behind; with a corpse part a gold
 * four-point glint 3 ticks behind; at the arrival a large cross that shrinks in 4 ticks and six sparkles. With no
 * eroder on this client it rises to the fallback and fades (1 - k): gone by the arrival, so it has none. Pure up to
 * {@link #drawClassic}.
 */
public final class SoulStar {
    public static final double EASE = 2.2;
    public static final float FLASH = 2.0F;
    public static final float ARRIVAL = 4.0F;
    public static final float GOLD_DELAY = 3.0F;
    public static final double LIFT = 1.5;
    public static final int TRAIL = 8;
    public static final int STREAK = 5;
    public static final int SPARKLES = 6;
    public static final int STAR_WHITE = 0xF3F6FF;
    public static final int STAR_ARM = 0xC9D8FF;
    public static final int STAR_BLUE = 0x8FA6FF;
    public static final int VAPOUR = 0x0A0710;
    public static final int GOLD = 0xF4C95D;
    public static final int GOLD_CORE = 0xFFF1B8;
    static final double PX = 1.0 / 16.0;
    static final int[] ARRIVAL_ARMS = {6, 4, 2, 1};
    static final int[] BURST_RAYS = {10, 7, 3};

    /**
     * One draw of the classic picture: texels added at a point (squareArgb 0), or one translucent square of
     * half-size {@code half} blocks (texels null).
     */
    public record Draw(Vec3 at, Long2IntLinkedOpenHashMap texels, float half, int squareArgb) {}

    private SoulStar() {}

    /** Along the arc at t ticks of a flight of {@code duration}: slow first, then a rush; 1 at the same tick as before. */
    public static double k(double t, double duration) {
        double u = Math.max(0.0, Math.min(1.0, t / duration));
        return Math.pow(u, EASE);
    }

    /** Twinkle: every third tick the arms are 0.6 as long. */
    public static double twinkle(double t) {
        return Math.floorMod((long) Math.floor(t), 3L) == 1 ? 0.6 : 1.0;
    }

    /** Arm length in texels: base + grow, twinkling, at least 1 (refvideo_proto.star_arm; rounds half to even). */
    public static int arm(double t, double base, double grow) {
        return Math.max(1, (int) Math.rint((base + grow) * twinkle(t)));
    }

    /** The flying star's arm: 2 texels far off, 6 when it arrives. */
    public static int soulArm(double t, double k) {
        return arm(t, 2.0, 4.0 * k);
    }

    /** The arrival's cross, 0 when over (since: ticks after the arrival). */
    public static int arrivalArm(double since) {
        return since < 0 || since >= ARRIVAL ? 0 : ARRIVAL_ARMS[(int) since];
    }

    /** The star's texels: a 2 x 2 white core and a cross of arms (pale blue, blue at the tips); diag adds 4 corners. */
    public static Long2IntLinkedOpenHashMap texels(int arm, boolean diag) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        put(out, 0, 0, STAR_WHITE);
        put(out, 1, 0, STAR_WHITE);
        put(out, 0, 1, STAR_WHITE);
        put(out, 1, 1, STAR_WHITE);
        for (int m = 1; m <= arm; m++) {
            int col = m == 1 ? STAR_WHITE : m == arm ? STAR_BLUE : STAR_ARM;
            put(out, 1 + m, 0, col);
            put(out, -m, 0, col);
            put(out, 0, 1 + m, col);
            put(out, 0, -m, col);
            if (m == 1) {
                put(out, 1 + m, 1, col);
                put(out, -m, 1, col);
                put(out, 1, 1 + m, col);
                put(out, 1, -m, col);
            }
        }
        if (diag) {
            put(out, 2, 2, STAR_ARM);
            put(out, -1, -1, STAR_ARM);
            put(out, 2, -1, STAR_ARM);
            put(out, -1, 2, STAR_ARM);
        }
        return out;
    }

    /** A one-texel sparkle with four arm texels. */
    public static Long2IntLinkedOpenHashMap sparkle() {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        put(out, 0, 0, STAR_WHITE);
        put(out, 1, 0, STAR_ARM);
        put(out, -1, 0, STAR_ARM);
        put(out, 0, 1, STAR_ARM);
        put(out, 0, -1, STAR_ARM);
        return out;
    }

    /** The gold glint: a pale core and arms of 2 texels on even ticks, 1 on odd ones. */
    public static Long2IntLinkedOpenHashMap glint(double t) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        put(out, 0, 0, GOLD_CORE);
        int tw = Math.floorMod((long) Math.floor(t), 2L) == 0 ? 2 : 1;
        for (int m = 1; m <= tw; m++) {
            put(out, m, 0, GOLD);
            put(out, -m, 0, GOLD);
            put(out, 0, m, GOLD);
            put(out, 0, -m, GOLD);
        }
        return out;
    }

    /** The gold flash, {@code age} 0..3: a white 4 x 4 core and eight rays (refvideo_proto.gold_burst). */
    public static Long2IntLinkedOpenHashMap goldBurst(double age) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        if (age < 0 || age >= 3) {
            return out;
        }
        int ray = BURST_RAYS[(int) age];
        for (int i = -1; i < 3; i++) {
            for (int j = -1; j < 3; j++) {
                put(out, i, j, 0xFFFFFF);
            }
        }
        for (int r = 0; r < 8; r++) {
            double a = r * Math.PI / 4.0;
            double c = Math.cos(a);
            double s = Math.sin(a);
            for (int m = 2; m <= ray; m++) {
                int i = (int) Math.rint(c * m) + (c > 0.1 ? 1 : 0);
                int j = (int) Math.rint(s * m) + (s > 0.1 ? 1 : 0);
                put(out, i, j, m < ray * 0.6 ? GOLD_CORE : GOLD);
            }
        }
        return out;
    }

    private static void put(Long2IntLinkedOpenHashMap m, int i, int j, int colour) {
        m.put(MarkCracks.pack(i, j), colour);
    }

    /** The classic arc (ErosionWisp.arc in double): a quadratic from a to b, its middle lifted 1.5. */
    public static Vec3 arc(Vec3 a, Vec3 b, double k) {
        Vec3 m = a.add(b).scale(0.5).add(0.0, LIFT, 0.0);
        double u = 1.0 - k;
        return a.scale(u * u).add(m.scale(2.0 * u * k)).add(b.scale(k * k));
    }

    /**
     * The classic picture at t ticks of a flight of {@code duration} from {@code from} to {@code to}, for a camera
     * looking along {@code fwd} with the given right and up: in the mock's order (refvideo_mock.soul_classic).
     */
    public static List<Draw> draws(Vec3 from, Vec3 to, double t, double duration, boolean corpse, boolean eroder,
                                   Vector3f fwd, Vector3f right, Vector3f up) {
        List<Draw> out = new ArrayList<>();
        double k = k(t, duration);
        float fade = eroder ? 1.0F : (float) Math.max(0.0, 1.0 - k);
        if (fade <= 0.0F) {
            return out;
        }
        if (t < FLASH) {
            out.add(new Draw(toward(from, fwd, 0.3), dim(goldBurst(t + 1.0), fade), 0, 0));
        }
        if (k > 0 && k < 1) {
            for (int i = 0; i < TRAIL; i++) {
                Vec3 p = arc(from, to, Math.max(0.0, k - (i + 1) * 0.03));
                out.add(new Draw(p, null, (float) ((i < 3 ? 2 : 1) * PX * 0.5),
                        argb(VAPOUR, 0.9F * (1.0F - i / (float) TRAIL) * fade)));
            }
            for (int i = 1; i <= STREAK; i++) {
                Long2IntLinkedOpenHashMap one = new Long2IntLinkedOpenHashMap();
                put(one, 0, 0, i < 3 ? STAR_ARM : STAR_BLUE);
                out.add(new Draw(arc(from, to, Math.max(0.0, k - i * 0.025)), dim(one, fade), 0, 0));
            }
            out.add(new Draw(arc(from, to, k), dim(texels(soulArm(t, k), false), fade), 0, 0));
        }
        if (corpse && t >= GOLD_DELAY) {
            double kg = k(t - GOLD_DELAY, duration);
            if (kg > 0 && kg < 1) {
                out.add(new Draw(arc(from, to, kg), dim(glint(t), fade), 0, 0));
            }
        }
        double since = t - duration;
        int a = arrivalArm(since);
        if (a > 0) {
            out.add(new Draw(toward(to, fwd, 0.35), texels(a, since < 1), 0, 0));
            Vec3 c = toward(to, fwd, 0.3);
            for (int i = 0; i < SPARKLES; i++) {
                double ang = 2.0 * Math.PI * i / SPARKLES;
                double x = Math.cos(ang) * 0.45;
                double y = Math.sin(ang) * 0.45 + 0.05 * since;
                out.add(new Draw(c.add(right.x() * x + up.x() * y, right.y() * x + up.y() * y,
                        right.z() * x + up.z() * y), sparkle(), 0, 0));
            }
        }
        return out;
    }

    /**
     * The parts of the square {@code draws.get(index)} that no later texel draw covers as seen from {@code eye}:
     * rectangles {x0, y0, x1, y1} in blocks right and up of the square's centre, in its plane. The squares go to the
     * translucent queue, which is composited after the added light whatever the order of the calls, so a square leaves
     * out what the draws after it cover and the list's order still holds: the star stays over its vapour.
     */
    public static List<double[]> uncovered(List<Draw> draws, int index, Vec3 eye, Vector3f fwd, Vector3f right,
                                           Vector3f up) {
        Draw square = draws.get(index);
        double h = square.half();
        List<double[]> pieces = new ArrayList<>();
        pieces.add(new double[] {-h, -h, h, h});
        Vec3 c = square.at().subtract(eye);
        double depth = dot(c, fwd);
        if (depth <= 0.0) {
            return pieces;
        }
        for (int n = index + 1; n < draws.size() && !pieces.isEmpty(); n++) {
            Draw d = draws.get(n);
            if (d.texels() == null) {
                continue;
            }
            Vec3 o = d.at().subtract(eye);
            double od = dot(o, fwd);
            if (od <= 0.0) {
                continue;
            }
            // both planes face the camera, so the eye maps the texel plane onto the square's by the ratio of depths
            double s = depth / od;
            double ox = dot(o, right) * s - dot(c, right);
            double oy = dot(o, up) * s - dot(c, up);
            double step = PX * s;
            for (long key : d.texels().keySet()) {
                int i = MarkCracks.unpackI(key);
                int j = MarkCracks.unpackJ(key);
                pieces = cut(pieces, ox + i * step, oy + j * step, ox + (i + 1) * step, oy + (j + 1) * step);
            }
        }
        return pieces;
    }

    /** The rectangles less one hole: each one that meets it splits into at most four. */
    static List<double[]> cut(List<double[]> pieces, double x0, double y0, double x1, double y1) {
        List<double[]> out = new ArrayList<>(pieces.size() + 3);
        for (double[] p : pieces) {
            if (x0 >= p[2] || x1 <= p[0] || y0 >= p[3] || y1 <= p[1]) {
                out.add(p);
                continue;
            }
            double lo = Math.max(p[1], y0);
            double hi = Math.min(p[3], y1);
            if (p[1] < lo) out.add(new double[] {p[0], p[1], p[2], lo});
            if (hi < p[3]) out.add(new double[] {p[0], hi, p[2], p[3]});
            if (p[0] < x0) out.add(new double[] {p[0], lo, x0, hi});
            if (x1 < p[2]) out.add(new double[] {x1, lo, p[2], hi});
        }
        return out;
    }

    private static double dot(Vec3 v, Vector3f a) {
        return v.x * a.x() + v.y * a.y() + v.z * a.z();
    }

    /** AFTER_PARTICLES: the classic picture (texels added, vapour squares translucent and cut around later texels). */
    @OnlyIn(Dist.CLIENT)
    public static void drawClassic(FxDraw.Ctx ctx, Vec3 from, Vec3 to, float t, float duration, boolean corpse,
                                   boolean eroder) {
        Vector3f right = TexelPlane.right(ctx);
        Vector3f up = new Vector3f(ctx.up());
        Vector3f fwd = new Vector3f(ctx.left()).cross(ctx.up()).normalize();
        Vec3 eye = ctx.camera().add(new Vec3(FxDraw.eye(ctx.pose())));
        List<Draw> draws = draws(from, to, t, duration, corpse, eroder, fwd, right, up);
        for (int n = 0; n < draws.size(); n++) {
            Draw d = draws.get(n);
            if (d.texels() != null) {
                TexelPlane.draw(ctx.additive(), ctx, d.at(), d.texels());
            } else {
                VertexConsumer out = ctx.translucent();
                for (double[] p : uncovered(draws, n, eye, fwd, right, up)) {
                    rect(out, ctx, d.at(), right, up, p, d.squareArgb());
                }
            }
        }
    }

    /** One rectangle of a square's plane, corners counter-clockwise as seen from the camera (as FxDraw.square). */
    @OnlyIn(Dist.CLIENT)
    private static void rect(VertexConsumer out, FxDraw.Ctx ctx, Vec3 at, Vector3f r, Vector3f u, double[] p, int argb) {
        float x = ctx.rx(at.x);
        float y = ctx.ry(at.y);
        float z = ctx.rz(at.z);
        corner(out, ctx, x, y, z, r, u, (float) p[0], (float) p[3], 0, 0, argb);
        corner(out, ctx, x, y, z, r, u, (float) p[0], (float) p[1], 0, 1, argb);
        corner(out, ctx, x, y, z, r, u, (float) p[2], (float) p[1], 1, 1, argb);
        corner(out, ctx, x, y, z, r, u, (float) p[2], (float) p[3], 1, 0, argb);
    }

    @OnlyIn(Dist.CLIENT)
    private static void corner(VertexConsumer out, FxDraw.Ctx ctx, float x, float y, float z, Vector3f r, Vector3f u,
                               float a, float b, float tu, float tv, int argb) {
        FxDraw.vertex(out, ctx.pose(), x + r.x() * a + u.x() * b, y + r.y() * a + u.y() * b, z + r.z() * a + u.z() * b,
                tu, tv, argb, 0, 1, 0);
    }

    static Vec3 toward(Vec3 p, Vector3f fwd, double by) {
        return p.subtract(fwd.x() * by, fwd.y() * by, fwd.z() * by);
    }

    /** FxDraw.argb without loading FxDraw. */
    static int argb(int rgb, float alpha) {
        int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
        return a << 24 | (rgb & 0xFFFFFF);
    }

    /** Added light dimmed by fade (each channel scaled, rounded). */
    static Long2IntLinkedOpenHashMap dim(Long2IntLinkedOpenHashMap m, float fade) {
        if (fade >= 1.0F) {
            return m;
        }
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        for (var e : m.long2IntEntrySet()) {
            int c = e.getIntValue();
            int r = Math.round(((c >> 16) & 255) * fade);
            int g = Math.round(((c >> 8) & 255) * fade);
            int b = Math.round((c & 255) * fade);
            out.put(e.getLongKey(), r << 16 | g << 8 | b);
        }
        return out;
    }
}
