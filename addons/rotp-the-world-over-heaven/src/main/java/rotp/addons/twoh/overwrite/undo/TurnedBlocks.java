package rotp.addons.twoh.overwrite.undo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.addons.twoh.overwrite.rewind.WrittenAgain;
import rotp.addons.twoh.overwrite.rewind.WrittenAgain.Rewound;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.time.TimeImmunities.Rewinder;

/**
 * What was written on how a block stands that holds something, and what was taken back there. Another power's rewind turns such
 * a block back together with its contents, so it is turned once more afterwards. The journal keeps every other block as it is.
 * Not saved: no rewind goes back beyond the start of the server. Server thread.
 */
public final class TurnedBlocks {
    /** So many changes of one block are told apart. */
    private static final int MAX_TURNS = 16;
    /** The cell that was changed longest ago comes first. */
    private static final Map<MinecraftServer, LinkedHashMap<GlobalPos, List<Turn>>> TURNS = new WeakHashMap<>();

    /**
     * One change of a block that stayed what it is.
     *
     * @param write   the write that made the change, or that was taken back by it
     * @param at      when it was made, the game time in ticks
     * @param written when the write was made: {@code at}, but for one that was taken back
     * @param writer  null where a write was taken back
     * @param values  what the change put into what the block saves of itself; null for nothing
     */
    private record Turn(UUID write, long at, long written, @Nullable UUID writer, BlockState before, BlockState after,
            @Nullable CompoundTag values) {
        /** Whether a block that is as it was at that moment lacks it. A write that was taken back since as well comes to nothing. */
        boolean isMissing(long momentGameTime, Rewinder rewinder) {
            return at >= momentGameTime && (writer == null ? written <= momentGameTime : !OverwriteRewind.mayZero(rewinder, writer));
        }

        /** Only what it changed: whatever else has become of the block stays. */
        BlockState on(BlockState now) {
            for (var property : after.getProperties()) {
                if (!before.getValue(property).equals(after.getValue(property))) now = copy(property, after, now);
            }
            return now;
        }

        private static <T extends Comparable<T>> BlockState copy(Property<T> property, BlockState from, BlockState to) {
            return to.setValue(property, from.getValue(property));
        }
    }

    private TurnedBlocks() {}

    /** A write has changed the block here from {@code before} to {@code after}. */
    static void wrote(ServerLevel level, BlockPos pos, UUID write, UUID author, BlockState before, BlockState after,
            @Nullable CompoundTag values) {
        long now = level.getGameTime();
        note(level, pos, new Turn(write, now, now, author, before, after, values == null ? null : values.copy()));
    }

    /**
     * This write is over.
     *
     * @param created when its record says that it was made, the game time in ticks
     * @return when it changed this block, or {@code created} where that is not known
     */
    static long over(ServerLevel level, BlockPos pos, UUID write, long created) {
        var turns = of(level.getServer()).getOrDefault(GlobalPos.of(level.dimension(), pos), List.of());
        for (var turn : turns) {
            if (turn.writer() == null || !turn.write().equals(write)) continue;
            turns.remove(turn);
            return turn.at();
        }
        return created;
    }

    /** The block here has got back what a write had changed, which was made at {@code written}; see {@link #over}. */
    static void tookBack(ServerLevel level, BlockPos pos, UUID write, long written, BlockState before, BlockState after,
            @Nullable CompoundTag values) {
        note(level, pos, new Turn(write, level.getGameTime(), written, null, before, after, values == null ? null : values.copy()));
    }

    /** A write on a whole place gives the block here another state, and that counts from now on. */
    public static void forget(ServerLevel level, BlockPos pos) {
        of(level.getServer()).remove(GlobalPos.of(level.dimension(), pos));
    }

    private static void note(ServerLevel level, BlockPos pos, Turn turn) {
        if (level.getBlockEntity(pos) == null || turn.before() == turn.after() && turn.values() == null) return;
        var all = of(level.getServer());
        var place = GlobalPos.of(level.dimension(), pos.immutable());
        var turns = all.remove(place);
        if (turns == null) turns = new ArrayList<>();
        turns.add(turn);
        if (turns.size() > MAX_TURNS) turns.removeFirst();
        all.put(place, turns);
        if (all.size() > TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES)) all.pollFirstEntry();
    }

    private static LinkedHashMap<GlobalPos, List<Turn>> of(MinecraftServer server) {
        return TURNS.computeIfAbsent(server, first -> new LinkedHashMap<>());
    }

    /** Another power has turned the world back. While it is told of; the blocks are turned at the safe point. */
    public static void rewound(Rewound rewound) {
        var level = rewound.level();
        long moment = rewound.momentGameTime();
        var rewinder = rewound.rewinder();
        List<BlockPos> cells = new ArrayList<>();
        of(level.getServer()).forEach((place, turns) -> {
            if (place.dimension() != level.dimension()) return;
            if (rewound.takesAll()) {
                if (rewound.wentBack(place.pos())) turns.removeIf(turn -> turn.at() > moment);
            } else if (turns.stream().anyMatch(turn -> turn.isMissing(moment, rewinder)) && rewound.wentBack(place.pos())) {
                cells.add(place.pos());
            }
        });
        WrittenAgain.atSafePoint(level, cells, Function.identity(), false,
                (there, loaded) -> turnAgain(there, loaded, moment, rewinder));
    }

    private static void turnAgain(ServerLevel level, List<BlockPos> cells, long moment, Rewinder rewinder) {
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (BlockPos pos : cells) {
            if (ConversionService.holds(level, pos)) continue;
            BlockState was = level.getBlockState(pos);
            BlockState now = was;
            var values = new CompoundTag();
            for (var turn : of(level.getServer()).getOrDefault(GlobalPos.of(level.dimension(), pos), List.of())) {
                if (!turn.isMissing(moment, rewinder) || !now.is(turn.after().getBlock())) continue;
                now = turn.on(now);
                if (turn.values() != null) values.merge(turn.values());
            }
            if (now != was && SilentBlocks.set(level, pos, now)) before.put(pos, was);
            if (!values.isEmpty()) Contents.exchange(level, pos, values);
        }
        // It can have been half of a chest at that moment and not have been one any more when it was turned.
        before.entrySet().removeIf(cell -> {
            BlockPos pos = cell.getKey();
            BlockState now = level.getBlockState(pos);
            BlockPos rest = BlockHalves.rest(pos, now);
            return rest != null && level.isLoaded(rest) && !BlockHalves.oneThing(pos, now, rest, level.getBlockState(rest))
                    && SilentBlocks.set(level, pos, cell.getValue());
        });
        Neighbours.tell(level, before);
    }
}
