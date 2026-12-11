package rotp.addons.twoh.blackhole;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

final class BlackHolePhysics {
    static final double MAX_ACCELERATION = 0.18;
    private static final double MISS = Double.POSITIVE_INFINITY;
    private static final double GRAVITY = 5.3;
    private static final double SOFTENING_SQUARED = 4.0;
    private static final int MAX_SWEEP_CELLS = 512;
    private static final int MAX_SHAPE_BOXES = 128;
    private static final Sweep CLEAR = new Sweep(MISS, Obstruction.NONE);

    private BlackHolePhysics() {}

    static boolean finite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }

    static Vec3 clampLength(Vec3 vector, double maximum) {
        if (!finite(vector) || !Double.isFinite(maximum) || maximum <= 0) {
            return Vec3.ZERO;
        }
        double squared = vector.lengthSqr();
        double maximumSquared = maximum * maximum;
        if (Double.isFinite(squared) && maximumSquared > 0 && squared <= maximumSquared) {
            return squared == 0 && vector.x == 0 && vector.y == 0 && vector.z == 0 ? Vec3.ZERO : vector;
        }
        double largest = Math.max(Math.abs(vector.x), Math.max(Math.abs(vector.y), Math.abs(vector.z)));
        if (largest == 0) {
            return Vec3.ZERO;
        }
        Vec3 unitScale = new Vec3(vector.x / largest, vector.y / largest, vector.z / largest);
        double limit = maximum / unitScale.length();
        return largest <= limit ? vector : unitScale.scale(limit);
    }

    static double strength(int age) {
        double t = Mth.clamp(age / 20.0, 0, 1);
        return 0.65 + 0.35 * t * t * (3 - 2 * t);
    }

    static Vec3 acceleration(Vec3 towards, double strength) {
        return clampLength(softenedField(towards, strength), MAX_ACCELERATION);
    }

    private static Vec3 softenedField(Vec3 towards, double strength) {
        if (!finite(towards) || !Double.isFinite(strength) || strength <= 0) {
            return Vec3.ZERO;
        }
        double softenedDistanceSquared = towards.lengthSqr() + SOFTENING_SQUARED;
        return towards.scale((GRAVITY / softenedDistanceSquared / Math.sqrt(softenedDistanceSquared)) * strength);
    }

    static double tidalFactor(Vec3 bodyCenter, AABB body, Vec3 centre,
            double coreRadius, double horizonRadius, double strength) {
        if (!finite(bodyCenter) || !finite(centre) || !finite(body) || !Double.isFinite(coreRadius)
                || !Double.isFinite(horizonRadius) || !Double.isFinite(strength)
                || coreRadius <= 0 || horizonRadius < 0 || strength <= 0) {
            return 0;
        }
        Vec3 towards = centre.subtract(bodyCenter);
        double distance = towards.length();
        if (distance <= horizonRadius) {
            return 1;
        }
        if (distance >= coreRadius) {
            return 0;
        }
        Vec3 radial = towards.scale(1 / distance);
        double halfDepth = (Math.abs(radial.x) * body.getXsize() + Math.abs(radial.y) * body.getYsize()
                + Math.abs(radial.z) * body.getZsize()) * 0.5;
        Vec3 near = softenedField(towards.subtract(radial.scale(halfDepth)), strength);
        Vec3 far = softenedField(towards.add(radial.scale(halfDepth)), strength);
        double gradient = Mth.clamp(near.distanceTo(far) / MAX_ACCELERATION, 0, 1);
        double t = (coreRadius - distance) / (coreRadius - horizonRadius);
        double approach = t * t * (3 - 2 * t);
        return approach * (approach + (1 - approach) * gradient);
    }

    /** First fraction of a finite segment inside the sphere. Starting on its surface counts as entry. */
    static double firstHorizon(Vec3 start, Vec3 step, Vec3 centre, double radius) {
        if (!finite(start) || !finite(step) || !finite(centre) || !Double.isFinite(radius) || radius < 0) {
            return MISS;
        }
        Vec3 offset = start.subtract(centre);
        double outside = offset.lengthSqr() - radius * radius;
        if (outside <= 0) {
            return 0;
        }
        double speedSquared = step.lengthSqr();
        double approach = -offset.dot(step);
        if (speedSquared == 0 || approach <= 0) {
            return MISS;
        }
        double discriminant = Math.fma(-speedSquared, outside, approach * approach);
        if (discriminant < 0 || !Double.isFinite(discriminant)) {
            return MISS;
        }
        double entry = outside / (approach + Math.sqrt(discriminant));
        return entry <= 1 ? entry : MISS;
    }

    static Sweep firstBlock(ServerLevel level, AABB body, Vec3 step, double until) {
        return firstBlock(level, body, step, until, CollisionContext.empty());
    }

    /** Tests block collision shapes with the moving volume, up to a fraction of the original motion. */
    static Sweep firstBlock(ServerLevel level, AABB body, Vec3 step, double until, CollisionContext context) {
        if (!finite(body) || !finite(step) || !Double.isFinite(until) || until < 0 || until > 1) {
            return new Sweep(0, Obstruction.BUDGET);
        }
        AABB region = body.expandTowards(step.scale(until));
        if (!finite(region) || region.minX < -30_000_001 || region.maxX > 30_000_001
                || region.minZ < -30_000_001 || region.maxZ > 30_000_001
                || region.minY < -30_000_001 || region.maxY > 30_000_001) {
            return new Sweep(0, Obstruction.BUDGET);
        }

        // Neighboring cells can contribute protruding collision shapes, such as fences and moving pistons.
        int minX = Mth.floor(region.minX) - 1;
        int minY = Math.max(Mth.floor(region.minY) - 1, level.getMinBuildHeight());
        int minZ = Mth.floor(region.minZ) - 1;
        int maxX = Mth.floor(region.maxX) + 1;
        int maxY = Math.min(Mth.floor(region.maxY) + 1, level.getMaxBuildHeight() - 1);
        int maxZ = Mth.floor(region.maxZ) + 1;
        long columns = (long) (maxX - minX + 1) * (maxZ - minZ + 1);
        if (columns > MAX_SWEEP_CELLS || Math.max(1, maxY - minY + 1) > MAX_SWEEP_CELLS / columns) {
            return new Sweep(0, Obstruction.BUDGET);
        }

        LoadedBlocks blocks = new LoadedBlocks(level);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Sweep first = CLEAR;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double limit = Math.min(until, first.fraction());
                LevelChunk chunk = blocks.chunk(x, z);
                if (chunk == null) {
                    AABB column = new AABB(x, region.minY - 1, z, x + 1, region.maxY + 1, z + 1);
                    double entry = firstContact(body, step, column, limit);
                    if (entry < first.fraction()) {
                        first = new Sweep(entry, Obstruction.UNLOADED);
                    }
                    continue;
                }
                for (int y = minY; y <= maxY; y++) {
                    pos.set(x, y, z);
                    BlockState state = chunk.getBlockState(pos);
                    if (state.isAir()) {
                        continue;
                    }
                    AABB possible = new AABB(x - 1, y - 1, z - 1, x + 2, y + 2, z + 2);
                    double possibleEntry = firstContact(body, step, possible, Math.min(limit, first.fraction()));
                    if (possibleEntry == MISS) {
                        continue;
                    }
                    blocks.missing = false;
                    var shape = state.getCollisionShape(blocks, pos, context);
                    if (blocks.missing) {
                        if (possibleEntry < first.fraction()) {
                            first = new Sweep(possibleEntry, Obstruction.UNLOADED);
                        }
                        continue;
                    }
                    if (shape.isEmpty()) {
                        continue;
                    }
                    List<AABB> boxes = shape.toAabbs();
                    if (boxes.size() > MAX_SHAPE_BOXES) {
                        return new Sweep(0, Obstruction.BUDGET);
                    }
                    for (AABB box : boxes) {
                        double entry = firstContact(body, step, box.move(x, y, z), Math.min(limit, first.fraction()));
                        if (entry < first.fraction()) {
                            first = new Sweep(entry, Obstruction.BLOCK);
                        }
                    }
                }
            }
        }
        return first;
    }

    /** Slab intersection in movement time. Face contact while moving away or parallel allows native sliding. */
    private static double firstContact(AABB body, Vec3 step, AABB obstacle, double until) {
        if (step.x == 0 && (body.maxX <= obstacle.minX || body.minX >= obstacle.maxX)
                || step.y == 0 && (body.maxY <= obstacle.minY || body.minY >= obstacle.maxY)
                || step.z == 0 && (body.maxZ <= obstacle.minZ || body.minZ >= obstacle.maxZ)) {
            return MISS;
        }
        double enterX = step.x > 0 ? (obstacle.minX - body.maxX) / step.x
                : step.x < 0 ? (obstacle.maxX - body.minX) / step.x : Double.NEGATIVE_INFINITY;
        double enterY = step.y > 0 ? (obstacle.minY - body.maxY) / step.y
                : step.y < 0 ? (obstacle.maxY - body.minY) / step.y : Double.NEGATIVE_INFINITY;
        double enterZ = step.z > 0 ? (obstacle.minZ - body.maxZ) / step.z
                : step.z < 0 ? (obstacle.maxZ - body.minZ) / step.z : Double.NEGATIVE_INFINITY;
        double exitX = step.x > 0 ? (obstacle.maxX - body.minX) / step.x
                : step.x < 0 ? (obstacle.minX - body.maxX) / step.x : MISS;
        double exitY = step.y > 0 ? (obstacle.maxY - body.minY) / step.y
                : step.y < 0 ? (obstacle.minY - body.maxY) / step.y : MISS;
        double exitZ = step.z > 0 ? (obstacle.maxZ - body.minZ) / step.z
                : step.z < 0 ? (obstacle.minZ - body.maxZ) / step.z : MISS;
        double entry = Math.max(0, Math.max(enterX, Math.max(enterY, enterZ)));
        double exit = Math.min(exitX, Math.min(exitY, exitZ));
        return entry <= until && entry < exit ? entry : MISS;
    }

    private static boolean finite(AABB box) {
        return Double.isFinite(box.minX) && Double.isFinite(box.minY) && Double.isFinite(box.minZ)
                && Double.isFinite(box.maxX) && Double.isFinite(box.maxY) && Double.isFinite(box.maxZ);
    }

    enum Obstruction { NONE, BLOCK, UNLOADED, BUDGET }

    record Sweep(double fraction, Obstruction obstruction) {}

    private static final class LoadedBlocks implements BlockGetter {
        private final ServerLevel level;
        private long lastKey = Long.MIN_VALUE;
        private @Nullable LevelChunk lastChunk;
        private boolean missing;

        private LoadedBlocks(ServerLevel level) {
            this.level = level;
        }

        private @Nullable LevelChunk chunk(int x, int z) {
            int chunkX = x >> 4;
            int chunkZ = z >> 4;
            long key = ChunkPos.asLong(chunkX, chunkZ);
            if (key != lastKey) {
                lastKey = key;
                lastChunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            }
            return lastChunk;
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            LevelChunk chunk = chunk(pos.getX(), pos.getZ());
            missing |= chunk == null;
            return chunk == null ? null : chunk.getBlockEntities().get(pos);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            LevelChunk chunk = chunk(pos.getX(), pos.getZ());
            missing |= chunk == null;
            return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return level.getMinBuildHeight();
        }
    }
}
