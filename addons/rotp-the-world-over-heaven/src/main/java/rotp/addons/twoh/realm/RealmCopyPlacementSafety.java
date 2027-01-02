package rotp.addons.twoh.realm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.entity.PartEntity;
import rotp.core.api.world.FinishedChunks;

final class RealmCopyPlacementSafety {
    private RealmCopyPlacementSafety() {}

    static boolean makeRoom(ServerLevel level, BlockPos destination, BlockState state, List<Entity> unindexed) {
        if (state.isAir()) return true;
        VoxelShape defaultShape = state.getCollisionShape(level, destination);
        boolean dynamic = state.getBlock().hasDynamicShape();
        if (defaultShape.isEmpty() && !dynamic) return true;

        AABB area = defaultShape.isEmpty() ? new AABB(destination) : defaultShape.bounds().move(destination);
        // Dynamic shapes can vary with the entity and extend into neighboring cells.
        if (dynamic) area = area.minmax(new AABB(destination).inflate(1));
        List<Entity> entities = level.getEntities((Entity) null, area,
                entity -> !entity.isRemoved() && !entity.isSpectator());
        if (!unindexed.isEmpty()) {
            entities = new ArrayList<>(entities);
            for (Entity entity : unindexed) {
                if (area.intersects(entity.getBoundingBox()) && !entities.contains(entity)) entities.add(entity);
            }
        }
        if (entities.isEmpty()) return true;

        List<Lift> lifts = new ArrayList<>();
        for (Entity entity : entities) {
            AABB original = entity.getBoundingBox();
            VoxelShape collision = collisionAt(level, destination, state, entity);
            if (!intersects(collision, original)) continue;
            if (!canLift(entity)) return false;

            double distance = liftDistance(collision, original);
            AABB raised = original.move(0, distance, 0);
            // Check the whole upward sweep so a low ceiling causes the copy to skip this cell.
            if (!withinLoadedWorld(level, raised) || !level.noBlockCollision(entity, original.minmax(raised))
                    || !level.getEntityCollisions(entity, raised).isEmpty()) return false;
            for (Entity other : unindexed) {
                if (other != entity && raised.intersects(other.getBoundingBox())
                        && (entity.canCollideWith(other) || other.canCollideWith(entity))) return false;
            }
            for (Lift lift : lifts) {
                if (raised.intersects(lift.bounds())
                        && (entity.canCollideWith(lift.entity()) || lift.entity().canCollideWith(entity))) return false;
            }
            lifts.add(new Lift(entity, entity.getY() + distance, raised));
        }

        for (Lift lift : lifts) {
            Entity entity = lift.entity();
            // ServerPlayer implements this native same-world path with a position packet.
            entity.teleportTo(entity.getX(), lift.y(), entity.getZ());
            AABB actual = entity.getBoundingBox();
            if (entity.isRemoved() || entity.level() != level || !withinLoadedWorld(level, actual)
                    || intersects(collisionAt(level, destination, state, entity), actual)
                    || !level.noCollision(entity, actual)) return false;
            entity.resetFallDistance();
        }
        return true;
    }

    private static VoxelShape collisionAt(ServerLevel level, BlockPos destination, BlockState state, Entity entity) {
        return state.getCollisionShape(level, destination, CollisionContext.of(entity))
                .move(destination.getX(), destination.getY(), destination.getZ());
    }

    private static boolean intersects(VoxelShape shape, AABB bounds) {
        return !shape.isEmpty() && Shapes.joinIsNotEmpty(shape, Shapes.create(bounds), BooleanOp.AND);
    }

    private static boolean canLift(Entity entity) {
        return !entity.isPassenger() && !entity.isVehicle() && !entity.isMultipartEntity()
                && !(entity instanceof PartEntity<?> || entity instanceof BlockAttachedEntity || entity instanceof Shulker)
                && !(entity instanceof LivingEntity living && living.isSleeping());
    }

    private static double liftDistance(VoxelShape collision, AABB original) {
        List<AABB> pieces = collision.toAabbs();
        pieces.sort(Comparator.comparingDouble(piece -> piece.maxY));
        double distance = 0;
        AABB bounds = original;
        for (AABB piece : pieces) {
            if (piece.intersects(bounds)) {
                distance = piece.maxY - original.minY;
                bounds = original.move(0, distance, 0);
            }
        }
        return distance;
    }

    private static boolean withinLoadedWorld(ServerLevel level, AABB bounds) {
        var border = level.getWorldBorder();
        return bounds.minY >= level.getMinBuildHeight() && bounds.maxY <= level.getMaxBuildHeight()
                && bounds.minX >= border.getMinX() && bounds.maxX <= border.getMaxX()
                && bounds.minZ >= border.getMinZ() && bounds.maxZ <= border.getMaxZ()
                && FinishedChunks.areReady(level, BlockPos.containing(bounds.minX - 1, bounds.minY, bounds.minZ - 1),
                        BlockPos.containing(bounds.maxX + 1, bounds.maxY, bounds.maxZ + 1));
    }

    private record Lift(Entity entity, double y, AABB bounds) {}
}
