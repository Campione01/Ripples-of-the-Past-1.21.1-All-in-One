package rotp.addons.bdth.room;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.room.GhostRoomWorldData.Room;
import rotp.core.api.stand.StandNullificationEvent;

public final class GhostRoomPreparation {
    private static final int TIMEOUT_TICKS = 100;
    private static final int TICKET_DISTANCE = 0;
    private static final TicketType<UUID> TICKET = TicketType.create("bdth_room_preparation", UUID::compareTo);
    private static final Map<UUID, Pending> PENDING = new LinkedHashMap<>();
    private static final List<Arrival> ARRIVALS = new ArrayList<>();

    private GhostRoomPreparation() {}

    static boolean isPending(LivingEntity actor) {
        return PENDING.containsKey(actor.getUUID());
    }

    static boolean submit(LivingEntity actor, ServerLevel source, ServerLevel destination, Room room,
            @Nullable UUID roomOwner, BooleanSupplier valid, BooleanSupplier complete, Runnable canceled) {
        BlockPos origin = room.getOrigin();
        boolean playerEntry = actor instanceof ServerPlayer;
        List<ChunkPos> chunks = room.isBuilt() && !playerEntry
                ? List.of(new ChunkPos(BlockPos.containing(GhostRoomBuilder.getEntryPos(origin))))
                : floorChunks(origin);
        return submit(actor, source, destination, chunks, roomOwner, valid, complete, canceled);
    }

    static void prepareReturn(LivingEntity actor, ServerLevel destination, Vec3 saved,
            BooleanSupplier valid, BooleanSupplier complete, Runnable canceled) {
        // The three-by-three search, the body's overhang and the collision query's outer block.
        BlockPos center = BlockPos.containing(saved);
        int reach = 2 + Math.round(actor.getBbWidth() * 0.5F);
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(center.offset(-reach, 0, -reach)),
                new ChunkPos(center.offset(reach, 0, reach))).toList();
        submit(actor, (ServerLevel) actor.level(), destination, chunks, null, valid, complete, canceled);
    }

    private static boolean submit(LivingEntity actor, ServerLevel source, ServerLevel destination, List<ChunkPos> chunks,
            @Nullable UUID roomOwner, BooleanSupplier valid, BooleanSupplier complete, Runnable canceled) {
        if (isPending(actor)) {
            return false;
        }
        boolean alreadyReady = ready(destination, chunks);
        if (alreadyReady && !(actor instanceof ServerPlayer)) {
            return complete.getAsBoolean();
        }
        var pending = new Pending(actor, source, destination, UUID.randomUUID(), chunks, roomOwner,
                source.getServer().getTickCount(), valid, complete, canceled);
        for (ChunkPos chunk : chunks) {
            destination.getChunkSource().addRegionTicket(TICKET, chunk, TICKET_DISTANCE, pending.ticket());
        }
        PENDING.put(actor.getUUID(), pending);
        return !alreadyReady || finish(pending, true);
    }

    public static void tick(MinecraftServer server) {
        releaseArrivals(server, false);
        for (Pending pending : List.copyOf(PENDING.values())) {
            if (pending.source().getServer() != server) {
                continue;
            }
            LivingEntity actor = pending.actor();
            boolean live = actor instanceof ServerPlayer player ? GhostTransitions.isLive(player) : actor.isAlive();
            if (!live || actor.level() != pending.source() || !available(pending.source()) || !available(pending.destination())
                    || server.getTickCount() - pending.startedAt() >= TIMEOUT_TICKS || !pending.valid().getAsBoolean()) {
                finish(pending, false);
            }
            else if (ready(pending.destination(), pending.chunks())) {
                finish(pending, true);
            }
        }
    }

    private static boolean available(ServerLevel level) {
        return level.getServer().getLevel(level.dimension()) == level;
    }

    static void cancelAffected(StandNullificationEvent.Others event) {
        for (Pending pending : List.copyOf(PENDING.values())) {
            if (pending.roomOwner() != null && !event.isCaster(pending.roomOwner())
                    && GhostNullification.affectsBody(event, pending.actor())) {
                finish(pending, false);
            }
        }
    }

    public static void stop(MinecraftServer server) {
        releaseArrivals(server, true);
        PENDING.values().removeIf(pending -> {
            if (pending.source().getServer() != server) {
                return false;
            }
            release(pending.destination(), pending.chunks(), pending.ticket());
            return true;
        });
    }

    private static void releaseArrivals(MinecraftServer server, boolean stopping) {
        ARRIVALS.removeIf(arrival -> {
            if (arrival.level().getServer() != server || (!stopping && arrival.needsTickets())) {
                return false;
            }
            release(arrival.level(), arrival.chunks(), arrival.ticket());
            return true;
        });
    }

    private static boolean finish(Pending pending, boolean complete) {
        if (!PENDING.remove(pending.actor().getUUID(), pending)) {
            return false;
        }
        boolean handedOff = false;
        try {
            if (complete) {
                boolean entered = pending.complete().getAsBoolean();
                if (entered && pending.actor() instanceof ServerPlayer player) {
                    ARRIVALS.add(new Arrival(player, pending.destination(), pending.chunks(), pending.ticket()));
                    handedOff = true;
                }
                return entered;
            }
            pending.canceled().run();
            return false;
        }
        finally {
            if (!handedOff) {
                release(pending.destination(), pending.chunks(), pending.ticket());
            }
        }
    }

    private static void release(ServerLevel level, List<ChunkPos> chunks, UUID ticket) {
        for (ChunkPos chunk : chunks) {
            level.getChunkSource().removeRegionTicket(TICKET, chunk, TICKET_DISTANCE, ticket);
        }
    }

    static boolean floorReady(ServerLevel level, BlockPos origin) {
        return ready(level, floorChunks(origin));
    }

    private static List<ChunkPos> floorChunks(BlockPos origin) {
        int edge = GhostRoomBuilder.SIZE_XZ - 1;
        return ChunkPos.rangeClosed(new ChunkPos(origin), new ChunkPos(origin.offset(edge, 0, edge))).toList();
    }

    private static boolean ready(ServerLevel level, List<ChunkPos> chunks) {
        for (ChunkPos chunk : chunks) {
            if (level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null || !level.areEntitiesLoaded(chunk.toLong())) {
                return false;
            }
        }
        return true;
    }

    // Player tickets arrive asynchronously. An entity-ticking ticket at the player covers
    // the whole 2x2 floor, whereas our distance-zero tickets only keep each chunk FULL.
    private record Arrival(ServerPlayer player, ServerLevel level, List<ChunkPos> chunks, UUID ticket) {
        boolean needsTickets() {
            if (!available(level) || player.level() != level || !GhostTransitions.isLive(player)
                    || !chunks.contains(player.chunkPosition())) {
                return false;
            }
            var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(player.chunkPosition().toLong());
            return holder == null || !ChunkLevel.isEntityTicking(holder.getTicketLevel());
        }
    }

    private record Pending(LivingEntity actor, ServerLevel source, ServerLevel destination, UUID ticket,
            List<ChunkPos> chunks, @Nullable UUID roomOwner, int startedAt,
            BooleanSupplier valid, BooleanSupplier complete, Runnable canceled) {}
}
