package rotp.addons.lonesomeme.arm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.lonesomeme.rope.RopeCurve;

/** How the detached arm is on its rope: the palm on the line, the rest of the arm behind it, away from where the owner looks. */
public final class ArmPose {
    /** From the origin of the arm's model, near the shoulder, to the middle of the palm. */
    public static final float PALM_BLOCKS = 9.0F / 16.0F;
    // From the palm to the end of the shoulder.
    private static final int LENGTH_PIXELS = 11;
    // Half of the arm with its sleeve.
    private static final double HALF_WIDTH_BLOCKS = 0.15;
    private static final int MAX_BENDS = 3;

    private ArmPose() {}

    /** The place of the palm for a place on the rope: there, or as far off a block it touches as the arm is thick. */
    public static Vec3 palm(Level level, Vec3 onRope) {
        return RopeCurve.clearOf(level, onRope, HALF_WIDTH_BLOCKS);
    }

    /**
     * Where the arm points, a unit vector: where its owner looks, or as near to that as keeps the arm out of the block the
     * rope lies on. The palm stays in its place.
     */
    public static Vec3 aim(Level level, Vec3 palm, Vec3 look) {
        Vec3 aim = look;
        for (int bend = 0; bend < MAX_BENDS; bend++) {
            Vec3 outward = null;
            double limit = 0.0;
            double least = Double.MAX_VALUE;
            for (Direction face : Direction.values()) {
                Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
                double most = mostAwayFrom(level, face, normal, palm, aim);
                double over = aim.dot(normal) - most;
                if (over > 1.0E-6 && over < least) {
                    outward = normal;
                    limit = most;
                    least = over;
                }
            }
            if (outward == null) return aim;
            aim = bent(aim, outward, limit);
        }
        return aim;
    }

    // How much of the aim may go straight away from a face, 1 for all. The whole arm is asked: its shoulder can be past the
    // edge of a block its middle goes through.
    private static double mostAwayFrom(Level level, Direction face, Vec3 normal, Vec3 palm, Vec3 aim) {
        double most = 1.0;
        for (int pixel = 1; pixel <= LENGTH_PIXELS; pixel++) {
            double behindPalm = pixel / 16.0;
            BlockPos block = BlockPos.containing(palm.subtract(aim.scale(behindPalm)).subtract(normal.scale(HALF_WIDTH_BLOCKS)));
            double palmOutside = palm.subtract(Vec3.atCenterOf(block)).dot(normal) - 0.5;
            double here = Mth.clamp((palmOutside - HALF_WIDTH_BLOCKS) / behindPalm, -1.0, 1.0);
            if (palmOutside >= 0.0 && here < most && aim.dot(normal) > here && RopeCurve.isSolid(level, block)
                    && !RopeCurve.isSolid(level, block.relative(face))) most = here;
        }
        return most;
    }

    // The same direction along the face, with no more than this of it straight away from the face.
    private static Vec3 bent(Vec3 aim, Vec3 outward, double limit) {
        Vec3 along = aim.subtract(outward.scale(aim.dot(outward)));
        if (along.lengthSqr() < 1.0E-8) along = outward.y == 0.0 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(0.0, 0.0, 1.0);
        return along.normalize().scale(Math.sqrt(1.0 - limit * limit)).add(outward.scale(limit));
    }
}
