package rotp.addons.ger.state;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.HistorySession;
import rotp.core.api.history.WholeWorldSession;

import rotp.addons.ger.network.GerRtzPayloads;
import rotp.addons.ger.state.GerRtzTimeStopPolicy.InstanceKey;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One Return to Zero that runs: the core's session over its chunks, and what of its time that session cannot tell. */
final class GerRtzMark {
    record PoseFrame(
            long tick, Vec3 position) {}

    /**
     * One creature that became another since.
     *
     * @param first      what it was before all of its changes
     * @param wasHostile whether that stood against the user as it changed
     */
    record Conversion(UUID first, boolean wasHostile) {}

    private final WholeWorldSession session;
    private final UUID owner;
    final CompoundTag ownerThen;
    private final ResourceKey<Level> dimension;
    private final long tick;
    private final long endsAt;
    private final long dayTime;
    private final BlockPos center;
    private final ChunkPos centerChunk;
    private final int chunkRadius;
    private final Set<InstanceKey> timeStopInstances;
    private final Set<UUID> there = new HashSet<>();
    private final Map<UUID, Deque<PoseFrame>>
            poseFrames = new HashMap<>();
    /** Died as the user's enemies. One that lives again since is judged as the living one it is. */
    private final Set<UUID> hostileDead = new HashSet<>();
    private final Set<UUID> friendlyDead = new HashSet<>();
    final Set<UUID> playerDrops = new HashSet<>();
    /** Creatures as they went out of memory with their chunk, and whether they were hostile then. */
    private final Map<UUID, Boolean> hostileAsTheyLeft = new HashMap<>();
    /** By what came of it. */
    private final Map<UUID, Conversion> conversions = new HashMap<>();
    private boolean opened;
    /** How long the user has held the key that ends it without a trace; -1 while they do not. */
    private int cancelHeldTicks = -1;

    GerRtzMark(
            WholeWorldSession session,
            ServerLevel level,
            ServerPlayer owner,
            int chunkRadius,
            int durationTicks,
            Set<InstanceKey> timeStopInstances) {
        this.session = session;
        this.owner = owner.getUUID();
        ownerThen = GerRtzReturnForm.noteOwner(owner);
        dimension = level.dimension();
        tick = level.getGameTime();
        endsAt = tick + durationTicks;
        dayTime = level.getDayTime();
        center = owner.blockPosition();
        centerChunk = owner.chunkPosition();
        this.chunkRadius = chunkRadius;
        this.timeStopInstances =
                Set.copyOf(timeStopInstances);
        for (Entity entity : level.getAllEntities()) {
            if (contains(entity.blockPosition())) {
                there.add(entity.getUUID());
            }
        }
        capturePoseFrame(level, tick);
    }

    boolean contains(BlockPos position) {
        return centerChunk.getChessboardDistance(new ChunkPos(position)) <= chunkRadius;
    }

    /** The chunks contains() takes, the level's full height. */
    AABB region(Level level) {
        return new AABB(
                (centerChunk.x - chunkRadius) * 16.0D,
                level.getMinBuildHeight(),
                (centerChunk.z - chunkRadius) * 16.0D,
                (centerChunk.x + chunkRadius + 1) * 16.0D,
                level.getMaxBuildHeight(),
                (centerChunk.z + chunkRadius + 1) * 16.0D);
    }

    /** The game time a zero goes back to: the core's own, which can be a tick later than the press. */
    long rewindPoint() {
        long taken = session.markGameTime();
        return taken >= 0L ? taken : tick;
    }

    // ---- what happened since

    void died(UUID uuid, boolean hostile) {
        if (!hostile) {
            friendlyDead.add(uuid);
            hostileDead.remove(uuid);
            return;
        }
        friendlyDead.remove(uuid);
        hostileDead.add(uuid);
        Conversion conversion = conversions.get(uuid);
        if (conversion != null && conversion.wasHostile()) {
            hostileDead.add(conversion.first());
        }
    }

    boolean diedHostile(UUID uuid) {
        return hostileDead.contains(uuid);
    }

    boolean diedFriendly(UUID uuid) {
        return friendlyDead.contains(uuid);
    }

    void wentOutOfMemory(UUID uuid, boolean hostile) {
        hostileAsTheyLeft.put(uuid, hostile);
    }

    /** Null for a thing, and for a creature nobody saw leave. */
    @Nullable
    Boolean hostileAsItLeft(UUID uuid) {
        return hostileAsTheyLeft.get(uuid);
    }

    void converted(UUID before, UUID after, boolean wasHostile) {
        Conversion earlier = conversions.remove(before);
        conversions.put(after, earlier != null ? earlier : new Conversion(before, wasHostile));
    }

    Map<UUID, Conversion> conversions() {
        return conversions;
    }

    void capturePoseFrame(
            ServerLevel level, long now) {
        List<Entity> candidates = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (contains(entity.blockPosition())
                    && !entity.getUUID().equals(owner)
                    && there.contains(entity.getUUID())) {
                candidates.add(entity);
            }
        }
        candidates.sort(Comparator.comparing(
                entity -> entity.getUUID().toString()));
        int limit = Math.min(
                candidates.size(),
                GerRtzPayloads.MAX_TRAIL_ENTITIES);
        for (Entity entity : candidates.subList(0, limit)) {
            Deque<PoseFrame> frames =
                    poseFrames.computeIfAbsent(
                            entity.getUUID(),
                            ignored -> new ArrayDeque<>());
            frames.addLast(new PoseFrame(
                    now, entity.position()));
            while (frames.size() > GerRtzRewindService.MAX_ENTITY_FRAMES) {
                frames.removeFirst();
            }
        }
    }

    // ---- the key that ends it without a trace

    void holdToCancel() {
        cancelHeldTicks = 0;
    }

    /** @return whether it was held until now */
    boolean letGo() {
        boolean held = cancelHeldTicks >= 0;
        cancelHeldTicks = -1;
        return held;
    }

    /** One tick more of the hold, if there is one. */
    boolean heldFor(int ticks) {
        return cancelHeldTicks >= 0 && ++cancelHeldTicks >= ticks;
    }

    // ---- the core's session

    WholeWorldSession session() {
        return session;
    }

    /** Whether the core has taken its sample: before, there was nothing to go back to yet. */
    boolean opened() {
        opened |= session.state() == HistorySession.State.OPEN;
        return opened;
    }

    UUID owner() {
        return owner;
    }

    /** Null once they are gone. A body that the player list does not hold is one all the same. */
    @Nullable
    ServerPlayer ownerIn(ServerLevel level) {
        ServerPlayer listed = level.getServer().getPlayerList().getPlayer(owner);
        return listed != null ? listed
                : level.getEntity(owner) instanceof ServerPlayer present ? present : null;
    }

    ResourceKey<Level> dimension() {
        return dimension;
    }

    /** The level's game time of the first use. */
    long tick() {
        return tick;
    }

    /** The level's game time at which it goes out by itself. */
    long endsAt() {
        return endsAt;
    }

    long dayTime() {
        return dayTime;
    }

    BlockPos center() {
        return center;
    }

    ChunkPos centerChunk() {
        return centerChunk;
    }

    int centerChunkX() {
        return centerChunk.x;
    }

    int centerChunkZ() {
        return centerChunk.z;
    }

    int chunkRadius() {
        return chunkRadius;
    }

    Set<InstanceKey> timeStopInstances() {
        return timeStopInstances;
    }

    Map<UUID, Deque<PoseFrame>> poseFrames() {
        return poseFrames;
    }
}
