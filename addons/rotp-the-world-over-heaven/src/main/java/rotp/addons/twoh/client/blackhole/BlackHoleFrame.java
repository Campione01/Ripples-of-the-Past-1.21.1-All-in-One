package rotp.addons.twoh.client.blackhole;

import java.util.Arrays;
import java.util.Comparator;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.blackhole.BlackHoleAim;
import rotp.core.client.util.functions.ClientUtil;

/**
 * One frame's lenses (BLACKHOLE-FX.md 5.8, 6.2): the holes (the nearest four within 64 blocks), the charges' dots and
 * the release's wake, at most eight in all, nearest first; and the caster's aim marker. Packs them into the data
 * texture the shader reads (16 texels a slot) and finds the screen box the passes are cut to.
 */
@OnlyIn(Dist.CLIENT)
final class BlackHoleFrame {
    static final int MAX_SLOTS = 8;
    static final int TEXELS_PER_SLOT = 16;
    static final int MAX_SWALLOWS = 8;
    static final int DATA_TEXELS = MAX_SLOTS * TEXELS_PER_SLOT;

    static final class Slot {
        Vec3 centre = Vec3.ZERO;
        float yawDeg;
        final BlackHoleTimeline.Shape shape = new BlackHoleTimeline.Shape();
        float clock;
        float visibility = 1.0F;
        double distance;
        boolean hole;
        final float[] swallows = new float[MAX_SWALLOWS * 4];
        int swallowCount;
    }

    private final Slot[] pool = new Slot[MAX_SLOTS * 2];
    final Slot[] slots = new Slot[MAX_SLOTS];
    int count;
    boolean aimActive;
    Vec3 aimTarget = Vec3.ZERO;
    float aimClock;
    boolean aimClamped;
    /** The nearest drawn hole or dot, for the depth of field. */
    double nearest = Double.POSITIVE_INFINITY;

    BlackHoleFrame() {
        for (int i = 0; i < pool.length; i++) {
            pool[i] = new Slot();
        }
    }

    /** The disc's frame for a cast yaw: its normal (world up tilted 22 degrees toward the facing), and two axes in it. */
    static float[] discFrame(double yawDeg) {
        double y = Math.toRadians(yawDeg);
        double fx = -Math.sin(y);
        double fz = Math.cos(y);
        double tilt = Math.toRadians(BlackHoleTimeline.TILT_DEG);
        double ax = -fx * Math.sin(tilt);
        double ay = Math.cos(tilt);
        double az = -fz * Math.sin(tilt);
        double al = Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= al;
        ay /= al;
        az /= al;
        // e1 = axis x (1, 0, 0), or axis x (0, 0, 1) when the normal lies along x
        double e1x = 0.0;
        double e1y = az;
        double e1z = -ay;
        double el = Math.sqrt(e1y * e1y + e1z * e1z);
        if (el < 1.0E-6) {
            e1x = ay;
            e1y = -ax;
            e1z = 0.0;
            el = Math.sqrt(e1x * e1x + e1y * e1y);
        }
        e1x /= el;
        e1y /= el;
        e1z /= el;
        double e2x = ay * e1z - az * e1y;
        double e2y = az * e1x - ax * e1z;
        double e2z = ax * e1y - ay * e1x;
        return new float[] {(float) ax, (float) ay, (float) az, (float) e1x, (float) e1y, (float) e1z, (float) e2x,
                (float) e2y, (float) e2z};
    }

    /** How much of a hole this far shows through the fog: all of it to 80 % of the fog's end, none at the end. */
    static float fogVisibility(double distance, float fogEnd) {
        return 1.0F - BlackHoleTimeline.smoothstep(fogEnd * 0.8F, fogEnd, (float) distance);
    }

    void collect(ClientLevel level, Vec3 camera, float partial, float fogEnd, int localPlayerId) {
        int used = 0;
        count = 0;
        aimActive = false;
        nearest = Double.POSITIVE_INFINITY;
        Slot[] holes = new Slot[MAX_SLOTS * 2];
        int holeCount = 0;
        for (BlackHoleState.Hole h : BlackHoleState.holes()) {
            if (h.centre == null || used >= pool.length) {
                continue;
            }
            double d = h.centre.distanceTo(camera);
            if (d > BlackHoleTimeline.MAX_DRAW_DISTANCE) {
                continue;
            }
            Slot s = pool[used++];
            float t = h.renderClock(partial);
            BlackHoleState.shape(h, t, s.shape);
            s.centre = h.centre;
            s.yawDeg = h.yawDeg;
            s.clock = t;
            s.distance = d;
            s.hole = true;
            s.visibility = fogVisibility(d, fogEnd);
            s.swallowCount = 0;
            for (BlackHoleState.Swallow w : h.swallows) {
                float age = t - w.at();
                if (age < 0.0F || age >= BlackHoleTimeline.SWALLOW_RING_TICKS || s.swallowCount >= MAX_SWALLOWS) {
                    continue;
                }
                int k = s.swallowCount++ * 4;
                s.swallows[k] = (float) (w.pos().x - h.centre.x);
                s.swallows[k + 1] = (float) (w.pos().y - h.centre.y);
                s.swallows[k + 2] = (float) (w.pos().z - h.centre.z);
                s.swallows[k + 3] = age;
            }
            if (visible(s)) {
                holes[holeCount++] = s;
            }
        }
        Arrays.sort(holes, 0, holeCount, Comparator.comparingDouble(s -> s.distance));
        Slot[] all = new Slot[pool.length];
        int n = 0;
        for (int i = 0; i < Math.min(holeCount, BlackHoleTimeline.MAX_HOLES); i++) {
            all[n++] = holes[i];
        }
        for (BlackHoleCast.Charge c : BlackHoleCast.charges()) {
            Vec3 at = BlackHoleCast.dotCentre(level, c, partial);
            if (at == null || used >= pool.length) {
                continue;
            }
            double d = at.distanceTo(camera);
            if (d > BlackHoleTimeline.MAX_DRAW_DISTANCE) {
                continue;
            }
            Slot s = pool[used++];
            BlackHoleCast.dotShape(c, partial, s.shape);
            s.centre = at;
            s.yawDeg = c.yawDeg;
            s.clock = c.renderClock(partial);
            s.distance = d;
            s.hole = false;
            s.visibility = fogVisibility(d, fogEnd);
            s.swallowCount = 0;
            if (visible(s)) {
                all[n++] = s;
            }
            float k = BlackHoleCast.flight(c, partial);
            if (k > 0.0F) {
                for (int i = 0; i < BlackHoleTimeline.WAKE_BACK.length && used < pool.length; i++) {
                    Slot w = pool[used++];
                    BlackHoleTimeline.wake(w.shape, i);
                    w.centre = c.flightFrom.add(c.flightTo.subtract(c.flightFrom).scale(BlackHoleTimeline.wakePosition(i, k)));
                    w.yawDeg = c.yawDeg;
                    w.clock = s.clock;
                    w.distance = w.centre.distanceTo(camera);
                    w.hole = false;
                    w.visibility = s.visibility;
                    w.swallowCount = 0;
                    all[n++] = w;
                }
            }
            if (BlackHoleCast.showsMarker(c, localPlayerId) && !aimActive) {
                Entity caster = level.getEntity(c.casterId);
                Entity stand = c.standId >= 0 ? level.getEntity(c.standId) : null;
                BlackHoleAim.Target target = BlackHoleCast.target(level, c, caster, stand,
                        ClientUtil.partialTickOfOther(caster, partial));
                aimActive = true;
                aimTarget = target.centre();
                aimClamped = target.clamped();
                aimClock = c.renderClock(partial);
            }
        }
        Arrays.sort(all, 0, n, Comparator.comparingDouble(s -> s.distance));
        count = Math.min(n, MAX_SLOTS);
        System.arraycopy(all, 0, slots, 0, count);
        for (int i = 0; i < count; i++) {
            if (slots[i].shape.capture) {
                nearest = Math.min(nearest, slots[i].distance);
            }
        }
    }

    private static boolean visible(Slot s) {
        BlackHoleTimeline.Shape sh = s.shape;
        return s.visibility > 0.0F && (sh.mass > 1.0E-4F || sh.flash > 0.0F || sh.shockGain > 0.0F);
    }

    boolean empty() {
        return count == 0 && !aimActive;
    }

    /** The slots into {@code out} (RGBA per texel), camera-relative. */
    void pack(Vec3 camera, float[] out) {
        Arrays.fill(out, 0.0F);
        for (int i = 0; i < count; i++) {
            Slot s = slots[i];
            BlackHoleTimeline.Shape sh = s.shape;
            float[] f = discFrame(s.yawDeg);
            int b = i * TEXELS_PER_SLOT * 4;
            put(out, b, (float) (s.centre.x - camera.x), (float) (s.centre.y - camera.y), (float) (s.centre.z - camera.z),
                    sh.mass);
            put(out, b + 4, f[0], f[1], f[2], sh.discScale);
            put(out, b + 8, f[3], f[4], f[5], sh.discAlpha);
            put(out, b + 12, f[6], f[7], f[8], sh.heat);
            put(out, b + 16, sh.spin, sh.plunge, sh.flash, s.clock);
            put(out, b + 20, sh.shockRadius, sh.shockGain, sh.ring, sh.lensGain);
            put(out, b + 24, sh.dot ? 1.0F : 0.0F, sh.capture ? 1.0F : 0.0F, s.swallowCount, s.visibility);
            System.arraycopy(s.swallows, 0, out, b + 32, s.swallowCount * 4);
        }
    }

    private static void put(float[] out, int at, float a, float b, float c, float d) {
        out[at] = a;
        out[at + 1] = b;
        out[at + 2] = c;
        out[at + 3] = d;
    }

    /** The farthest any part of slot {@code s} reaches from its centre, in blocks. */
    static float reach(Slot s) {
        BlackHoleTimeline.Shape sh = s.shape;
        float m = sh.mass;
        float r = (sh.dot ? BlackHoleTimeline.DOT_TAPER_END : BlackHoleTimeline.TAPER_END) * m;
        if (sh.discAlpha > 0.01F && !sh.dot) {
            r = Math.max(r, BlackHoleTimeline.DISC_OUT * sh.discScale + 0.3F);
        }
        if (sh.shockGain > 0.0F) {
            r = Math.max(r, sh.shockRadius + 3.5F * BlackHoleTimeline.SHOCK_THICKNESS + BlackHoleTimeline.SHOCK_PUSH);
        }
        if (sh.flash > 0.0F) {
            r = Math.max(r, 1.0F);
        }
        return Math.max(r, 1.2F * m);
    }

    /**
     * The pixel box {x0, y0, x1, y1} the lenses can touch, grown by {@code margin} pixels, for a target of
     * {@code width} x {@code height}; null when nothing shows. {@code viewProj} maps camera-relative points to clip space.
     */
    @Nullable
    int[] box(Vec3 camera, Matrix4f viewProj, int width, int height, int margin) {
        float x0 = Float.POSITIVE_INFINITY;
        float y0 = Float.POSITIVE_INFINITY;
        float x1 = Float.NEGATIVE_INFINITY;
        float y1 = Float.NEGATIVE_INFINITY;
        boolean full = false;
        Vector4f p = new Vector4f();
        for (int i = 0; i < count + (aimActive ? 1 : 0) && !full; i++) {
            Vec3 c = i < count ? slots[i].centre : aimTarget;
            float r = i < count ? reach(slots[i]) : 3.6F;
            double cx = c.x - camera.x;
            double cy = c.y - camera.y;
            double cz = c.z - camera.z;
            if (cx * cx + cy * cy + cz * cz < (r * 1.2) * (r * 1.2)) {
                full = true;
                break;
            }
            for (int k = 0; k < 8; k++) {
                viewProj.transform(p.set((float) cx + ((k & 1) == 0 ? -r : r), (float) cy + ((k & 2) == 0 ? -r : r),
                        (float) cz + ((k & 4) == 0 ? -r : r), 1.0F));
                if (p.w <= 0.05F) {
                    full = true;
                    break;
                }
                float sx = (p.x / p.w * 0.5F + 0.5F) * width;
                float sy = (p.y / p.w * 0.5F + 0.5F) * height;
                x0 = Math.min(x0, sx);
                y0 = Math.min(y0, sy);
                x1 = Math.max(x1, sx);
                y1 = Math.max(y1, sy);
            }
        }
        if (full) {
            return new int[] {0, 0, width, height};
        }
        if (!(x0 <= x1)) {
            return null;
        }
        int bx0 = Math.max(0, (int) Math.floor(x0) - margin);
        int by0 = Math.max(0, (int) Math.floor(y0) - margin);
        int bx1 = Math.min(width, (int) Math.ceil(x1) + margin);
        int by1 = Math.min(height, (int) Math.ceil(y1) + margin);
        return bx1 > bx0 && by1 > by0 ? new int[] {bx0, by0, bx1, by1} : null;
    }
}
