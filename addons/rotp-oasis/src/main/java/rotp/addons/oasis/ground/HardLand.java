package rotp.addons.oasis.ground;

import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.EventHooks;
import rotp.core.api.world.FinishedChunks;

/**
 * The ground round a wearer that he may not change, which therefore stays hard for him. Kept in columns of
 * {@value #CELL_BLOCKS} by {@value #CELL_BLOCKS} blocks. The server asks for it and tells every player whom that ground has.
 */
public final class HardLand implements Predicate<BlockPos> {
    public static final HardLand NONE = new HardLand();
    static final int CELL_BLOCKS = 4;
    private static final int REACH_CELLS = 3;
    private static final int ASKED_AGAIN_TICKS = 40;
    private static final String CELLS = "Cells";

    private LongSet cells = new LongOpenHashSet();
    private final Long2LongOpenHashMap askedAt = new Long2LongOpenHashMap();
    private int changes;

    @Override
    public boolean test(BlockPos pos) {
        return !cells.isEmpty() && cells.contains(cell(pos.getX(), pos.getZ()));
    }

    public LongSet cells() {
        return cells;
    }

    /** What the server said, on the client. */
    public static HardLand of(long[] cells) {
        HardLand land = new HardLand();
        land.cells = new LongOpenHashSet(cells);
        return land;
    }

    /** As synced data of the controller, for whoever sees the waves of this ground. */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (!cells.isEmpty()) {
            tag.putLongArray(CELLS, cells.toLongArray());
        }
        return tag;
    }

    public static HardLand load(CompoundTag tag) {
        return tag.contains(CELLS) ? of(tag.getLongArray(CELLS)) : NONE;
    }

    /** Server: asks for the columns round the wearer whose answer is missing or old. */
    void ask(ServerPlayer wearer) {
        ServerLevel level = wearer.serverLevel();
        long now = level.getGameTime();
        BlockPos feet = wearer.blockPosition();
        boolean changed = false;
        for (int dx = -REACH_CELLS; dx <= REACH_CELLS; dx++) {
            for (int dz = -REACH_CELLS; dz <= REACH_CELLS; dz++) {
                BlockPos at = feet.offset(dx * CELL_BLOCKS, 0, dz * CELL_BLOCKS);
                long cell = cell(at.getX(), at.getZ());
                if (askedAt.containsKey(cell) && now - askedAt.get(cell) < ASKED_AGAIN_TICKS || !FinishedChunks.isReady(level, at)) {
                    continue;
                }
                askedAt.put(cell, now);
                changed |= mayChange(wearer, level, ground(level, at)) ? cells.remove(cell) : cells.add(cell);
            }
        }
        askedAt.long2LongEntrySet().removeIf(entry -> now - entry.getLongValue() > ASKED_AGAIN_TICKS * 2L);
        changed |= cells.removeIf(cell -> !askedAt.containsKey(cell));
        if (changed) {
            changes++;
        }
    }

    /** Grows with every change of an answer, so that whoever has been told knows whether that still holds. */
    public int changes() {
        return changes;
    }

    // As JojoModUtil.canEntityDestroy asks for a zipper, but without the switches for breaking blocks: nothing is broken here.
    private static boolean mayChange(ServerPlayer wearer, ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return level.mayInteract(wearer, pos)
                && state.canEntityDestroy(level, pos, wearer)
                && EventHooks.onEntityDestroyBlock(wearer, pos, state);
    }

    private static BlockPos ground(ServerLevel level, BlockPos at) {
        for (int down = 0; down < CELL_BLOCKS; down++) {
            if (!level.getBlockState(at.below(down)).isAir()) {
                return at.below(down);
            }
        }
        return at.below();
    }

    private static long cell(int x, int z) {
        return ChunkPos.asLong(Math.floorDiv(x, CELL_BLOCKS), Math.floorDiv(z, CELL_BLOCKS));
    }
}
