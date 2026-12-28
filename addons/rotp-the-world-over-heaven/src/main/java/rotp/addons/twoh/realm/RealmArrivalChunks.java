package rotp.addons.twoh.realm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.realm.mixin.PlayerDigAccess;

public final class RealmArrivalChunks implements AutoCloseable {
    private static final int SEND_RADIUS = 1;
    // A distance of two makes the immediate neighbors block-ticking and thus sendable by ChunkMap.
    private static final int TICKET_DISTANCE = SEND_RADIUS + 1;
    private static final int TICKET_LIFETIME = 200;
    private static final TicketType<UUID> TICKET = TicketType.create(
            "rotp_twoh_realm_arrival", UUID::compareTo, TICKET_LIFETIME);

    private final ServerLevel level;
    private final ChunkPos center;
    private final UUID ticket = UUID.randomUUID();
    private final int expiresAt;
    private boolean closed;
    private ChunkSender sender;
    private ChunkSender.Arrival arrival;

    private RealmArrivalChunks(ServerLevel level, ChunkPos center) {
        this.level = level;
        this.center = center;
        this.expiresAt = level.getServer().getTickCount() + TICKET_LIFETIME;
        level.getChunkSource().addRegionTicket(TICKET, center, TICKET_DISTANCE, ticket);
    }

    static RealmArrivalChunks hold(ServerLevel level, Vec3 destination) {
        return new RealmArrivalChunks(level, center(destination));
    }

    static boolean ready(ServerLevel level, Vec3 destination) {
        return ready(level, center(destination));
    }

    /**
     * Goes the game's way into another level with a player who stands on nothing and digs no more. The game would keep the
     * blocks he stood on and dug at, and load their places in the new level. Server side.
     *
     * @return what the way returns. When that leaves him in his level, he stands and digs as before
     */
    public static <T> T offHisBlock(ServerPlayer player, Supplier<T> way) {
        var level = player.level();
        var block = player.mainSupportingBlockPos;
        player.mainSupportingBlockPos = Optional.empty();
        try {
            return way.get();
        } finally {
            if (player.level() == level) player.mainSupportingBlockPos = block;
            else {
                var dig = (PlayerDigAccess) player.gameMode;
                level.destroyBlockProgress(player.getId(), dig.twoh$digPos(), -1);
                dig.twoh$setDigging(false);
                dig.twoh$setDiggingOn(false);
            }
        }
    }

    /** Completed FULL chunks are enough to move. Native chunk sending can become ready later. */
    static boolean loaded(ServerLevel level, Vec3 destination, Entity entity) {
        ChunkPos center = center(destination);
        int radius = entity instanceof ServerPlayer ? SEND_RADIUS : 0;
        ChunkMap chunks = level.getChunkSource().chunkMap;
        for (int x = center.x - radius; x <= center.x + radius; x++) {
            for (int z = center.z - radius; z <= center.z + radius; z++) {
                if (fullChunk(chunks, x, z) == null) return false;
            }
        }
        return true;
    }

    static LevelChunk fullChunk(ServerLevel level, BlockPos pos) {
        return fullChunk(level.getChunkSource().chunkMap, pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static LevelChunk fullChunk(ChunkMap chunks, int x, int z) {
        ChunkHolder holder = chunks.getVisibleChunkIfPresent(ChunkPos.asLong(x, z));
        return holder != null && holder.getChunkIfPresent(ChunkStatus.FULL) instanceof LevelChunk chunk ? chunk : null;
    }

    boolean covers(ServerLevel level, Vec3 position) {
        return this.level == level && center.equals(center(position));
    }

    boolean expired() {
        return level.getServer().getTickCount() - expiresAt >= 0;
    }

    boolean ready() {
        return !closed && !expired() && ready(level, center);
    }

    void observe(ServerPlayer player) {
        // Bind before Respawn, including chunks sent inside a destination-tracking callback.
        sender = (ChunkSender) player.connection.chunkSender;
        arrival = new ChunkSender.Arrival(player, player.connection, level, nearChunks());
        sender.twoh$prioritizeArrival(arrival);
    }

    boolean complete() {
        return arrival != null && arrival.complete();
    }

    int lastProgressAt() {
        return arrival.lastProgressAt();
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (sender != null) {
            sender.twoh$cancelArrival(arrival);
            sender = null;
            arrival = null;
        }
        level.getChunkSource().removeRegionTicket(TICKET, center, TICKET_DISTANCE, ticket);
    }

    private static boolean ready(ServerLevel level, ChunkPos center) {
        ChunkMap chunks = level.getChunkSource().chunkMap;
        for (int x = center.x - SEND_RADIUS; x <= center.x + SEND_RADIUS; x++) {
            for (int z = center.z - SEND_RADIUS; z <= center.z + SEND_RADIUS; z++) {
                if (chunks.getChunkToSend(ChunkPos.asLong(x, z)) == null) return false;
            }
        }
        return true;
    }

    private static ChunkPos center(Vec3 destination) {
        return new ChunkPos(BlockPos.containing(destination));
    }

    private List<ChunkPos> nearChunks() {
        List<ChunkPos> chunks = new ArrayList<>(9);
        for (int x = center.x - SEND_RADIUS; x <= center.x + SEND_RADIUS; x++) {
            for (int z = center.z - SEND_RADIUS; z <= center.z + SEND_RADIUS; z++) {
                chunks.add(new ChunkPos(x, z));
            }
        }
        chunks.sort(Comparator.comparingInt(center::distanceSquared));
        return chunks;
    }

    public interface ChunkSender {
        void twoh$prioritizeArrival(Arrival arrival);

        void twoh$cancelArrival(Arrival arrival);

        void twoh$observeNativeChunk(ServerPlayer player, ServerLevel level, ChunkPos pos);

        final class Arrival {
            private final ServerPlayer player;
            private final ServerGamePacketListenerImpl connection;
            private final ServerLevel level;
            private final List<ChunkPos> ring;
            private final Set<ChunkPos> sent = new HashSet<>();
            private final Set<ChunkPos> batch = new HashSet<>();
            private int lastProgressAt;

            private Arrival(ServerPlayer player, ServerGamePacketListenerImpl connection, ServerLevel level, List<ChunkPos> ring) {
                this.player = player;
                this.connection = connection;
                this.level = level;
                this.ring = List.copyOf(ring);
                this.lastProgressAt = level.getServer().getTickCount();
            }

            public boolean inDestination(ServerPlayer current, ServerLevel currentLevel) {
                return current == player && currentLevel == level && player.serverLevel() == level
                        && player.connection == connection && connection.isAcceptingMessages() && player.isAlive();
            }

            public boolean inView() {
                return ring.stream().allMatch(player.getChunkTrackingView()::contains);
            }

            public List<ChunkPos> remaining() {
                return ring.stream().filter(pos -> !sent.contains(pos)).toList();
            }

            public void observe(ChunkPos pos) {
                if (ring.contains(pos)) batch.add(pos);
            }

            public void confirmBatch() {
                if (sent.addAll(batch)) lastProgressAt = level.getServer().getTickCount();
                batch.clear();
            }

            public void forget(ChunkPos pos) {
                batch.remove(pos);
                sent.remove(pos);
            }

            boolean complete() {
                return inDestination(player, level) && inView() && sent.size() == ring.size();
            }

            int lastProgressAt() {
                return lastProgressAt;
            }
        }
    }
}
