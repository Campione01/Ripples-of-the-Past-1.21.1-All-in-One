package rotp.addons.tubularbells;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.core.api.world.FinishedChunks;

/** Fly directly until obstructed. Only then search loaded cells for a route around the obstruction. */
final class BalloonFlight {
    private static final int SEARCH_BUDGET = 320;
    private static final int RETRY_TICKS = 12;
    private static final Direction[] DOG_ORDER = {Direction.NORTH, Direction.SOUTH, Direction.WEST,
            Direction.EAST, Direction.DOWN, Direction.UP};
    private static final Direction[] SWAN_ORDER = {Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST, Direction.DOWN};

    private final Deque<Vec3> route = new ArrayDeque<>();
    private UUID prey;
    private Vec3 routeGoal;
    private int retry;

    void clear() {
        prey = null;
        routeGoal = null;
        route.clear();
        retry = 0;
    }

    Vec3 step(BalloonEntity balloon, Entity target) {
        Vec3 from = balloon.getBoundingBox().getCenter();
        AABB body = target.getBoundingBox();
        Vec3 center = body.getCenter();
        // An item on the floor is shorter than the animal. Touch it without steering into the ground.
        Vec3 aim = new Vec3(center.x, Math.max(center.y, body.minY + balloon.getBbHeight() * 0.5), center.z);
        if (!target.getUUID().equals(prey) || routeGoal != null && aim.distanceToSqr(routeGoal) > 4) {
            clear();
            prey = target.getUUID();
        }
        if (retry > 0) {
            --retry;
        }
        boolean swan = balloon.form() == BalloonForm.SWAN;
        double speed = swan ? 0.40 : 0.32;
        while (!route.isEmpty() && from.distanceToSqr(route.peekFirst()) < 1.0E-8) {
            route.removeFirst();
        }
        Vec3 destination = route.peekFirst();
        if (destination == null) {
            double distance = aim.subtract(from).horizontalDistance();
            double lift = swan ? Math.min(3.5, Math.max(0, distance - 2) * 1.2) : 0;
            destination = aim.add(0, lift, 0);
        }
        Vec3 step = toward(from, destination, speed);
        if (clearSweep(balloon, from, step)) {
            return step;
        }

        route.clear();
        if (retry == 0) {
            routeGoal = aim;
            findRoute(balloon, from, BlockPos.containing(aim), swan ? SWAN_ORDER : DOG_ORDER);
            if (!route.isEmpty()) {
                return toward(from, route.getFirst(), speed);
            }
            retry = RETRY_TICKS;
        }
        return Vec3.ZERO;
    }

    private static Vec3 toward(Vec3 from, Vec3 to, double speed) {
        Vec3 delta = to.subtract(from);
        return delta.lengthSqr() <= speed * speed ? delta : delta.normalize().scale(speed);
    }

    private record Cell(BlockPos pos, Cell parent, int steps, int remaining, int order) {
        int score() {
            return steps + 2 * remaining;
        }
    }

    private void findRoute(BalloonEntity balloon, Vec3 from, BlockPos goal, Direction[] directions) {
        BlockPos start = BlockPos.containing(from);
        Vec3 entry = Vec3.atCenterOf(start);
        if (!clearSweep(balloon, from, entry.subtract(from))) {
            return;
        }
        PriorityQueue<Cell> frontier = new PriorityQueue<>(Comparator.comparingInt(Cell::score)
                .thenComparingInt(Cell::remaining).thenComparingInt(Cell::order));
        Set<BlockPos> visited = new HashSet<>();
        Cell best = new Cell(start, null, 0, start.distManhattan(goal), 0);
        visited.add(start);
        frontier.add(best);

        for (int i = 0; i < SEARCH_BUDGET && !frontier.isEmpty(); ++i) {
            Cell current = frontier.remove();
            if (current.remaining < best.remaining) {
                best = current;
            }
            if (current.remaining == 0) {
                break;
            }
            Vec3 point = Vec3.atCenterOf(current.pos);
            for (Direction direction : directions) {
                BlockPos next = current.pos.relative(direction);
                if (!visited.contains(next) && clearSweep(balloon, point, Vec3.atLowerCornerOf(direction.getNormal()))) {
                    visited.add(next);
                    frontier.add(new Cell(next, current, current.steps + 1, next.distManhattan(goal), visited.size()));
                }
            }
        }
        // A partial route can bring a distant doorway into reach on the next search.
        for (Cell node = best; node.parent != null; node = node.parent) {
            route.addFirst(Vec3.atCenterOf(node.pos));
        }
        if (!route.isEmpty() && from.distanceToSqr(entry) > 1.0E-8) {
            route.addFirst(entry);
        }
    }

    static boolean clearSweep(BalloonEntity balloon, Vec3 center, Vec3 step) {
        return clearSweep(balloon, center, step, null);
    }

    static boolean clearSweep(BalloonEntity balloon, Vec3 center, Vec3 step, Metal.Stock payment) {
        Level level = balloon.level();
        double width = balloon.getBbWidth();
        AABB swept = AABB.ofSize(center, width, balloon.getBbHeight(), width).expandTowards(step).deflate(1.0E-7);
        BlockPos min = BlockPos.containing(swept.minX, swept.minY, swept.minZ);
        BlockPos max = BlockPos.containing(swept.maxX, swept.maxY, swept.maxZ);
        if (!level.isInWorldBounds(min) || !level.isInWorldBounds(max)
                || !level.getWorldBorder().isWithinBounds(min) || !level.getWorldBorder().isWithinBounds(max)
                || !FinishedChunks.areReadyForCollision(level, min, max)) {
            return false;
        }
        CollisionContext context = CollisionContext.of(balloon);
        VoxelShape volume = Shapes.create(swept);
        // Walls and fences may project into the cell above them.
        for (BlockPos pos : BlockPos.betweenClosed(min.below(), max)) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || payment != null && payment.takes(pos)
                    || !balloon.form().trap() && (state.is(Blocks.IRON_BARS) || state.is(BlockTags.FENCES))) {
                continue;
            }
            VoxelShape shape = state.getCollisionShape(level, pos, context);
            if (!shape.isEmpty() && Shapes.joinIsNotEmpty(volume, shape.move(pos.getX(), pos.getY(), pos.getZ()),
                    BooleanOp.AND)) {
                return false;
            }
        }
        return true;
    }
}
