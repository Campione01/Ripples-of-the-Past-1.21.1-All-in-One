package rotp.addons.twoh.overwrite.past;

import java.util.Comparator;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.realm.RealmService;

/**
 * The world as the way back of a rewrite sees it. Server thread, for one call.
 *
 * @param needed those without whom nothing is taken back yet: they are away and come again
 * @param written those in whose past something was written over it since, so that they stay as they are
 * @param since when the rewrite was made, in the overworld's game time
 * @param now the overworld's game time
 * @param byHand whether somebody asks for it, and not the rewrite ends by itself
 */
record PastScene(MinecraftServer server, UUID author, Set<UUID> needed, Set<UUID> written, long since, long now, boolean byHand) {
    /** Loads what an undo waits for. The ledger asks again long before it runs out, or when the being is there. */
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("rotp_twoh_past", Comparator.comparingLong(ChunkPos::toLong), 300);
    /** With the chunks beside it, since blocks hear of what changes next to them. */
    private static final int TICKET_CHUNKS = 1;

    /** Null when it is dead, gone, or in a chunk that is not loaded. */
    @Nullable
    LivingEntity find(UUID being) {
        return PastBeing.find(server, being);
    }

    boolean waitsFor(UUID being) {
        return needed.contains(being) && find(being) == null;
    }

    /** The world of that place; null when nobody ever comes there again: it is gone, or the place was in an arena that has closed. */
    @Nullable
    static ServerLevel world(MinecraftServer server, ResourceKey<Level> dimension, Vec3 place) {
        ServerLevel level = server.getLevel(dimension);
        return level != null && level.dimension() == TwohRealm.DIMENSION && !RealmService.isOpen(level, place) ? null : level;
    }

    boolean waitsFor(ResourceKey<Level> dimension, Vec3 place) {
        ServerLevel level = world(server, dimension, place);
        BlockPos pos = BlockPos.containing(place);
        if (level == null || PastBodies.isReady(level, pos)) return false;
        load(level, pos);
        return true;
    }

    boolean waitsFor(PastSpot spot) {
        return waitsFor(spot.dimension(), spot.place());
    }

    /** The answer when a thing that has to go again is with somebody else: who asks for it can bring it and ask once more. */
    PastBack.Answer notThere() {
        return byHand ? PastBack.Answer.KEPT : PastBack.Answer.MISSING;
    }

    /** The author can be far away from what they undo. */
    void load(ServerLevel level, BlockPos place) {
        ChunkPos chunk = new ChunkPos(place);
        level.getChunkSource().addRegionTicket(TICKET, chunk, TICKET_CHUNKS, chunk);
    }
}
