package rotp.addons.ger.state;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.ger.GoldExperienceRequiemAddon;

/**
 * How near a stopper or an eraser must be for Requiem to act on his stop or erase: the owner's four chunks. It is the one
 * measure of every such answer (the invasion of an erase, the end of a stop or an erase by Return to Zero), taken between
 * chunk coordinates in the same dimension, so that two entities whose chunks are four apart are within it and five apart
 * are not.
 */
public final class GerReach {
    public static final int CHUNKS = 4;

    private GerReach() {}

    /** A place as the reach counts it: a dimension and a chunk. */
    public record Point(ResourceKey<Level> dimension, ChunkPos chunk) {
        public static Point of(Entity entity) {
            return new Point(entity.level().dimension(), entity.chunkPosition());
        }

        public static Point of(ResourceKey<Level> dimension, Vec3 position) {
            return new Point(dimension, new ChunkPos(BlockPos.containing(position)));
        }

        public boolean within(Point other) {
            return GerReach.within(dimension, chunk, other.dimension, other.chunk);
        }
    }

    public static boolean within(ResourceKey<Level> dimension, ChunkPos chunk,
            ResourceKey<Level> otherDimension, ChunkPos otherChunk) {
        return dimension.equals(otherDimension)
                && Math.abs((long) chunk.x - otherChunk.x) <= CHUNKS
                && Math.abs((long) chunk.z - otherChunk.z) <= CHUNKS;
    }

    public static boolean within(Entity entity, Entity other) {
        return Point.of(entity).within(Point.of(other));
    }

    /** Where Requiem is for these answers: his Stand while it is out beside him in the level, else the holder himself. */
    public static Entity reference(LivingEntity holder) {
        Entity stand = GoldExperienceRequiemAddon.activeStand(holder);
        return stand != null && stand.level() == holder.level() ? stand : holder;
    }
}
