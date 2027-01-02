package rotp.addons.twoh.overwrite;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwritePosition.SavedPoint;
import rotp.addons.twoh.overwrite.OverwritePosition.Status;

/** The ticket belongs to the released write, never to a price shown on the page. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
final class RecallGround {
    private static final int WAIT_TICKS = 100;
    private static final TicketType<UUID> TICKET = TicketType.create("rotp_twoh_recall", UUID::compareTo);
    private static final Map<Request, RecallGround> WAITING = new LinkedHashMap<>();

    private record Request(ServerPlayer author, LivingEntity target, SavedPoint point) {}

    private final Request request;
    private final ServerLevel level;
    private final int started;
    private final UUID ticket = UUID.randomUUID();
    private final List<ChunkPos> chunks;
    private final Consumer<Status> resume;

    static boolean await(ServerPlayer author, LivingEntity target, ServerLevel level, SavedPoint point, Consumer<Status> resume) {
        var request = new Request(author, target, point);
        if (WAITING.containsKey(request)) return true;
        if (PositionLanding.chunksReady(level, PositionLanding.bounds(target).move(point.position()))) return false;
        WAITING.put(request, new RecallGround(request, level, resume));
        return true;
    }

    private RecallGround(Request request, ServerLevel level, Consumer<Status> resume) {
        this.request = request;
        this.level = level;
        this.resume = resume;
        this.started = level.getServer().getTickCount();
        // The collision query also samples blocks protruding from a neighbouring chunk.
        var box = PositionLanding.bounds(request.target).move(request.point.position()).inflate(1, 0, 1);
        this.chunks = ChunkPos.rangeClosed(new ChunkPos(BlockPos.containing(box.minX, box.minY, box.minZ)),
                new ChunkPos(BlockPos.containing(box.maxX, box.maxY, box.maxZ))).toList();
        for (var chunk : chunks) level.getChunkSource().addRegionTicket(TICKET, chunk, 0, ticket);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (WAITING.isEmpty()) return;
        for (var job : List.copyOf(WAITING.values())) {
            if (job.level.getServer() != event.getServer()) continue;
            var request = job.request;
            if (!request.author.isAlive() || !request.target.isAlive() || request.author.level() != request.target.level()) {
                job.finish(Status.WRONG_TARGET);
            } else if (!request.point.equals(OverwritePosition.savedPoint(request.author, request.point.slot()))) {
                job.finish(Status.POSITION_RETURN_POINT_UNAVAILABLE);
            } else if (PositionLanding.chunksReady(job.level, PositionLanding.bounds(request.target).move(request.point.position()))
                    && job.chunks.stream().allMatch(chunk -> job.level.areEntitiesLoaded(chunk.toLong()))) {
                job.finish(Status.OK);
            } else if (event.getServer().getTickCount() - job.started >= WAIT_TICKS) {
                job.finish(Status.POSITION_RETURN_POINT_UNAVAILABLE);
            }
        }
    }

    private void finish(Status status) {
        if (!WAITING.remove(request, this)) return;
        try {
            resume.accept(status);
        } finally {
            close();
        }
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel) || !(event.getEntity() instanceof LivingEntity) || WAITING.isEmpty()) return;
        for (var job : List.copyOf(WAITING.values())) {
            if (event.getEntity() == job.request.author) job.close();
            else if (event.getEntity() == job.request.target) job.finish(Status.WRONG_TARGET);
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        for (var job : List.copyOf(WAITING.values())) {
            if (job.level.getServer() == event.getServer()) job.close();
        }
    }

    private void close() {
        WAITING.remove(request, this);
        for (var chunk : chunks) level.getChunkSource().removeRegionTicket(TICKET, chunk, 0, ticket);
    }
}
