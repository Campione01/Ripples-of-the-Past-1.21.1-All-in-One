package rotp.addons.twoh.client.canonfx.overwrite.real;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealBlockChange.Change;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;

/**
 * The front of violet black that runs over a block as it is written: from where it is touched, on the side it is seen from,
 * across it. ow_dark.fsh draws it by these uniforms, and {@link OldBlock} keeps the old block before it. Positions
 * are from the lowest corner of the change's box, in blocks. {@link #reached} and {@link #lies} may run on any thread.
 */
@OnlyIn(Dist.CLIENT)
public final class BlockFront {
    /** How much a point's distance along the way, its distance from the touch, and the slow and the fine noise count. */
    private static final float ALONG = 0.70F;
    private static final float ROUND = 0.42F;
    private static final float WANDER = 0.55F;
    private static final float RAGGED = 0.12F;
    /** The farthest a corner may lie without the noises: the front ends at 1.13 and they put up to about 0.13 on it. */
    private static final double REACHES = 0.97;
    /** overwrite_body.glsl's: how fine the two noises are, and where in them a write lies. */
    private static final double SLOW_NOISE = 1.5;
    private static final double FINE_NOISE = 5.0;
    private static final double SHIFT_X = 3.7;
    private static final double SHIFT_Z = 7.1;
    private static final double FINE_SHIFT = 1.7;

    private final float touchX;
    private final float touchY;
    private final float touchZ;
    private final float wayX;
    private final float wayY;
    private final float wayZ;
    private final double size;
    private final double phase;
    /** Below 1 where the farthest corner would else still wait for the front as the picture ends. */
    private final float pace;

    /** {@code from}: the point the block is seen from as it changes, in the world. */
    public BlockFront(Change change, double fromX, double fromY, double fromZ) {
        double sx = change.sizeX();
        double sy = change.sizeY();
        double sz = change.sizeZ();
        double ex = fromX - change.x() - 0.5 * sx;
        double ey = fromY - change.y() - 0.5 * sy;
        double ez = fromZ - change.z() - 0.5 * sz;
        double length = Math.max(Math.sqrt(ex * ex + ey * ey + ez * ez), 1.0E-6);
        double level = Math.max(Math.hypot(ex, ez), 1.0E-6);
        double side = Math.floorMod(change.seed(), 2L) == 0L ? 1.0 : -1.0;
        // where the line from the eye to the middle meets the box, moved to one side
        double toFace = 0.5 / Math.max(Math.max(Math.abs(ex) / sx, Math.abs(ey) / sy), Math.max(Math.abs(ez) / sz, 1.0E-6));
        touchX = (float) (0.5 * sx + ex * toFace + 0.25 * side * -ez / level * sx);
        touchY = (float) (0.5 * sy + ey * toFace + 0.10 * sy);
        touchZ = (float) (0.5 * sz + ez * toFace + 0.25 * side * ex / level * sz);
        double wx = -0.8 * ex / length + 0.55 * side * ez / level;
        double wy = -0.8 * ey / length - 0.25 + 0.4 * (change.phase() - 0.5);
        double wz = -0.8 * ez / length - 0.55 * side * ex / level;
        double w = Math.max(Math.sqrt(wx * wx + wy * wy + wz * wz), 1.0E-6);
        wayX = (float) (wx / w);
        wayY = (float) (wy / w);
        wayZ = (float) (wz / w);
        size = Math.max(sx, Math.max(sy, sz));
        phase = change.phase();
        double farthest = 0.0;
        for (int corner = 0; corner < 8; corner++) {
            double fx = ((corner & 1) * sx - touchX) / size;
            double fy = ((corner >> 1 & 1) * sy - touchY) / size;
            double fz = ((corner >> 2) * sz - touchZ) / size;
            farthest = Math.max(farthest, ALONG * (fx * wayX + fy * wayY + fz * wayZ) + ROUND * Math.sqrt(fx * fx + fy * fy + fz * fz));
        }
        pace = (float) Math.min(1.0, REACHES / Math.max(farthest, 1.0E-6));
    }

    /** How far the front has come at that age in ticks: over the whole block a little before today's picture ends (10). */
    public static float reached(float age) {
        return -0.15F + 1.28F * RealHealing.smooth((age + 2.0F) / 11.8F);
    }

    /** Where a point of the block lies on the front's way: the front is there when {@link #reached} is as much. */
    public float lies(double x, double y, double z) {
        double fx = (x - touchX) / size;
        double fy = (y - touchY) / size;
        double fz = (z - touchZ) / size;
        double shiftX = phase * SHIFT_X;
        double shiftZ = phase * SHIFT_Z;
        double slow = RealFxTables.fbm(x * SLOW_NOISE + shiftX, y * SLOW_NOISE, z * SLOW_NOISE + shiftZ, 2);
        double fine = RealFxTables.fbm(x * FINE_NOISE + shiftX * FINE_SHIFT, y * FINE_NOISE, z * FINE_NOISE + shiftZ * FINE_SHIFT, 3);
        return (float) (pace * (ALONG * (fx * wayX + fy * wayY + fz * wayZ) + ROUND * Math.sqrt(fx * fx + fy * fy + fz * fz))
                + WANDER * (slow - 0.5) + RAGGED * (fine - 0.5));
    }

    void set(RealFxProgram p, float age) {
        p.set("Touch", touchX, touchY, touchZ).set("Way", wayX, wayY, wayZ).set("FrontShape", pace * ALONG, pace * ROUND, WANDER, RAGGED)
                .set("FrontAt", reached(age));
    }
}
