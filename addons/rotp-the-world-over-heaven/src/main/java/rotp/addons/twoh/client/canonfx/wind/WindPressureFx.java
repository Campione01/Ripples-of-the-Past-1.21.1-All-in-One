package rotp.addons.twoh.client.canonfx.wind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.CanonFxSounds;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.fx.WindPressureFxOptions;

/**
 * Wind pressure (CANON-FX.md 3.3): from the fist along the Stand's look to the message's reach, nine one-texel streaks in
 * a cone as wide as the 1.5-block hit box, racing out over 4 ticks, and a ring at the front. Quiet: white at 0.45 and
 * falling, and a soft thump. At most {@link #CAP} waves at once (a wave is 4 ticks).
 */
@OnlyIn(Dist.CLIENT)
public final class WindPressureFx {
    public static final int CAP = 40;
    private static final int WHITE = 0xFFFFFF;

    /** One wave: the fist, its unit direction, its reach, its start (FxClock ticks), seed. */
    public record Wave(Vec3 from, Vector3f dir, float reach, long start, long seed) {}

    private static final List<Wave> WAVES = new ArrayList<>();

    private WindPressureFx() {}

    /** The message's entry point (A3). */
    public static void wave(ClientLevel level, double x, double y, double z, WindPressureFxOptions o) {
        if (WAVES.size() >= CAP) {
            WAVES.remove(0);
        }
        long now = FxClock.ticks(level);
        Vec3 from = new Vec3(x, y, z);
        WAVES.add(new Wave(from, new Vector3f(o.dx(), o.dy(), o.dz()), o.reach(), now, now * 31 + (long) (x * 7 + z * 13)));
        CanonFxSounds.at(CanonFxSounds.WIND_PRESSURE, from, 0.6F);
    }

    public static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        WAVES.removeIf(w -> now - w.start > WindShapes.WIND_TICKS + 1);
    }

    public static void render(FxDraw.Ctx ctx, float now) {
        if (WAVES.isEmpty()) {
            return;
        }
        VertexConsumer out = ctx.translucent();
        for (Wave w : WAVES) {
            float t = now - w.start;
            float alpha = WindShapes.windAlpha(t);
            if (alpha <= 0.0F) {
                continue;
            }
            Vector3f d = w.dir;
            Vector3f side = new Vector3f(d).cross(0.0F, 1.0F, 0.0F);
            if (side.lengthSquared() < 1.0E-6F) {
                side.set(1.0F, 0.0F, 0.0F);
            }
            side.normalize();
            Vector3f up = new Vector3f(side).cross(d).normalize();
            float front = WindShapes.windFront(w.reach, t);
            float tail = Math.max(0.0F, front - 0.35F * w.reach);
            CanonRandom rng = new CanonRandom(w.seed);
            for (int i = 0; i < WindShapes.STREAKS; i++) {
                double a = 2 * Math.PI * i / WindShapes.STREAKS + rng.f() * 0.5;
                float rr = 0.3F + 0.7F * rng.f();
                float ca = (float) Math.cos(a);
                float sa = (float) Math.sin(a);
                Vector3f p0 = point(w, d, side, up, tail, ca, sa, rr);
                Vector3f p1 = point(w, d, side, up, front, ca, sa, rr);
                streak(out, ctx, p0, p1, FxDraw.argb(WHITE, 0.0F), FxDraw.argb(WHITE, alpha));
            }
            float ring = 0.25F + 0.5F * Math.min(1.0F, t / WindShapes.WIND_TICKS);
            int argb = FxDraw.argb(WHITE, alpha * 0.75F);
            for (int s = 0; s < WindShapes.RING_POINTS; s++) {
                double a = 2 * Math.PI * s / WindShapes.RING_POINTS;
                float ca = (float) Math.cos(a) * ring;
                float sa = (float) Math.sin(a) * ring;
                double px = w.from.x + d.x() * front + side.x() * ca + up.x() * sa;
                double py = w.from.y + d.y() * front + side.y() * ca + up.y() * sa;
                double pz = w.from.z + d.z() * front + side.z() * ca + up.z() * sa;
                FxDraw.squareAt(out, ctx, px, py, pz, FxDraw.PX * 0.5F, argb);
            }
        }
    }

    private static Vector3f point(Wave w, Vector3f d, Vector3f side, Vector3f up, float x, float ca, float sa, float rr) {
        float s = WindShapes.spread(x, w.reach) * rr;
        return new Vector3f((float) w.from.x + d.x() * x + (side.x() * ca + up.x() * sa) * s,
                (float) w.from.y + d.y() * x + (side.y() * ca + up.y() * sa) * s,
                (float) w.from.z + d.z() * x + (side.z() * ca + up.z() * sa) * s);
    }

    /** A one-texel ribbon between two world points, turned to the camera, fading from the tail to the head. */
    private static void streak(VertexConsumer out, FxDraw.Ctx ctx, Vector3f a, Vector3f b, int tailArgb, int headArgb) {
        float ax = ctx.rx(a.x());
        float ay = ctx.ry(a.y());
        float az = ctx.rz(a.z());
        float bx = ctx.rx(b.x());
        float by = ctx.ry(b.y());
        float bz = ctx.rz(b.z());
        Vector3f along = new Vector3f(bx - ax, by - ay, bz - az);
        Vector3f view = new Vector3f((ax + bx) * 0.5F, (ay + by) * 0.5F, (az + bz) * 0.5F);
        Vector3f across = along.cross(view);
        if (across.lengthSquared() < 1.0E-10F) {
            return;
        }
        across.normalize(FxDraw.PX * 0.5F);
        PoseStack.Pose pose = ctx.pose();
        FxDraw.vertex(out, pose, ax + across.x, ay + across.y, az + across.z, 0, 0, tailArgb, 0, 1, 0);
        FxDraw.vertex(out, pose, ax - across.x, ay - across.y, az - across.z, 0, 1, tailArgb, 0, 1, 0);
        FxDraw.vertex(out, pose, bx - across.x, by - across.y, bz - across.z, 1, 1, headArgb, 0, 1, 0);
        FxDraw.vertex(out, pose, bx + across.x, by + across.y, bz + across.z, 1, 0, headArgb, 0, 1, 0);
    }

    public static int active() {
        return WAVES.size();
    }

    /** The waves now, read-only (the realistic version reads them). */
    public static List<Wave> waves() {
        return Collections.unmodifiableList(WAVES);
    }

    public static void clear() {
        WAVES.clear();
    }
}
