package rotp.addons.ger.state;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.time.event.TimeEraseStartEvent;
import rotp.core.subsystems.timestop.TimeStopState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * What somebody near has just begun as a mark comes by itself. It counts as begun after that mark, although a stop or an erase
 * runs already when the core takes its sample, at the end of the same tick. A rewind comes only after that sample, and has
 * neither of the two others.
 *
 * @param from   the chunk of whoever begins it
 * @param stop   null if it is no stop of time
 * @param eraser null if it is no erase and no step through erased time
 */
record GerRtzBeginning(
        ChunkPos from,
        @Nullable TimeStopState.Instance stop,
        @Nullable Eraser eraser) {
    /** So near to it a holder without a mark gets one. Which stops and erases a zero ends is GerReach's. */
    static final int REACH_CHUNKS = 8;

    /** @param stood where they stood before it: by the end of the tick a step has put them elsewhere */
    record Eraser(UUID id, Vec3 stood) {}

    static GerRtzBeginning of(ServerLevel level, TimeStopState.Instance stop) {
        Entity stopper = stop.userId() >= 0 ? level.getEntity(stop.userId()) : null;
        return new GerRtzBeginning(stopper != null ? stopper.chunkPosition() : stop.centerPos(), stop, null);
    }

    static GerRtzBeginning of(TimeEraseStartEvent erase) {
        return new GerRtzBeginning(
                erase.getEraser().chunkPosition(), null, new Eraser(erase.getEraser().getUUID(), erase.getPosition()));
    }

    /** @param origin where the rewind begins */
    static GerRtzBeginning ofRewind(Vec3 origin) {
        return new GerRtzBeginning(new ChunkPos(BlockPos.containing(origin)), null, null);
    }

    boolean isNear(Entity holder) {
        return from.getChessboardDistance(holder.chunkPosition()) <= REACH_CHUNKS;
    }
}
