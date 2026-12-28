package rotp.addons.mandom.state;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.WorldCopies;

/**
 * What each place held before its first change in a tick, and what each block entity held when it was last looked at. A mod
 * can set blocks on a thread of its own, so the maps are guarded; nobody looks at the world while holding them.
 */
final class MandomBlockHistory {
    /** @param before a plain block as its state alone: a whole place that changes at once fills a frame */
    private record Frame(long tick, Long2ObjectMap<Object> before) {}

    private final Deque<Frame> frames = new ArrayDeque<>();
    private final Map<BlockPos, BlockCopy> seen = new HashMap<>();
    // While a block is being set it can be set again, as a sponge that soaks itself full. The first look says what was there.
    private final Map<BlockPos, BlockCopy> looked = new HashMap<>();
    private long lookTick = Long.MIN_VALUE;
    private int count;
    private boolean closed;

    /**
     * What a place that is about to change held before its first change in this tick.
     *
     * @return null outside the world, and for a block entity on another thread than the server's: nobody may look at it there
     */
    @Nullable
    BlockCopy before(ServerLevel level, BlockPos pos, long tick) {
        BlockCopy known = known(pos, tick);
        if (known != null) {
            return known;
        }
        BlockCopy now = look(level, pos);
        return now != null ? firstLook(now) : null;
    }

    @Nullable
    private synchronized BlockCopy known(BlockPos pos, long tick) {
        if (tick != lookTick) {
            looked.clear();
            lookTick = tick;
        }
        Frame last = frames.peekLast();
        Object recorded = last != null && last.tick >= tick ? last.before.get(pos.asLong()) : null;
        if (recorded != null) {
            return copy(pos, recorded);
        }
        BlockCopy first = looked.get(pos);
        return first != null ? first : seen.get(pos);
    }

    private synchronized BlockCopy firstLook(BlockCopy now) {
        BlockCopy first = looked.putIfAbsent(now.pos(), now);
        return first != null ? first : now;
    }

    @Nullable
    private static BlockCopy look(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos)) {
            return null;
        }
        if (!level.getServer().isSameThread()) {
            BlockState state = level.getBlockState(pos);
            return state.hasBlockEntity() ? null : BlockCopy.of(pos, state, null);
        }
        BlockCopy now = WorldCopies.takeBlock(level, pos);
        if (now == null) {
            // the change that is coming would load the chunk
            level.getChunkAt(pos);
            now = WorldCopies.takeBlock(level, pos);
        }
        return now;
    }

    /** Records what a place held before its first change in this tick; a later one of the same tick adds nothing. */
    synchronized void record(BlockCopy before, long tick) {
        if (closed) {
            return;
        }
        Frame last = frames.peekLast();
        if (last == null || last.tick < tick) {
            last = new Frame(tick, new Long2ObjectOpenHashMap<>());
            frames.addLast(last);
        }
        looked.remove(before.pos());
        if (last.before.putIfAbsent(before.pos().asLong(), before.data() != null ? before : before.state()) == null) {
            count++;
        }
    }

    /** What the places that changed after this tick held at its end, of those that are wanted. */
    synchronized Map<BlockPos, BlockCopy> since(long tick, Predicate<BlockPos> wanted) {
        Map<BlockPos, BlockCopy> before = new LinkedHashMap<>();
        for (Frame frame : frames) {
            if (frame.tick > tick) {
                for (Long2ObjectMap.Entry<Object> entry : frame.before.long2ObjectEntrySet()) {
                    BlockPos pos = BlockPos.of(entry.getLongKey());
                    if (!before.containsKey(pos) && wanted.test(pos)) {
                        before.put(pos, copy(pos, entry.getValue()));
                    }
                }
            }
        }
        return before;
    }

    private static BlockCopy copy(BlockPos pos, Object held) {
        return held instanceof BlockCopy copy ? copy : BlockCopy.of(pos, (BlockState) held, null);
    }

    /** The last look at a block entity; null if there was none yet. */
    @Nullable
    synchronized BlockCopy seen(BlockPos pos) {
        return seen.get(pos);
    }

    synchronized void remember(BlockCopy now) {
        if (!closed) {
            seen.put(now.pos(), now);
        }
    }

    /** @return whether it had been looked at */
    synchronized boolean forget(BlockPos pos) {
        return seen.remove(pos) != null;
    }

    synchronized int count() {
        return count;
    }

    synchronized void prune(long cutoff) {
        while (!frames.isEmpty() && frames.getFirst().tick <= cutoff) {
            count -= frames.removeFirst().before.size();
        }
    }

    synchronized void close() {
        closed = true;
        frames.clear();
        seen.clear();
        looked.clear();
        count = 0;
    }
}
