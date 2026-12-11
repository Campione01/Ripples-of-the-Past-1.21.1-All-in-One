package rotp.addons.twoh.overwrite;

import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class PositionLanding {
    private static final int SEARCH_RADIUS = 3;
    private static final int CROSSHAIR_RANGE = 128;
    private static final double EPSILON = 1.0E-7;

    enum Safety { UNSAFE, SUPPORTED, MIDAIR }

    private PositionLanding() {}

    @Nullable
    static Vec3 find(ServerLevel level, Vec3 origin, AABB bounds, @Nullable Entity moving, @Nullable Entity otherMoving,
            List<AABB> occupied) {
        BlockPos center = BlockPos.containing(origin);
        Vec3 closest = null;
        double closestDistance = SEARCH_RADIUS * SEARCH_RADIUS;
        for (BlockPos candidate : BlockPos.betweenClosed(center.offset(-SEARCH_RADIUS, -SEARCH_RADIUS, -SEARCH_RADIUS),
                center.offset(SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_RADIUS))) {
            Vec3 bottom = Vec3.atBottomCenterOf(candidate);
            double x = bottom.x - origin.x;
            double z = bottom.z - origin.z;
            if (x * x + z * z > closestDistance || !level.isInWorldBounds(candidate)
                    || !chunkReady(level, candidate.getX() >> 4, candidate.getZ() >> 4)) {
                continue;
            }
            double floor = level.getBlockFloorHeight(candidate);
            if (!Double.isFinite(floor) || floor > 1) {
                continue;
            }
            Vec3 feet = bottom.add(0, floor, 0);
            double distance = feet.distanceToSqr(origin);
            if (distance <= closestDistance
                    && safety(level, feet, bounds, moving, otherMoving, occupied) == Safety.SUPPORTED) {
                closest = feet;
                closestDistance = distance;
            }
        }
        return closest;
    }


    @Nullable
    static Vec3 beside(ServerLevel level, Vec3 origin, AABB bounds, Entity moving, List<AABB> occupied,
            boolean allowMidair) {
        for (int radius = 1; radius <= SEARCH_RADIUS; radius++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) == radius) {
                        Vec3 point = origin.add(x, 0, z);
                        Safety safety = safety(level, point, bounds, moving, null, occupied);
                        if (safety == Safety.SUPPORTED || (safety == Safety.MIDAIR && allowMidair)) {
                            return point;
                        }
                    }
                }
            }
        }
        return null;
    }

    static AABB bounds(Entity entity) {
        return entity.getBoundingBox().move(entity.position().scale(-1));
    }

    static boolean finite(Vec3 pos) {
        return Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z);
    }

    static Safety safety(ServerLevel level, Vec3 feet, AABB bounds, @Nullable Entity moving,
            @Nullable Entity otherMoving, List<AABB> occupied) {
        if (!finite(feet)) {
            return Safety.UNSAFE;
        }
        AABB box = bounds.move(feet);
        var border = level.getWorldBorder();
        if (box.minY <= level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                || box.minX < border.getMinX() || box.maxX >= border.getMaxX()
                || box.minZ < border.getMinZ() || box.maxZ >= border.getMaxZ()
                || !chunksReady(level, box) || !level.noBlockCollision(moving, box)) {
            return Safety.UNSAFE;
        }
        var min = BlockPos.containing(box.minX + EPSILON, box.minY - EPSILON, box.minZ + EPSILON);
        var max = BlockPos.containing(box.maxX - EPSILON, box.maxY - EPSILON, box.maxZ - EPSILON);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            var state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || EntityType.PLAYER.isBlockDangerous(state)) {
                return Safety.UNSAFE;
            }
        }
        if (occupied.stream().anyMatch(box::intersects)
                || !level.getEntities(moving, box, entity -> entity != otherMoving && entity.isAlive()
                        && !entity.isSpectator() && (entity instanceof LivingEntity || entity.canBeCollidedWith())).isEmpty()) {
            return Safety.UNSAFE;
        }
        return level.noBlockCollision(moving, box.move(0, -1.0E-4, 0)) ? Safety.MIDAIR : Safety.SUPPORTED;
    }

    private static boolean chunksReady(ServerLevel level, AABB box) {
        BlockPos min = BlockPos.containing(box.minX + EPSILON, box.minY, box.minZ + EPSILON);
        BlockPos max = BlockPos.containing(box.maxX - EPSILON, box.maxY, box.maxZ - EPSILON);
        for (int chunkX = min.getX() >> 4; chunkX <= max.getX() >> 4; chunkX++) {
            for (int chunkZ = min.getZ() >> 4; chunkZ <= max.getZ() >> 4; chunkZ++) {
                if (!chunkReady(level, chunkX, chunkZ)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean chunkReady(ServerLevel level, int chunkX, int chunkZ) {
        return level.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
    }

    static Vec3 crosshair(ServerLevel level, Entity viewpoint) {
        Vec3 start = viewpoint.getEyePosition();
        Vec3 step = viewpoint.getViewVector(1);
        Vec3 end = start;
        for (int distance = 1; distance <= CROSSHAIR_RANGE; distance++) {
            Vec3 next = start.add(step.scale(distance));
            BlockPos block = BlockPos.containing(next);
            if (!level.isInWorldBounds(block) || !level.hasChunkAt(block)) {
                break;
            }
            end = next;
        }
        var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, viewpoint));
        if (hit.getType() == HitResult.Type.MISS) {
            return end;
        }
        if (hit.getDirection() == Direction.UP) {
            return hit.getLocation();
        }
        return Vec3.atBottomCenterOf(hit.getBlockPos().relative(hit.getDirection()));
    }
}
