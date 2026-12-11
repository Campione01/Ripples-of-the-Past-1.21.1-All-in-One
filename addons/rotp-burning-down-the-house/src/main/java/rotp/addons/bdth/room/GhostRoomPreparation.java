package rotp.addons.bdth.room;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import rotp.addons.bdth.room.GhostRoomWorldData.Room;
import rotp.core.api.stand.StandNullificationEvent;

public final class GhostRoomPreparation {
    private static final int TIMEOUT_TICKS = 100;
    private static final int TICKET_DISTANCE = 0;
    private static final TicketType<UUID> TICKET = TicketType.create("bdth_room_preparation", UUID::compareTo);
    private static final Map<UUID, Pending> PENDING = new LinkedHashMap<>();

    private GhostRoomPreparation() {}

    static boolean isPending(LivingEntity actor) {
        return PENDING.containsKey(actor.getUUID());
    }

    static boolean submit(LivingEntity actor, ServerLevel source, ServerLevel destination, Room room,
            @Nullable UUID roomOwner, BooleanSupplier valid, BooleanSupplier complete, Runnable canceled) {
        if (isPending(actor)) {
            return false;
        }
        BlockPos origin = room.getOrigin();
        List<ChunkPos> chunks = room.isBuilt()
                ? List.of(new ChunkPos(BlockPos.containing(GhostRoomBuilder.getEntryPos(origin))))
                : floorChunks(origin);
        if (ready(destination, chunks)) {
            return complete.getAsBoolean();
        }
        var pending = new Pending(actor, source, destination, UUID.randomUUID(), chunks, roomOwner,
                source.getServer().getTickCount(), valid, complete, canceled);
        for (ChunkPos chunk : chunks) {
            destination.getChunkSource().addRegionTicket(TICKET, chunk, TICKET_DISTANCE, pending.ticket());
        }
        PENDING.put(actor.getUUID(), pending);
        return true;
    }

    public static void tick(MinecraftServer server) {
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
        PENDING.values().removeIf(pending -> {
            if (pending.source().getServer() != server) {
                return false;
            }
            release(pending);
            return true;
        });
    }

    private static void finish(Pending pending, boolean complete) {
        if (!PENDING.remove(pending.actor().getUUID(), pending)) {
            return;
        }
        try {
            if (complete) {
                pending.complete().getAsBoolean();
            }
            else {
                pending.canceled().run();
            }
        }
        finally {
            release(pending);
        }
    }

    private static void release(Pending pending) {
        for (ChunkPos chunk : pending.chunks()) {
            pending.destination().getChunkSource().removeRegionTicket(TICKET, chunk, TICKET_DISTANCE, pending.ticket());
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

    private record Pending(LivingEntity actor, ServerLevel source, ServerLevel destination, UUID ticket,
            List<ChunkPos> chunks, @Nullable UUID roomOwner, int startedAt,
            BooleanSupplier valid, BooleanSupplier complete, Runnable canceled) {}
}
