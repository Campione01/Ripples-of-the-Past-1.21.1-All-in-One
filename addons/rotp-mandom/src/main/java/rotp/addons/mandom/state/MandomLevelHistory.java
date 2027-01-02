package rotp.addons.mandom.state;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.CopyWay;
import rotp.core.api.history.WorldCopies;
import rotp.core.subsystems.history.image.StandProofHistory;

/**
 * What one level was during the last six seconds: a sample of its entities at the end of every tick, what each changed
 * block held before, and what went from one holder to another. Server thread, but for block changes. Samples of other mods'
 * entities and blocks hold on to them and so to the level: this closes before the level does.
 */
final class MandomLevelHistory {
    static final int CHECKPOINT_TICKS = 20;
    static final int CAPTURE_RADIUS = MandomRollbackGate.RANGE_BLOCKS + MandomRollbackGate.REWIND_TICKS;
    /** One of the game's own that keeps still is taken whole this often, for what neither clients nor its slots show. */
    private static final int WHOLE_LOOK_TICKS = 100;

    /** @param id null while a used or cancelled window fills again */
    record RewindWindow(@Nullable UUID id, long firstSnapshotTick) {}

    record WorldSnapshot(long tick, long dayTime) {}

    private final ResourceKey<Level> dimension;
    final Map<UUID, RewindWindow> windows = new HashMap<>();
    final MandomBlockHistory blocks = new MandomBlockHistory();
    final MandomTransferHistory transfers = new MandomTransferHistory();
    final MandomTurns turns = new MandomTurns();
    private final Map<UUID, MandomEntityTimeline> entities = new HashMap<>();
    private final Deque<WorldSnapshot> worlds = new ArrayDeque<>();
    private final MandomBlockIndex blockIndex = new MandomBlockIndex();
    private final Set<UUID> dirtyEntities = new HashSet<>();
    /** Joined since the last sample. Whoever is there without that came into view from an unloaded chunk. */
    private final Set<UUID> joined = new HashSet<>();
    /** Could not be sampled at some time, so a missing sample does not say that they are new. */
    private final Set<UUID> untaken = new HashSet<>();
    private volatile long lastSampleTick = Long.MIN_VALUE;
    private int pendingPresses;
    private long deferredSample = Long.MIN_VALUE;
    private volatile boolean closed;

    MandomLevelHistory(ResourceKey<Level> dimension) {
        this.dimension = dimension;
    }

    boolean closed() {
        return closed;
    }

    long lastSampleTick() {
        return lastSampleTick;
    }

    /**
     * The tick that a change belongs to. A tick is sampled at its end, but what players send is carried out after that and
     * before the game's time goes on: a rewind to that very tick undoes it.
     */
    long stamp(long now) {
        return now > lastSampleTick ? now : lastSampleTick + 1L;
    }

    // ---- what is reported

    void link(Object from, Object to, long tick) {
        transfers.link(tick, from, to);
        changed(from);
        changed(to);
    }

    private void changed(Object holder) {
        if (holder instanceof BlockEntity block) blockIndex.dirty(block.getBlockPos());
        else if (holder instanceof BlockPos pos) blockIndex.dirty(pos);
        else if (holder instanceof Entity entity) dirtyEntities.add(entity.getUUID());
        else if (holder instanceof UUID id) dirtyEntities.add(id);
    }

    void blockEntityChanged(BlockPos pos) {
        blockIndex.dirty(pos);
    }

    void chunkLoaded(LevelChunk chunk, boolean loaded) {
        blockIndex.chunkLoaded(chunk, loaded);
    }

    /** A block that may have changed on a thread of another mod; everything else is said on the server's. */
    void blockChanged(BlockCopy before, long tick) {
        blocks.record(before, tick);
    }

    void blockEntityReplaced(BlockCopy before, long tick) {
        blockIndex.dirty(before.pos());
        if (!before.knowsContents()) {
            transfers.unreadable(tick, before.pos());
        }
    }

    void entityChanged(UUID uuid) {
        dirtyEntities.add(uuid);
    }

    void entityJoined(UUID uuid) {
        joined.add(uuid);
    }

    /** From a file or another dimension: it is not new, and where it was before nobody here knows. */
    void entityArrived(UUID uuid, long tick) {
        joined.add(uuid);
        transfers.departed(tick, uuid);
    }

    /** @param destroyed false if it goes on elsewhere: in a file, in an unloaded chunk, in another dimension */
    void entityLeft(UUID uuid, boolean destroyed, long tick) {
        windows.remove(uuid);
        dirtyEntities.remove(uuid);
        joined.remove(uuid);
        untaken.remove(uuid);
        transfers.removed(uuid);
        if (destroyed) {
            markDestroyed(uuid, tick);
            turns.ended(uuid);
        }
        else {
            transfers.departed(tick, uuid);
            entities.remove(uuid);
        }
    }

    private void markDestroyed(UUID uuid, long tick) {
        MandomEntityTimeline timeline = entities.get(uuid);
        if (timeline != null) {
            timeline.markDestroyed(tick);
        }
    }

    // ---- looking at the level

    void queued() {
        pendingPresses++;
    }

    void endTick(ServerLevel level, long tick) {
        if (pendingPresses > 0) {
            deferredSample = tick;
            return;
        }
        prune(tick);
        capture(level, tick);
    }

    void answered(ServerLevel level) {
        if (--pendingPresses == 0 && deferredSample != Long.MIN_VALUE && !closed) {
            long tick = deferredSample;
            deferredSample = Long.MIN_VALUE;
            endTick(level, tick);
        }
    }

    /** Samples the level at the end of a tick. While the game's time stands still nothing is added. */
    void capture(ServerLevel level, long tick) {
        if (!level.dimension().equals(dimension)) {
            throw new IllegalStateException("Mandom level history dimension drift");
        }
        if (tick <= lastSampleTick) {
            return;
        }
        boolean first = lastSampleTick == Long.MIN_VALUE;
        lastSampleTick = tick;
        worlds.addLast(new WorldSnapshot(tick, level.getDayTime()));
        Observed seen = lookAround(level, null);
        windows.keySet().retainAll(seen.users);
        for (UUID id : seen.users) {
            windows.compute(id, (key, previous) -> previous != null && previous.id() != null ? previous
                    : new RewindWindow(UUID.randomUUID(), previous != null ? previous.firstSnapshotTick() : tick));
        }
        for (Entity entity : seen.tracked) {
            UUID uuid = entity.getUUID();
            MandomEntitySnapshot now = look(entity, tick, nearby(entity.position(), seen.centers), false);
            if (now == null) {
                untaken.add(uuid);
                continue;
            }
            MandomEntityTimeline timeline = entities.get(uuid);
            if (timeline == null) {
                if (!first && !joined.contains(uuid)) {
                    transfers.departed(tick, uuid);
                }
                timeline = new MandomEntityTimeline(uuid);
                entities.put(uuid, timeline);
            }
            if (now == timeline.last()) {
                continue;
            }
            boolean user = seen.users.contains(uuid);
            timeline.add(now, user ? MandomRewindService.ownTimeRate((LivingEntity) entity) : 1.0D, user);
            settle(entity, now, tick);
        }
        dirtyEntities.clear();
        joined.clear();
        flushBlocks(level, tick, false, seen.centers);
    }

    /**
     * Settles, right before a cast, what went from one holder to another since the last sample.
     *
     * @return every tracked entity near enough for a rewind from there as it is now, but for those that cannot be sampled
     */
    Map<UUID, MandomEntitySnapshot> observeCurrent(ServerLevel level, Vec3 origin) {
        long tick = stamp(level.getGameTime());
        Observed seen = lookAround(level, origin);
        Map<UUID, MandomEntitySnapshot> present = new HashMap<>();
        for (Entity entity : seen.tracked) {
            boolean near = nearby(entity.position(), seen.centers);
            MandomEntitySnapshot now = look(entity, tick, near, true);
            if (now == null) {
                untaken.add(entity.getUUID());
                continue;
            }
            if (near) {
                present.put(entity.getUUID(), now);
            }
            settle(entity, now, tick);
        }
        flushBlocks(level, tick, true, seen.centers);
        return present;
    }

    private record Observed(List<Entity> tracked, Set<UUID> users, List<Vec3> centers) {}

    private static Observed lookAround(ServerLevel level, @Nullable Vec3 origin) {
        Observed seen = new Observed(new ArrayList<>(), new HashSet<>(), new ArrayList<>());
        if (origin != null) {
            seen.centers.add(origin);
        }
        for (Entity entity : level.getAllEntities()) {
            if (!MandomEntitySnapshot.isTracked(entity)) continue;
            seen.tracked.add(entity);
            if (entity instanceof LivingEntity living && MandomEntitySnapshot.kind(entity) != MandomEntitySnapshot.Kind.STILL
                    && living.isAlive() && MandomAddon.isMandomUser(living)) {
                seen.centers.add(entity.position());
                seen.users.add(entity.getUUID());
            }
        }
        return seen;
    }

    static boolean nearby(Vec3 position, Collection<Vec3> centers) {
        for (Vec3 center : centers) {
            if (position.distanceToSqr(center) <= CAPTURE_RADIUS * CAPTURE_RADIUS) return true;
        }
        return false;
    }

    /**
     * An entity as it is now, as cheaply as its kind allows.
     *
     * @param cast whether a rewind is about to go by it: then a near one is taken whole
     * @return the last sample itself if one that keeps still has not changed, or is not due for a look; null if it cannot be
     *         sampled
     */
    @Nullable
    private MandomEntitySnapshot look(Entity entity, long tick, boolean near, boolean cast) {
        UUID uuid = entity.getUUID();
        MandomEntityTimeline timeline = entities.get(uuid);
        MandomEntitySnapshot last = timeline == null || dirtyEntities.contains(uuid) ? null : timeline.last();
        if (MandomEntitySnapshot.kind(entity) != MandomEntitySnapshot.Kind.STILL) {
            return near ? MandomEntitySnapshot.capture(entity, tick)
                    : MandomEntitySnapshot.next(entity, tick, tick % CHECKPOINT_TICKS == 0 ? null : last);
        }
        if (last == null || near && cast) {
            return MandomEntitySnapshot.next(entity, tick, null);
        }
        if (!near && !isTurn(uuid, tick, CHECKPOINT_TICKS)) {
            return last;
        }
        int whole = MandomFarSample.isOfTheGame(entity) ? WHOLE_LOOK_TICKS : CHECKPOINT_TICKS;
        return MandomEntitySnapshot.next(entity, tick, isTurn(uuid, tick, whole) ? null : last);
    }

    // Many still things take their turns in different ticks.
    private static boolean isTurn(UUID uuid, long tick, int every) {
        return Math.floorMod(tick + uuid.hashCode(), every) == 0;
    }

    private void settle(Entity entity, MandomEntitySnapshot now, long tick) {
        if (now.kind() == MandomEntitySnapshot.Kind.ITEM && StandProofHistory.isItself(entity)) {
            transfers.protectedDrop(tick, now.uuid());
        }
        transfers.observeEntity(now);
    }

    private void flushBlocks(ServerLevel level, long tick, boolean cast, List<Vec3> centers) {
        blockIndex.flush(level, tick, cast, centers, (pos, block, reported) -> look(level, tick, pos, block, reported), pos -> {
            if (blocks.forget(pos)) {
                transfers.departed(tick, pos);
                transfers.removed(pos);
            }
        });
        transfers.finish(tick);
    }

    private boolean look(ServerLevel level, long tick, BlockPos pos, @Nullable BlockEntity block, boolean reported) {
        BlockCopy prior = blocks.seen(pos);
        BlockCopy now = block == null ? null : WorldCopies.takeBlock(level, pos, prior);
        if (now == null || now.data() == null) {
            if (prior != null) {
                blocks.record(prior, tick);
                blocks.forget(pos);
            }
            transfers.removed(pos);
            return false;
        }
        if (now != prior) {
            if (prior != null) {
                blocks.record(prior, tick);
            }
            blocks.remember(now);
            transfers.observe(now);
        }
        if (reported && !now.knowsContents()) {
            transfers.unreadable(tick, pos);
        }
        return now.way() != CopyWay.WHOLE;
    }

    // ---- what a rewind asks

    @Nullable
    WorldSnapshot worldAt(long tick) {
        for (WorldSnapshot snapshot : worlds) {
            if (snapshot.tick() == tick) return snapshot;
            if (snapshot.tick() > tick) break;
        }
        return null;
    }

    @Nullable
    MandomEntitySnapshot rewindTarget(LivingEntity user, long now, @Nullable WorldSnapshot worldTarget) {
        MandomEntityTimeline userTimeline = entities.get(user.getUUID());
        if (worldTarget == null || userTimeline == null) {
            return null;
        }
        // The user goes back 6 seconds of their own time.
        MandomEntitySnapshot target = userTimeline.atOrBeforeOwn(
                userTimeline.ownNow(now) - MandomRollbackGate.REWIND_TICKS);
        RewindWindow window = windows.get(user.getUUID());
        long firstSnapshotTick = window != null ? window.firstSnapshotTick() : Long.MIN_VALUE;
        // In a shared journal, a cancelled owner must rebuild both parts of their window.
        return target != null && target.tick() >= firstSnapshotTick && worldTarget.tick() >= firstSnapshotTick
                ? target : null;
    }

    /** The entity at the end of this tick; null if it was not there or not sampled. */
    @Nullable
    MandomEntitySnapshot entityAt(UUID uuid, long tick) {
        MandomEntityTimeline timeline = entities.get(uuid);
        return timeline == null ? null : timeline.at(tick);
    }

    /** Whether nobody can say of an entity without a sample that it was not there. */
    boolean isUntaken(UUID uuid) {
        return untaken.contains(uuid);
    }

    /** The entities that were there at the end of this tick and have ended since, as they were then. */
    List<MandomEntitySnapshot> endedSince(long tick) {
        List<MandomEntitySnapshot> ended = new ArrayList<>();
        for (MandomEntityTimeline timeline : entities.values()) {
            MandomEntitySnapshot then = timeline.destroyedAfter(tick) ? timeline.at(tick) : null;
            if (then != null) {
                ended.add(then);
            }
        }
        return ended;
    }

    /**
     * A rewind is a change like any other for whoever rewinds after it.
     *
     * @param replaced what each block that went back held at the last sample
     */
    void committed(ServerLevel level, MandomRewindPlan plan, List<BlockCopy> replaced, long tick,
            List<MandomTransferHistory.Link> inverse) {
        for (BlockCopy before : replaced) {
            blocks.record(before, tick);
            if (before.state().hasBlockEntity() || level.getBlockState(before.pos()).hasBlockEntity()) {
                blockIndex.dirty(before.pos());
            }
        }
        for (MandomRewindPlan.Mutation mutation : plan.entities()) {
            if (mutation.operation() == MandomRewindPlan.Operation.REMOVE) {
                markDestroyed(mutation.uuid(), tick);
                transfers.removed(mutation.uuid());
                turns.ended(mutation.uuid());
            }
            else {
                dirtyEntities.add(mutation.uuid());
                joined.add(mutation.uuid());
            }
        }
        plan.turnedBack().forEach((body, before) -> turns.turned(body, before, tick));
        transfers.reversed(inverse, tick);
    }

    // ---- end

    void prune(long now) {
        long cutoff = now - MandomRollbackGate.REWIND_TICKS;
        blocks.prune(cutoff);
        while (!worlds.isEmpty() && worlds.getFirst().tick() < cutoff) worlds.removeFirst();
        transfers.prune(cutoff);
        turns.prune(cutoff);
        entities.values().removeIf(timeline -> timeline.prune(now, cutoff));
    }

    void close() {
        closed = true;
        windows.clear();
        blocks.close();
        worlds.clear();
        entities.clear();
        blockIndex.clear();
        dirtyEntities.clear();
        joined.clear();
        untaken.clear();
        transfers.clear();
        turns.clear();
    }
}
