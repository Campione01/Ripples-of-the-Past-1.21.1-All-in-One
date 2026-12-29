package rotp.addons.twoh;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.core.api.world.FinishedChunks;

public final class TwohRaycast {
    public static final int POSITION_RANGE = 128;

    private TwohRaycast() {}

    /** View of the blocks that can be sampled without loading or generating a chunk. */
    public static BlockGetter loadedBlocks(Level level) {
        return new LoadedBlocks(level);
    }

    /** Finds the nearest actual intersection, including zero-distance hits when the origin is inside a box. */
    public static @Nullable EntityHitResult clipEntities(Level level, Entity viewer, Vec3 from, Vec3 to,
            Predicate<Entity> filter, double inflation) {
        AABB search = new AABB(from, to).inflate(Math.max(1.0, inflation));
        return clipEntities(level.getEntities(viewer, search, filter), from, to, inflation);
    }

    static @Nullable EntityHitResult clipEntities(Iterable<Entity> candidates, Vec3 from, Vec3 to, double inflation) {
        Entity closest = null;
        Vec3 closestPoint = null;
        double closestDistance = Double.POSITIVE_INFINITY;
        for (Entity entity : candidates) {
            AABB bounds = entity.getBoundingBox().inflate(inflation);
            Vec3 point = bounds.contains(from) ? from : bounds.clip(from, to).orElse(null);
            if (point == null) {
                continue;
            }
            double distance = from.distanceToSqr(point);
            if (distance < closestDistance
                    || distance == closestDistance && closest != null && entity.getId() < closest.getId()) {
                closest = entity;
                closestPoint = point;
                closestDistance = distance;
            }
        }
        return closest == null ? null : new EntityHitResult(closest, closestPoint);
    }

    private record LoadedBlocks(Level level) implements BlockGetter {
        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return FinishedChunks.isReady(level, pos) ? level.getBlockEntity(pos) : null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return FinishedChunks.isReady(level, pos) ? level.getBlockState(pos) : Blocks.AIR.defaultBlockState();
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
