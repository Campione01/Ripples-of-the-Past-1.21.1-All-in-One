package rotp.addons.twoh.client.canonfx.hit;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * The true-damage hit's flash (CANON-FX.md 13.2; ADDENDUM-50 4; the lane's a50_proto classic_hit and real_hit): a small
 * white-gold "rewrite" flash at the hit, unlike the punch particles. The server sends rotp_twoh:true_hit (x, y, z, scale),
 * at most 4 per user per tick; this client keeps the {@link #CAP} newest, each {@link #TICKS} ticks, drawn
 * {@link #TOWARD_EYE} blocks toward its own camera so that it is not inside the target. The classic picture is here,
 * the realistic one {@link RealTrueHit}.
 */
@OnlyIn(Dist.CLIENT)
public final class TrueHitFx {
    public static final float TICKS = 5.0F;
    public static final int CAP = 32;
    public static final float TOWARD_EYE = 0.3F;
    public static final int SHARDS = 6;
    static final int WHITE = 0xFFFFFF;
    static final int GOLD = 0xF4C95D;
    static final int PALE = 0xFFF1B8;
    static final float[] ARM = {3.0F, 4.0F, 2.5F, 1.5F};
    static final float[] FRAME_ALPHA = {1.0F, 0.85F, 0.6F, 0.35F, 0.15F};

    /**
     * A hit: where, its scale, when it was first seen (-1 until the next frame), its shards' seed, and what it stays with
     * when that moves: null for a hit, given for an item that is written on.
     */
    public record Hit(Vec3 at, float scale, float first, long seed, @Nullable Supplier<Vec3> anchor) {
        public Vec3 place() {
            return anchor == null ? at : anchor.get();
        }

        /** No hit, but what is written on an item: the aura's violet in either style. */
        public boolean written() {
            return anchor != null;
        }
    }

    private static final Deque<Hit> PENDING = new ArrayDeque<>();
    private static final List<Hit> HITS = new ArrayList<>();

    private TrueHitFx() {}

    /** A true-damage hit from the server (rotp_twoh:true_hit), on the client thread. */
    public static void accept(double x, double y, double z, float scale) {
        add(new Vec3(x, y, z), scale, null);
    }

    /** The same flash for a written item, at a place that moves: a hand, where it lies, a spot of the viewer's own view. */
    public static void follow(Supplier<Vec3> anchor, float scale) {
        add(anchor.get(), scale, anchor);
    }

    private static void add(Vec3 at, float scale, @Nullable Supplier<Vec3> anchor) {
        long seed = Double.doubleToLongBits(at.x) * 31L + Double.doubleToLongBits(at.y) * 17L + Double.doubleToLongBits(at.z);
        PENDING.add(new Hit(at, scale, -1.0F, seed, anchor));
    }

    /** Frame start: the new hits count from now; the old ones go, and at most {@link #CAP} stay, the newest. */
    public static void beginFrame(float now) {
        while (!PENDING.isEmpty()) {
            Hit h = PENDING.poll();
            HITS.add(new Hit(h.at(), h.scale(), now, h.seed(), h.anchor()));
        }
        HITS.removeIf(h -> now - h.first() >= TICKS || now < h.first());
        while (HITS.size() > CAP) {
            HITS.remove(0);
        }
    }

    public static List<Hit> hits() {
        return HITS;
    }

    /** Where the flash is drawn: the hit moved {@link #TOWARD_EYE} toward the camera (not past it). */
    public static Vec3 shown(Vec3 at, Vec3 eye) {
        Vec3 d = eye.subtract(at);
        double len = d.length();
        return len < 1.0E-6 ? at : at.add(d.scale(Math.min(TOWARD_EYE, len * 0.5) / len));
    }

    /** The shards' directions (radians in the camera's plane) and speeds (blocks a tick at scale 1). */
    public static float[][] shards(long seed) {
        CanonRandom rng = new CanonRandom(seed + 211);
        float[][] out = new float[SHARDS][];
        for (int i = 0; i < SHARDS; i++) {
            float ang = (float) (2 * Math.PI * (i + 0.6 * rng.f()) / SHARDS);
            float sp = 0.05F + 0.03F * rng.f();
            out[i] = new float[] {ang, sp};
        }
        return out;
    }

    /**
     * The classic flash's texels at this age, facing the camera, on its own grid (texel = scale / 16): (right, up) in
     * texels, colour, alpha. A white core of 3 x 3 (1 x 1 at age 2), a four-pointed star (arms 3, 4, 2.5, 1.5 texels
     * past the core, the first texel pale gold, the rest gold, a half texel at half alpha), a pale gold diamond frame
     * opening from 4 to 8 texels as it fades, six gold shards from age 1.
     */
    public static List<float[]> classicTexels(float age, long seed, float scale) {
        List<float[]> out = new ArrayList<>();
        if (age < 0.0F || age >= TICKS) {
            return out;
        }
        int a = (int) age;
        if (a < 3) {
            int lo = a < 2 ? -1 : 0;
            int hi = a < 2 ? 1 : 0;
            for (int i = lo; i <= hi; i++) {
                for (int j = lo; j <= hi; j++) {
                    out.add(new float[] {i, j, WHITE, 1.0F});
                }
            }
        }
        if (a < 4) {
            float arm = ARM[a];
            for (int k = 1; k <= (int) Math.ceil(arm); k++) {
                int colour = k == 1 ? PALE : GOLD;
                float alpha = k <= arm ? 1.0F : 0.5F;
                out.add(new float[] {k + 1, 0, colour, alpha});
                out.add(new float[] {-(k + 1), 0, colour, alpha});
                out.add(new float[] {0, k + 1, colour, alpha});
                out.add(new float[] {0, -(k + 1), colour, alpha});
            }
        }
        int d = 4 + a;
        float fa = FRAME_ALPHA[a];
        for (int k = 0; k <= d; k++) {
            out.add(new float[] {d - k, k, PALE, fa});
            out.add(new float[] {d - k, -k, PALE, fa});
            out.add(new float[] {-(d - k), k, PALE, fa});
            out.add(new float[] {-(d - k), -k, PALE, fa});
        }
        if (a >= 1) {
            float texel = FxDraw.PX * scale;
            for (float[] s : shards(seed)) {
                float dist = s[1] * age * scale / texel;
                out.add(new float[] {(float) Math.cos(s[0]) * dist, (float) Math.sin(s[0]) * dist, GOLD,
                        a < 3 ? 1.0F : 0.6F});
            }
        }
        return out;
    }

    /** The classic flashes of the hits, at AFTER_PARTICLES; what is written on an item is the pixel flames'. */
    public static void render(FxDraw.Ctx ctx, float now) {
        if (HITS.isEmpty()) {
            return;
        }
        VertexConsumer out = ctx.translucent();
        Vector3f left = ctx.left();
        Vector3f up = ctx.up();
        for (Hit h : HITS) {
            if (h.written()) {
                continue;
            }
            float age = now - h.first();
            Vec3 p = shown(h.place(), ctx.camera());
            float t = FxDraw.PX * h.scale();
            for (float[] q : classicTexels(age, h.seed(), h.scale())) {
                float right = q[0] * t;
                float upward = q[1] * t;
                double x = p.x - left.x() * right + up.x() * upward;
                double y = p.y - left.y() * right + up.y() * upward;
                double z = p.z - left.z() * right + up.z() * upward;
                FxDraw.squareAt(out, ctx, x, y, z, t * 0.5F, FxDraw.argb((int) q[2], q[3]));
            }
        }
    }

    public static void clear() {
        PENDING.clear();
        HITS.clear();
    }
}
