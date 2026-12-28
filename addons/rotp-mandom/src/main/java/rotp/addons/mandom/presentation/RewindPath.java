package rotp.addons.mandom.presentation;

/**
 * Path math of the rewind presentation, shared by the server trace and the client: plain arithmetic on primitive
 * arrays, so it runs anywhere and allocates nothing while a frame is drawn.
 *
 * <p>A path is a float array of points, four floats each (x, y, z, yaw). A ring is the client's or the server's own
 * per-tick history; age 0 is its newest sample.
 */
public final class RewindPath {
    public static final int FLOATS_PER_POINT = 4;
    /** Two samples farther apart than this were a jump (a teleport, another rewind): the view cuts, never slides. */
    public static final double GAP_BLOCKS = 6.0D;
    /** The trace sent to the clients: the origin, a point every half second of the user's time, the landing. */
    public static final int TRACE_POINTS = 13;

    private RewindPath() {}

    public static float clamp01(float value) {
        return value < 0.0F ? 0.0F : Math.min(value, 1.0F);
    }

    public static float smooth(float value) {
        float t = clamp01(value);
        return t * t * (3.0F - 2.0F * t);
    }

    public static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        }
        if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    /** From one angle towards another the short way round. */
    public static float lerpDegrees(float from, float to, float t) {
        return from + wrapDegrees(to - from) * t;
    }

    /** How far along a segment to stand: as asked, unless the segment is a jump, then at its nearer end. */
    public static float segmentBlend(
            double ax, double ay, double az, double bx, double by, double bz, float t) {
        double dx = bx - ax;
        double dy = by - ay;
        double dz = bz - az;
        if (dx * dx + dy * dy + dz * dz > GAP_BLOCKS * GAP_BLOCKS) {
            return t < 0.5F ? 0.0F : 1.0F;
        }
        return t;
    }

    /** The point at parameter {@code s} (0 = first point, points - 1 = last) into out: x, y, z, yaw. */
    public static void sample(float[] path, int points, float s, float[] out) {
        if (points <= 1 || s <= 0.0F) {
            copyPoint(path, 0, out);
            return;
        }
        if (s >= points - 1) {
            copyPoint(path, points - 1, out);
            return;
        }
        int index = (int) s;
        int a = index * FLOATS_PER_POINT;
        int b = a + FLOATS_PER_POINT;
        float t = segmentBlend(
                path[a], path[a + 1], path[a + 2],
                path[b], path[b + 1], path[b + 2],
                s - index);
        out[0] = path[a] + (path[b] - path[a]) * t;
        out[1] = path[a + 1] + (path[b + 1] - path[a + 1]) * t;
        out[2] = path[a + 2] + (path[b + 2] - path[a + 2]) * t;
        out[3] = lerpDegrees(path[a + 3], path[b + 3], t);
    }

    private static void copyPoint(float[] path, int point, float[] out) {
        int a = point * FLOATS_PER_POINT;
        out[0] = path[a];
        out[1] = path[a + 1];
        out[2] = path[a + 2];
        out[3] = path[a + 3];
    }

    /** Ring slot of the sample {@code age} ticks older than the newest one. */
    public static int ringIndex(int newest, int age, int capacity) {
        return Math.floorMod(newest - age, capacity);
    }

    /**
     * A ring at a fractional age into out: x, y, z, yaw, pitch. Ages past the oldest sample hold the oldest one.
     */
    public static void sampleRing(
            double[] xs, double[] ys, double[] zs, float[] yaws, float[] pitches,
            int newest, int count, int capacity, float age, double[] out) {
        float oldest = Math.max(0, count - 1);
        float clamped = age <= 0.0F ? 0.0F : Math.min(age, oldest);
        int younger = (int) clamped;
        int older = Math.min(younger + 1, (int) oldest);
        int a = ringIndex(newest, younger, capacity);
        int b = ringIndex(newest, older, capacity);
        float t = segmentBlend(xs[a], ys[a], zs[a], xs[b], ys[b], zs[b], clamped - younger);
        out[0] = xs[a] + (xs[b] - xs[a]) * t;
        out[1] = ys[a] + (ys[b] - ys[a]) * t;
        out[2] = zs[a] + (zs[b] - zs[a]) * t;
        out[3] = lerpDegrees(yaws[a], yaws[b], t);
        out[4] = pitches[a] + (pitches[b] - pitches[a]) * t;
    }

    /**
     * The trace sent to the clients: {@code points} positions at even steps of {@code span} ticks of the user's
     * history, from the origin (where the rewind was used) to the landing (where it put the user), relative to the
     * landing, with body yaw. With fewer than two samples only the origin and the landing are known.
     */
    public static float[] resample(
            double[] xs, double[] ys, double[] zs, float[] yaws,
            int newest, int count, int capacity, int span,
            double originX, double originY, double originZ, float originYaw,
            double landingX, double landingY, double landingZ, float landingYaw,
            int points) {
        int used = count < 2 || span < 1 ? 2 : Math.max(2, points);
        float[] path = new float[used * FLOATS_PER_POINT];
        put(path, 0, originX - landingX, originY - landingY, originZ - landingZ, originYaw);
        int oldest = Math.max(0, count - 1);
        for (int i = 1; i < used - 1; i++) {
            double age = (double) i * span / (used - 1);
            int younger = (int) Math.min(Math.floor(age), oldest);
            int older = Math.min(younger + 1, oldest);
            int a = ringIndex(newest, younger, capacity);
            int b = ringIndex(newest, older, capacity);
            float t = younger >= oldest ? 0.0F : segmentBlend(
                    xs[a], ys[a], zs[a], xs[b], ys[b], zs[b], (float) (age - younger));
            put(path, i,
                    xs[a] + (xs[b] - xs[a]) * t - landingX,
                    ys[a] + (ys[b] - ys[a]) * t - landingY,
                    zs[a] + (zs[b] - zs[a]) * t - landingZ,
                    lerpDegrees(yaws[a], yaws[b], t));
        }
        put(path, used - 1, 0.0D, 0.0D, 0.0D, landingYaw);
        return path;
    }

    private static void put(float[] path, int point, double x, double y, double z, float yaw) {
        int a = point * FLOATS_PER_POINT;
        path[a] = (float) x;
        path[a + 1] = (float) y;
        path[a + 2] = (float) z;
        path[a + 3] = yaw;
    }
}
