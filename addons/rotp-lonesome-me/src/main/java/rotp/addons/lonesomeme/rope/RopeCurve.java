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
            BlockPos cell = BlockPos.containing(position[i]);
            if (!isSolid(level, cell)) {
                continue;
            }
            Vec3 local = position[i].subtract(cell.getX(), cell.getY(), cell.getZ());
            Direction bestFace = null;
            double bestDistance = Double.MAX_VALUE;
            for (Direction face : Direction.values()) {
                if (isSolid(level, cell.relative(face))) {
                    continue;
                }
                double coord = switch (face.getAxis()) {
                    case X -> local.x;
                    case Y -> local.y;
                    case Z -> local.z;
                };
                double distance = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 - coord : coord;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestFace = face;
                }
            }
            if (bestFace != null) {
                double shift = bestDistance + SKIN;
                position[i] = position[i].add(bestFace.getStepX() * shift, bestFace.getStepY() * shift,
                        bestFace.getStepZ() * shift);
                previous[i] = position[i];
            }
        }
    }

    // On the server a plain block read would load the chunk; a client reads air where it has none.
    private static boolean isSolid(Level level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())) != null
                && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }
}
