package rotp.addons.lonesomeme.rope;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The curve a slack rope hangs in, worked out alike on both sides: the client draws it, the server sends a body along it.
 * Its nodes run from the hook (0) to the hand; a taut rope is a straight line and costs nothing.
 */
public final class RopeCurve {
    public static final double SEGMENT_BLOCKS = 0.45;
    public static final int MAX_NODES = 240;
    private static final int ITERATIONS = 10;
    private static final double GRAVITY = 0.04;
    private static final double DAMPING = 0.97;
    private static final double SKIN = 0.04;
    private Vec3[] position = {};
    private Vec3[] previous = {};
    private Vec3[] last = {};
    private boolean straight = true;
    private Vec3 lineEnd = Vec3.ZERO;
    private Vec3 lineHand = Vec3.ZERO;
    private int nodes;

    /** One tick of the rope; {@code length} is what is let out, in blocks. A rope that turns slack falls from its last straight line. */
    void tick(Level level, Vec3 end, Vec3 hand, double length, boolean forceStraight) {
        boolean wasStraight = straight;
        straight = forceStraight || end.distanceTo(hand) >= length - 0.05;
        if (straight || nodes == 0) {
            nodes = Mth.clamp((int) Math.ceil(length / SEGMENT_BLOCKS) + 1, 2, MAX_NODES);
            lineEnd = end;
            lineHand = hand;
        }
        if (straight) {
            return;
        }
        if (wasStraight) {
            startFromLine();
        }
        System.arraycopy(position, 0, last, 0, position.length);

        int tail = position.length - 1;
        double restLength = length / tail;
        for (int i = 1; i < tail; i++) {
            Vec3 velocity = position[i].subtract(previous[i]).scale(DAMPING);
            previous[i] = position[i];
            position[i] = position[i].add(velocity).add(0.0, -GRAVITY, 0.0);
        }
        position[0] = end;
        position[tail] = hand;
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            for (int i = 0; i < tail; i++) {
                Vec3 delta = position[i + 1].subtract(position[i]);
                double distance = delta.length();
                if (distance < 1.0E-6 || i == 0 && i + 1 == tail) {
                    continue;
                }
                Vec3 correction = delta.scale((distance - restLength) / distance);
                if (i == 0) {
                    position[i + 1] = position[i + 1].subtract(correction);
                }
                else if (i + 1 == tail) {
                    position[i] = position[i].add(correction);
                }
                else {
                    Vec3 half = correction.scale(0.5);
                    position[i] = position[i].add(half);
                    position[i + 1] = position[i + 1].subtract(half);
                }
            }
            if (iteration % 3 == 2) {
                collide(level);
            }
        }
        collide(level);
    }

    public boolean isStraight() {
        return straight;
    }

    /** How many nodes the rope has, both ends counted; also while it is straight. */
    public int nodes() {
        return nodes;
    }

    /** Where a node of a slack rope is between the last tick and this one. Not to be asked while the rope is straight. */
    public Vec3 node(int node, float partialTick) {
        return last[node].lerp(position[node], partialTick);
    }

    private void startFromLine() {
        position = new Vec3[nodes];
        previous = new Vec3[nodes];
        last = new Vec3[nodes];
        for (int i = 0; i < nodes; i++) {
            position[i] = lineEnd.lerp(lineHand, (double) i / (nodes - 1));
            previous[i] = position[i];
        }
    }

    private void collide(Level level) {
        for (int i = 1; i < position.length - 1; i++) {
            Vec3 outside = outOf(level, position[i], SKIN);
            if (outside != position[i]) {
                position[i] = outside;
                previous[i] = outside;
            }
        }
    }

    // The point itself where it is in no block, or in one that is closed in on all sides.
    private static Vec3 outOf(Level level, Vec3 point, double marginBlocks) {
        BlockPos cell = BlockPos.containing(point);
        if (!isSolid(level, cell)) {
            return point;
        }
        Direction bestFace = null;
        double bestDistance = Double.MAX_VALUE;
        for (Direction face : Direction.values()) {
            if (isSolid(level, cell.relative(face))) {
                continue;
            }
            double distance = distanceTo(face, cell, point);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestFace = face;
            }
        }
        return bestFace == null ? point : moved(point, bestFace, bestDistance + marginBlocks);
    }

    /**
     * The nearest place that is this far from the blocks around it, less than half a block: out of the block the point is in
     * and off the faces beside it. A point in a block that is closed in on all sides stays there. Both sides.
     */
    public static Vec3 clearOf(Level level, Vec3 point, double marginBlocks) {
        Vec3 clear = outOf(level, point, marginBlocks);
        BlockPos cell = BlockPos.containing(clear);
        if (isSolid(level, cell)) {
            return clear;
        }
        for (Direction face : Direction.values()) {
            double lacking = marginBlocks - distanceTo(face, cell, clear);
            if (lacking > 0.0 && isSolid(level, cell.relative(face))) {
                clear = moved(clear, face, -lacking);
            }
        }
        return clear;
    }

    private static double distanceTo(Direction face, BlockPos cell, Vec3 point) {
        double coord = point.get(face.getAxis()) - cell.get(face.getAxis());
        return face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 - coord : coord;
    }

    private static Vec3 moved(Vec3 point, Direction face, double blocks) {
        return point.add(face.getStepX() * blocks, face.getStepY() * blocks, face.getStepZ() * blocks);
    }

    /**
     * Whether the rope lies on a block instead of passing through. On the server a plain block read would load the chunk; a
     * client reads air where it has none.
     */
    public static boolean isSolid(Level level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())) != null
                && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }
}
