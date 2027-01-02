package rotp.addons.mandom.state;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import rotp.core.api.history.BlockRestore;

/**
 * What one rewind does, settled before its first write ({@link MandomRewindStage}).
 *
 * @param targetTick the level's game time it goes back to
 * @param dayTime    the level's day time then
 * @param blocks     the blocks that go back, with everything in them
 * @param places     their positions
 * @param rim        other places near them that changed since and stay as they are
 * @param entities   by their UUID's text; none for one that is as it was
 * @param excluded   entities the rewind leaves as they are
 * @param retained   holders, a block's position or an entity's UUID, that keep what they hold now
 * @param turnedBack by the id they have now or had last, the one under which those who turned since come back
 */
record MandomRewindPlan(
        long targetTick,
        long dayTime,
        BlockRestore blocks,
        List<BlockPos> places,
        Set<BlockPos> rim,
        List<Mutation> entities,
        Set<UUID> excluded,
        Set<Object> retained,
        Map<UUID, UUID> turnedBack) {
    enum Operation {
        RESTORE,
        REMOVE,
        RECREATE
    }

    /**
     * @param live    the entity as an object; null for one that is gone
     * @param present the entity as it was right before the rewind; null for one that is gone
     * @param target  what it becomes; null for one that goes
     */
    record Mutation(Operation operation, UUID uuid, @Nullable Entity live, @Nullable MandomEntitySnapshot present,
            @Nullable MandomEntitySnapshot target) {
        static Mutation restore(Entity live, MandomEntitySnapshot present, MandomEntitySnapshot target) {
            return new Mutation(Operation.RESTORE, live.getUUID(), live, present, target);
        }

        static Mutation remove(Entity live, MandomEntitySnapshot present) {
            return new Mutation(Operation.REMOVE, live.getUUID(), live, present, null);
        }

        static Mutation recreate(MandomEntitySnapshot target) {
            return new Mutation(Operation.RECREATE, target.uuid(), null, null, target);
        }
    }
}
