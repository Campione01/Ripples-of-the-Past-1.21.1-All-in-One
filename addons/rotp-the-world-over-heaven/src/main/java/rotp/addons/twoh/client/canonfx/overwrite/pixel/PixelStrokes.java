package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.Arrays;

import org.joml.Vector3f;

import rotp.addons.twoh.client.canonfx.overwrite.lasting.TongueSink;

/**
 * Single tongues that stand in the room, taken down as numbers on a plane that faces the camera, so that the worker thread
 * needs no camera: each where the eye sees it, however far before or behind the plane it stands. Filled on the render thread,
 * then only read.
 */
final class PixelStrokes implements TongueSink {
    /** Root, middle and tip, x and y each, in blocks from the plane's origin; half the width; how much; its number. */
    static final int NUMBERS = 9;
    static final int POINTS = 3;
    /** More of a tongue's light than this makes it no longer or wider. */
    private static final float WHOLE_FROM = 1.0F / 1.5F;
    private static final float LEAST_KEPT = 0.05F;
    /** The cells need a wider tongue than smoke does; but a short one stays slim, or it would be a ball. */
    private static final float WIDER = 1.5F;
    private static final float LEAST_WIDTH = 0.7F / 16.0F;
    private static final float WIDTH_OF_LENGTH = 0.30F;
    private static final float SHORTEST = 0.02F;
    private static final float NEAREST = 0.05F;

    private final Vector3f origin;
    private final Vector3f right;
    private final Vector3f up;
    private final Vector3f forward;
    private final float cell;
    private final float depth;
    float[] numbers = new float[16 * NUMBERS];
    int count;
    /** The last haze that was given: where, its radius, and how much of it there is. */
    float hazeX;
    float hazeY;
    float hazeRadius;
    float hazeMuch;
    float hazeNumber;
    /** The unit direction from its middle to its tongue's root: it lies along the thing it surrounds. */
    float hazeWayX = 1.0F;
    float hazeWayY;

    /** For tongues that are given on the plane itself ({@link #flat(float, float, float, float, float, float, float, float, float)}). */
    static PixelStrokes flat(float cell) {
        return new PixelStrokes(new Vector3f(0.0F, 0.0F, -1.0F), new Vector3f(1.0F, 0.0F, 0.0F), new Vector3f(0.0F, 1.0F, 0.0F),
                new Vector3f(0.0F, 0.0F, -1.0F), cell);
    }

    /** @param origin of the plane, camera-relative; the others are the camera's axes, {@code cell} in blocks */
    PixelStrokes(Vector3f origin, Vector3f right, Vector3f up, Vector3f forward, float cell) {
        this.origin = origin;
        this.right = right;
        this.up = up;
        this.forward = forward;
        this.cell = cell;
        depth = origin.dot(forward);
    }

    @Override
    public void add(Vector3f root, Vector3f mid, Vector3f tip, float halfWide, float much, float number, Vector3f middle, float haze) {
        if (haze > 0.0F) {
            float[] at = new float[4];
            onPlane(middle, at, 0);
            onPlane(root, at, 2);
            hazeX = at[0];
            hazeY = at[1];
            float way = (float) Math.hypot(at[2] - at[0], at[3] - at[1]);
            hazeWayX = way > 1.0E-3F ? (at[2] - at[0]) / way : 1.0F;
            hazeWayY = way > 1.0E-3F ? (at[3] - at[1]) / way : 0.0F;
            hazeRadius = haze * depth / Math.max(middle.dot(forward), NEAREST);
            hazeMuch = much;
            hazeNumber = number;
        }
        float keep = (float) Math.sqrt(Math.min(much / WHOLE_FROM, 1.0F));
        // a haze without a tongue has one that is too short to be seen
        if (keep <= LEAST_KEPT || root.distance(tip) < SHORTEST) {
            return;
        }
        float[] p = new float[2 * POINTS];
        onPlane(root, p, 0);
        onPlane(mid, p, 2);
        onPlane(tip, p, 4);
        flat(p[0], p[1], p[2], p[3], p[4], p[5], WIDER * halfWide, keep, number);
    }

    /** A tongue on the plane itself, {@code wide} half its width at the root and {@code keep} how much of it there is, 0 to 1. */
    void flat(float rootX, float rootY, float midX, float midY, float tipX, float tipY, float wide, float keep, float number) {
        if (keep <= LEAST_KEPT) {
            return;
        }
        if ((count + 1) * NUMBERS > numbers.length) {
            numbers = Arrays.copyOf(numbers, 2 * numbers.length);
        }
        float whole = (float) (Math.hypot(midX - rootX, midY - rootY) + Math.hypot(tipX - midX, tipY - midY));
        float fits = Math.min(Math.max(wide, LEAST_WIDTH), Math.max(WIDTH_OF_LENGTH * whole, 1.3F * cell));
        float[] all = {rootX, rootY, midX, midY, tipX, tipY, Math.max(fits, 0.95F * cell / keep), keep, number};
        System.arraycopy(all, 0, numbers, count++ * NUMBERS, NUMBERS);
    }

    private void onPlane(Vector3f p, float[] into, int o) {
        float scale = depth / Math.max(p.dot(forward), NEAREST);
        float x = p.x * scale - origin.x;
        float y = p.y * scale - origin.y;
        float z = p.z * scale - origin.z;
        into[o] = x * right.x + y * right.y + z * right.z;
        into[o + 1] = x * up.x + y * up.y + z * up.z;
    }
}
