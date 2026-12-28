package rotp.addons.novemberrain.rainfx;

import javax.annotation.Nullable;

/**
 * The drops of November Rain's own rain (OWN scope): drop i of a zone falls from its exact start under the Stand to the
 * surface below at a drop's terminal speed, and takes a new place each time it lands, so no two falls share a spot. A
 * pure function of the zone, the drop and the time, mirrored line for line by the shader's rain_hash.glsl (the contract
 * keeps the constants equal), so the GameTests check what the GPU draws.
 */
public final class OwnRainDrops {
    /** Fall speed at shape speed 1, in blocks a second: the terminal speed of a 2-5 mm drop. */
    public static final float SPEED = 7.0F;
    /** A camera's exposure: a streak is the drop's fall over it (a sixteenth of a second, as the eye sees rain). */
    public static final float EXPOSURE = 1.0F / 16.0F;
    public static final int H_SEED = 0x9E3779B1;
    public static final int H_DROP = 0x85EBCA77;
    public static final int H_CYCLE = 0xC2B2AE3D;
    public static final int H_MIX_1 = 0x7FEB352D;
    public static final int H_MIX_2 = 0x846CA68B;
    /** The drop's own phase is drawn from a cycle number no fall reaches. */
    public static final int PHASE_CYCLE = 0x7FFFFFFF;
    private static final double ZONE = 2.98D;
    private static final double CURTAIN_EDGE = 1.7D;
    private static final double SHIELD_REACH = 1.95D;
    private static final double SHIELD_HALF_ARC = 59.0D;
    private static final double DROP_REACH = 0.12D;

    /** Where a drop starts and lands at a horizontal point. */
    public interface Ground {
        double top(double x, double z);

        double floor(double x, double z);
    }

    /** A drop now: its place, its height, the column it falls in and which fall it is on. */
    public record Drop(double x, double z, double y, double top, double floor, int cycle) {}

    private OwnRainDrops() {}

    /** Drops per zone at full intensity. */
    public static int count(RainFxShape shape) {
        return switch (shape) {
            case LIGHT -> 1000;
            case HEAVY -> 2000;
            case CURTAIN -> 1400;
            case SHIELD -> 700;
            case BURST -> 400;
            case DROP -> 24;
            case NONE -> 0;
        };
    }

    /** The most a wide zone multiplies its drops by, whatever ground it covers. */
    private static final double MAX_CROWD = 3.0D;

    /** Drops per zone of this size at full intensity: as dense as a person-sized user's until the cap. */
    public static int count(RainFxShape shape, double size) {
        return (int) Math.round(count(shape) * Math.min(size * size, MAX_CROWD));
    }

    /** The streak's length: the fall over one exposure. */
    public static float streakLength(RainFxShape shape) {
        return SPEED * shape.speed() * EXPOSURE;
    }

    /**
     * Drop i of a zone centred at (cx, cz), facing yaw (the shield's sector), at a time in seconds; {@code fall} is the
     * zone's typical fall, which sets every drop's cycle. Null when the drop sits this cycle out (the shape's radial
     * weighting) or its column is blocked.
     */
    @Nullable
    public static Drop drop(RainFxShape shape, int seed, int i, double seconds, double cx, double cz, float yawDeg,
            double fall, Ground ground) {
        return drop(shape, seed, i, seconds, cx, cz, yawDeg, 1.0D, fall, ground);
    }

    /** As above, for a zone {@code size} times a person-sized user's: the same drops, that much farther out. */
    @Nullable
    public static Drop drop(RainFxShape shape, int seed, int i, double seconds, double cx, double cz, float yawDeg,
            double size, double fall, Ground ground) {
        double period = Math.max(fall, 0.25D) / (SPEED * shape.speed());
        double phase = unit(hash(seed, i, PHASE_CYCLE));
        double u = seconds / period + phase;
        int cycle = (int) Math.floor(u);
        double f = u - cycle;
        int h = hash(seed, i, cycle);
        double a = unit(h);
        double b = unit(mix(h, 1));
        double c = unit(mix(h, 2));
        double dx;
        double dz;
        double r;
        if (shape == RainFxShape.SHIELD) {
            r = SHIELD_REACH * Math.sqrt(a);
            double yaw = Math.toRadians(yawDeg + (b * 2.0D - 1.0D) * SHIELD_HALF_ARC);
            dx = -Math.sin(yaw) * r;
            dz = Math.cos(yaw) * r;
        }
        else {
            r = disk(shape, i, a);
            double angle = b * Math.PI * 2.0D;
            dx = Math.cos(angle) * r;
            dz = Math.sin(angle) * r;
        }
        if (c * maxWeight(shape) > RainColumns.weight(shape, r)) {
            return null;
        }
        double x = cx + dx * size;
        double z = cz + dz * size;
        double top = ground.top(x, z);
        double floor = ground.floor(x, z);
        if (!(floor < top)) {
            return null;
        }
        return new Drop(x, z, top - f * (top - floor), top, floor, cycle);
    }

    private static double disk(RainFxShape shape, int i, double u) {
        double radius = switch (shape) {
            case BURST -> 1.0D;
            case DROP -> DROP_REACH;
            default -> ZONE;
        };
        if (shape == RainFxShape.CURTAIN && (i & 3) != 0) {
            // three in four drops fall in the curtain's ring
            return Math.sqrt(CURTAIN_EDGE * CURTAIN_EDGE + u * (ZONE * ZONE - CURTAIN_EDGE * CURTAIN_EDGE));
        }
        if (shape == RainFxShape.CURTAIN) {
            return CURTAIN_EDGE * Math.sqrt(u);
        }
        return radius * Math.sqrt(u);
    }

    private static float maxWeight(RainFxShape shape) {
        return switch (shape) {
            case CURTAIN -> 0.9F;
            case SHIELD -> 0.8F;
            default -> 1.0F;
        };
    }

    /** A 32-bit hash of (seed, drop, cycle); GLSL uint arithmetic wraps the same way. */
    public static int hash(int seed, int i, int cycle) {
        return mix(seed * H_SEED + i * H_DROP + cycle * H_CYCLE, 0);
    }

    public static int mix(int h, int k) {
        int x = h + k * H_SEED;
        x ^= x >>> 16;
        x *= H_MIX_1;
        x ^= x >>> 15;
        x *= H_MIX_2;
        x ^= x >>> 16;
        return x;
    }

    /** The hash's top 24 bits as a number in [0, 1), exact in a float. */
    public static double unit(int h) {
        return (h >>> 8) / 16777216.0D;
    }
}
