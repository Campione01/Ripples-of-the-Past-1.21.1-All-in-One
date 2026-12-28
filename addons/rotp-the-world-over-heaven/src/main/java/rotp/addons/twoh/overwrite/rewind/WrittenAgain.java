package rotp.addons.twoh.overwrite.rewind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.slots.CellRedo;
import rotp.addons.twoh.overwrite.undo.TurnedBlocks;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.api.time.event.RewindAppliedEvent;

/**
 * The one place where our records lay down again what they tell of, once another power has turned the world around it back.
 * Such a rewind leaves alone what this Stand has written, but not a block that holds something: only the rewind can account for
 * what was moved in and out of that since, so it goes back, and what was written there is written once more. First come the
 * blocks that are missing, then how blocks stand, then what lies in them. Server thread.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class WrittenAgain {
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("rotp_twoh_written_again", Comparator.comparingLong(ChunkPos::toLong), 60);
    /** What is still to be written in chunks that are not loaded. Not saved: such a chunk stays as the rewind left it then. */
    private static final Map<MinecraftServer, Map<Place, List<Waiting>>> WAITING = new WeakHashMap<>();

    private record Place(ResourceKey<Level> dimension, long chunk) {}

    private record Waiting(boolean isFetched, Consumer<ServerLevel> write) {}

    /** What a rewind has done with a player. */
    public enum Fate {
        /** They have now what they had before it. */
        LEFT_ALONE,
        /** They have what they had at its moment. */
        TAKEN_BACK,
        /** One of a region says nothing of those who were not near it. */
        UNKNOWN
    }

    private WrittenAgain() {}

    /**
     * A rewind by another power, as it is in one level. Which cells it left alone, and whom, can be asked only while it is told
     * of, and not at the safe point.
     *
     * @param momentGameTime the game time in ticks that it went back to
     * @param reached        the cells in its reach, those that it left alone included
     * @param isOfWholeWorld false for one of a region, which can name cells that it has not reached
     * @param fate           what it has done with a player, by their id
     * @param takesAll       whether it asked nobody what to leave alone, so that nothing stands that was written since
     */
    public record Rewound(ServerLevel level, long momentGameTime, Rewinder rewinder, Predicate<BlockPos> reached,
            boolean isOfWholeWorld, Function<UUID, Fate> fate, boolean takesAll) {
        /** Whether the cell is again as it was at that moment. */
        public boolean wentBack(BlockPos pos) {
            return reached.test(pos) && (takesAll || !TimeImmunities.exemptFromRewind(level, pos, momentGameTime, rewinder));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterWorldRewind(WorldRewindEvent.Post event) {
        MinecraftServer server = event.getServer();
        var session = event.getSession();
        var request = event.getRequest();
        long moment = session.markGameTime();
        for (ServerLevel level : server.getAllLevels()) {
            writeAgain(new Rewound(level, moment, new Rewinder(session.source(), request.rewinder()),
                    pos -> session.reaches(level.dimension(), new ChunkPos(pos)), true,
                    player -> request.untouched().contains(player) ? Fate.LEFT_ALONE : Fate.TAKEN_BACK,
                    !request.respectsTimeImmunities()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterRewind(RewindAppliedEvent event) {
        ServerLevel level = event.getLevel();
        // A rewind of the whole world tells of each level before it is over. A place that this Stand itself takes back stays as
        // it is then, and everybody keeps what they have mined there.
        if (OverwriteRewind.isOfWholeWorld(level.getServer())
                || event.getSource().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID)) return;
        writeAgain(new Rewound(level, event.getRewindPoint(), event.asRewinder(),
                pos -> event.getRegion().contains(Vec3.atCenterOf(pos)), false, player -> fate(event, player), false));
    }

    /** What a rewind of a region has done with this player, who can be away. While it is told of. */
    public static Fate fate(RewindAppliedEvent event, UUID id) {
        ServerLevel level = event.getLevel();
        long moment = event.getRewindPoint();
        Rewinder rewinder = event.asRewinder();
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
        if (player == null) {
            return TimeImmunities.exemptFromRewind(level, id, moment, rewinder) ? Fate.LEFT_ALONE : Fate.UNKNOWN;
        }
        // A Return to Zero takes its own user back, whatever a rule says of them.
        if (event.isExcluded(player)
                || !id.equals(rewinder.user()) && TimeImmunities.exemptFromRewind(player, moment, rewinder)) return Fate.LEFT_ALONE;
        return player.level() == level && event.getRegion().contains(player.position()) ? Fate.TAKEN_BACK : Fate.UNKNOWN;
    }

    private static void writeAgain(Rewound rewound) {
        MinedCells.rewound(rewound);
        TurnedBlocks.rewound(rewound);
        CellRedo.rewound(rewound);
    }

    /**
     * Has these cells written at the safe point, after the writes on whole places that stand over the same rewind: what those
     * put into a cell counts. Cells whose chunk is not loaded follow in the tick in which it is.
     *
     * @param place     where a cell is, in this level
     * @param isFetched whether chunks are loaded for it; otherwise the cells wait until somebody comes there
     * @param write     gets the level and the cells that are loaded; must not hold on to a level or a server itself
     */
    public static <T> void atSafePoint(ServerLevel level, List<T> cells, Function<T, BlockPos> place, boolean isFetched,
            BiConsumer<ServerLevel, List<T>> write) {
        if (cells.isEmpty()) return;
        WorldHistory.runAtSafePoint(level.getServer(), () -> {
            List<T> loaded = new ArrayList<>();
            Map<Long, List<T>> away = new LinkedHashMap<>();
            for (T cell : cells) {
                long chunk = ChunkPos.asLong(place.apply(cell));
                if (isLoaded(level, chunk)) loaded.add(cell);
                else away.computeIfAbsent(chunk, first -> new ArrayList<>()).add(cell);
            }
            away.forEach((chunk, missing) -> WAITING.computeIfAbsent(level.getServer(), first -> new HashMap<>())
                    .computeIfAbsent(new Place(level.dimension(), chunk), first -> new ArrayList<>())
                    .add(new Waiting(isFetched, there -> atSafePoint(there, missing, place, isFetched, write))));
            if (!loaded.isEmpty()) write.accept(level, loaded);
        });
    }

    /** At the end of a tick, before its safe point. */
    static void endTick(MinecraftServer server) {
        var waiting = WAITING.get(server);
        if (waiting == null) return;
        waiting.entrySet().removeIf(entry -> {
            ServerLevel level = server.getLevel(entry.getKey().dimension());
            if (level == null) return true;
            var chunk = new ChunkPos(entry.getKey().chunk());
            if (isLoaded(level, chunk.toLong())) {
                entry.getValue().forEach(cells -> cells.write().accept(level));
                return true;
            }
            if (entry.getValue().stream().anyMatch(Waiting::isFetched)) {
                level.getChunkSource().addRegionTicket(TICKET, chunk, 1, chunk);
            }
            return false;
        });
        if (waiting.isEmpty()) WAITING.remove(server);
    }

    private static boolean isLoaded(ServerLevel level, long chunk) {
        return level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) != null;
    }
}
