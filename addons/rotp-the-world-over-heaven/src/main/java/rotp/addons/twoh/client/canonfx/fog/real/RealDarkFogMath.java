package rotp.addons.twoh.client.canonfx.fog.real;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.fog.FogShapes;

/**
 * The realistic dark fog's numbers (CANON-FX.md 12.4.5), pure: the wake (the last places of a moving field, one each 4
 * ticks, thinning over 32), the puffs and the bounding cylinder the volume pass gets, the energy spot's lights, the six
 * violet sparks of each tick, the end (the classic's 3 silent ticks and 10 of fading: the smoke thins and spreads), and
 * the plain puffs for a field past the volume cap. realm/tools/realfx_items.py fog_puffs, fog_density, draw_dark_fog.
 */
public final class RealDarkFogMath {
    public static final int WAKE = 8;
    public static final float WAKE_EVERY = 4.0F;
    public static final float WAKE_LIFE = 32.0F;
    /** A new wake point only once the field moved this far from the newest one: a field standing still has no wake. */
    public static final double WAKE_MOVE = 0.25;
    public static final int VOLUMES = 4;
    public static final int VOLUMES_REDUCED = 2;
    public static final int SPARKS = 6;
    public static final float[] SPOT = {0.33445781F, 0.07176145F, 1.0F};
    public static final float[] SPARK_GLOW = {0.46474113F, 0.10615607F, 1.0F};
    public static final float[] SPARK_CORE = {0.57179291F, 0.28492485F, 1.0F};
    public static final float[] ALBEDO = {0.02589750F, 0.01774451F, 0.03575443F};
    static final int FALLBACK_RING = 9;

    private RealDarkFogMath() {}

    /** A place the field was: on the ground under it, and when. */
    public record WakePoint(double x, double y, double z, float at) {}

    /** A puff of the volume: its centre on the ground and its weight. */
    public record Puff(double x, double y, double z, float weight) {}

    /** The volume's bounding cylinder (the centre of its base, its radius and height) and the box whose screen box it covers. */
    public record Box(double x, double y, double z, double radius, double height, double[] lo, double[] hi) {}

    public static int volumeCap(int budgetLevel) {
        return budgetLevel <= 0 ? VOLUMES : VOLUMES_REDUCED;
    }

    /** A wake point's weight at an age: (1 - age / 32)^1.5 x 0.85, 0 from 32 on. */
    public static float wakeWeight(float age) {
        return (float) (Math.pow(Math.max(0.0, 1.0 - age / (double) WAKE_LIFE), 1.5) * 0.85);
    }

    /**
     * The wake after a tick at {@code now} with the field at (x, groundY, z): a point every 4 ticks (if it moved), the
     * newest first, at most 8, none older than 32 ticks.
     */
    public static void record(List<WakePoint> wake, double x, double groundY, double z, float now) {
        wake.removeIf(p -> now - p.at() >= WAKE_LIFE);
        WakePoint newest = wake.isEmpty() ? null : wake.get(0);
        if (newest != null && now - newest.at() < WAKE_EVERY) {
            return;
        }
        if (newest != null) {
            double dx = x - newest.x(), dz = z - newest.z();
            if (dx * dx + dz * dz < WAKE_MOVE * WAKE_MOVE) {
                return;
            }
        }
        wake.add(0, new WakePoint(x, groundY, z, now));
        while (wake.size() > WAKE) {
            wake.remove(wake.size() - 1);
        }
    }

    /** The field now (weight 1) and its wake, newest first (weights by age); at most 9. */
    public static List<Puff> puffs(double x, double groundY, double z, List<WakePoint> wake, float now) {
        List<Puff> out = new ArrayList<>();
        out.add(new Puff(x, groundY, z, 1.0F));
        for (WakePoint p : wake) {
            if (out.size() > WAKE) {
                break;
            }
            float w = wakeWeight(now - p.at());
            if (w > 0.0F) {
                out.add(new Puff(p.x(), p.y(), p.z(), w));
            }
        }
        return out;
    }

    /** The cylinder round every puff: R out, 0.1 under, 1.5 over (realfx_items.draw_dark_fog). */
    public static Box box(List<Puff> puffs, double radius) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE;
        double x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
        for (Puff p : puffs) {
            x0 = Math.min(x0, p.x());
            y0 = Math.min(y0, p.y());
            z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x());
            y1 = Math.max(y1, p.y());
            z1 = Math.max(z1, p.z());
        }
        x0 -= radius;
        z0 -= radius;
        x1 += radius;
        z1 += radius;
        y0 -= 0.1;
        y1 += 1.5;
        return new Box((x0 + x1) / 2.0, y0, (z0 + z1) / 2.0, Math.hypot(x1 - x0, z1 - z0) / 2.0, y1 - y0,
                new double[] {x0, y0, z0}, new double[] {x1, y1, z1});
    }

    /** The radius while the field fades: up to a quarter wider as it goes (k from 1 to 0). */
    public static float fadingRadius(float radius, float k) {
        return radius * (1.0F + 0.25F * (1.0F - k));
    }

    /** The energy spot's light on the image: 0.4 over the centre, (I, r0, rMax) = (1.4 x pulse, 0.9, 4.5). */
    public static SmokeDraws.Light spotLight(double x, double groundY, double z, float pulse, float k) {
        return new SmokeDraws.Light(x, groundY + 0.4, z, SPOT[0], SPOT[1], SPOT[2], 1.4F * pulse * k, 0.9F, 4.5F);
    }

    /** The light inside the smoke (the volume pass's point light): 0.2 over the centre, 3.2 x the pulse. */
    public static float smokeLight(float pulse, float k) {
        return 3.2F * pulse * k;
    }

    /**
     * A spark seen from an eye at (x, y, z): faded out within 2.5 blocks of it (FogShapes.eyeFade at its middle), so one
     * in front of the face does not cover the view; null once under 2 %.
     */
    public static SmokeDraws.Line nearEye(SmokeDraws.Line l, double x, double y, double z) {
        double dx = (l.ax() + l.bx()) * 0.5 - x;
        double dy = (l.ay() + l.by()) * 0.5 - y;
        double dz = (l.az() + l.bz()) * 0.5 - z;
        float k = FogShapes.eyeFade(Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (k < FogShapes.EYE_DROP) {
            return null;
        }
        if (k >= 1.0F) {
            return l;
        }
        return new SmokeDraws.Line(l.ax(), l.ay(), l.az(), l.bx(), l.by(), l.bz(), l.coreR(), l.coreG(), l.coreB(),
                l.coreI() * k, l.coreW(), l.glowR(), l.glowG(), l.glowB(), l.glowI() * k, l.glowW(), l.i0(), l.i1());
    }

    /** The six violet sparks of the tick: new places every tick (seed + tick x 7), each a short rising streak. */
    public static List<SmokeDraws.Line> sparks(long seed, double x, double groundY, double z, float radius, float t, float k) {
        List<SmokeDraws.Line> out = new ArrayList<>();
        if (k <= 0.0F) {
            return out;
        }
        CanonRandom rng = new CanonRandom(seed + (long) Math.floor(t) * 7L);
        for (int i = 0; i < SPARKS; i++) {
            double a = rng.f() * 2.0 * Math.PI;
            double rr = Math.sqrt(rng.f()) * radius * 0.85;
            double px = x + Math.cos(a) * rr;
            double py = groundY + 0.15 + rng.f() * 0.9;
            double pz = z + Math.sin(a) * rr;
            double qx = px + 0.08 * (rng.f() - 0.5);
            double qz = pz + 0.08 * (rng.f() - 0.5);
            out.add(new SmokeDraws.Line(px, py, pz, qx, py + 0.12, qz, SPARK_CORE[0], SPARK_CORE[1], SPARK_CORE[2], 6.0F * k,
                    0.012F, SPARK_GLOW[0], SPARK_GLOW[1], SPARK_GLOW[2], 0.35F * k, 0.08F, 1.0F, 1.0F));
        }
        return out;
    }

    /**
     * A field past the volume cap as plain smoke: one puff at the centre and nine round it at 0.55 R, half a radius each,
     * turning slowly; low on the ground; the fade. Albedo not yet lit.
     */
    public static List<SmokeDraws.Smoke> fallback(double x, double groundY, double z, float radius, float t, float k, long seed) {
        List<SmokeDraws.Smoke> out = new ArrayList<>();
        if (k <= 0.0F) {
            return out;
        }
        out.add(new SmokeDraws.Smoke(x, groundY + 0.25, z, radius * 0.5F, ALBEDO[0], ALBEDO[1], ALBEDO[2], 0.55F * k,
                (int) Math.floorMod(seed, 16L), 0.0F, 0.25F));
        for (int i = 0; i < FALLBACK_RING; i++) {
            double a = 2.0 * Math.PI * i / FALLBACK_RING + 0.01 * t;
            out.add(new SmokeDraws.Smoke(x + Math.cos(a) * radius * 0.55, groundY + 0.25, z + Math.sin(a) * radius * 0.55,
                    radius * 0.5F, ALBEDO[0], ALBEDO[1], ALBEDO[2], 0.55F * k, (int) Math.floorMod(seed + i + 1, 16L),
                    (float) a, 0.25F));
        }
        return out;
    }
}
