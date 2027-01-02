package rotp.addons.oasis.building;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import rotp.addons.oasis.building.ColumnLedger.Patch;
import rotp.core.api.history.WorldHistory;

/**
 * The columns of one world in which a rewind has just written, until their ledger says the same as the blocks again. Requiem's zero
 * and Bites the Dust bring the ledger back with its chunk. Mandom and the rewind of an area bring the blocks alone, and there each
 * column goes by its own record.
 */
final class RewrittenColumns {
    /** As positions at height 0. */
    private final LongSet columns = new LongOpenHashSet();
    private boolean byHistory;
    /** The ledgers of their chunks before the first write. By now the chunk may have got another, or none. */
    private final Map<Long, ColumnLedger> before = new HashMap<>();

    static long column(int x, int z) {
        return BlockPos.asLong(x, 0, z);
    }

    /** Before a block of a chunk with a ledger is written past the game's own way, by whomever. */
    void note(ServerLevel level, BlockPos pos) {
        columns.add(column(pos.getX(), pos.getZ()));
        byHistory = byHistory || WorldHistory.isApplying(level.getServer());
        if (byHistory) {
            before.computeIfAbsent(ChunkPos.asLong(pos), key -> {
                ColumnLedger ledger = ColumnLedger.find(level, pos);
                if (ledger != null) {
                    ledger.sortTakers(ColumnLedger.chunk(level, pos));
                }
                return ledger;
            });
        }
    }

    /**
     * After a rewind that says to which moment of the game's time it went.
     *
     * @param stays who has not gone back and has what they had
     */
    void follow(ServerLevel level, long point, AABB region, Predicate<UUID> stays) {
        for (LongIterator rest = columns.iterator(); rest.hasNext();) {
            BlockPos at = BlockPos.of(rest.nextLong());
            if (at.getX() + 1 <= region.minX || at.getX() >= region.maxX || at.getZ() + 1 <= region.minZ || at.getZ() >= region.maxZ) {
                continue;
            }
            rest.remove();
            LevelChunk chunk = ColumnLedger.chunk(level, at);
            if (chunk == null) {
                continue;
            }
            int key = ColumnLedger.key(at.getX(), at.getZ());
            ColumnLedger ledger = ColumnLedger.find(level, at);
            for (Patch patch : ledger != null ? ledger.patches : List.<Patch>of()) {
                if (patch.columns.get(key) instanceof Column column) {
                    BlockState[] cells = ColumnMove.read(chunk, ColumnLedger.base(chunk.getPos(), patch, key), column.rows.length);
                    // One that moved in that very tick may count as before it or after it. The blocks say which.
                    int depth = column.likeliest(cells, column.depthAt(point), column.depthAt(point - 1), column.depthAt(point + 1));
                    patch.moved(column, level.getGameTime(), depth);
                    patch.rewritten |= byHistory;
                    chunk.setUnsaved(true);
                }
            }
            ColumnLedger then = before.get(chunk.getPos().toLong());
            if (then != null && then != ledger) {
                takeLeftovers(level, chunk, then, ledger, key);
                if (ledger != null) {
                    keepTaken(then, ledger, key, stays);
                }
            }
        }
    }

    /**
     * What was in the ground at the moment a zero goes to is in the list again. If somebody who stays has it since the building had
     * risen, the ground does not give it a second time. The core cannot know: it asks the places of the world, not the list.
     */
    private static void keepTaken(ColumnLedger before, ColumnLedger now, int key, Predicate<UUID> stays) {
        for (Patch patch : now.patches) {
            Patch then = before.of(patch.domain);
            if (patch.columns.get(key) instanceof Column column && then != null && then.columns.get(key) instanceof Column last) {
                last.takers.forEach((row, who) -> {
                    if (row < column.depth() && stays.test(who)) {
                        column.lost = Column.with(column.lost, row, true);
                    }
                });
            }
        }
    }

    /**
     * What somebody who does not go back has taken out of a wall does not come back into it: the zero leaves that place as it is.
     * But there may stand another block of the column, which was in this place only while it was deeper or higher. That one is back
     * where it belongs, so here it would be twice.
     *
     * @param before as the rewind found it
     * @param now as it has made it; null if there was none then
     */
    private static void takeLeftovers(ServerLevel level, LevelChunk chunk, ColumnLedger before, @Nullable ColumnLedger now, int key) {
        for (Patch patch : before.patches) {
            if (!(patch.columns.get(key) instanceof Column column)) {
                continue;
            }
            Patch then = now != null ? now.of(patch.domain) : null;
            int depth = then != null && then.columns.get(key) instanceof Column back ? back.depth() : 0;
            if (depth == column.depth()) {
                continue;
            }
            BlockPos base = ColumnLedger.base(chunk.getPos(), patch, key);
            BlockState[] cells = ColumnMove.read(chunk, base, column.rows.length);
            for (int i = 0; i + column.depth() < cells.length; i++) {
                int row = i + column.depth();
                Block block = column.rows[row].getBlock();
                boolean stays = !cells[i].isAir() && cells[i].is(block) && (i + depth >= cells.length || !column.rows[i + depth].is(block));
                if (stays && (row < depth || cells[row - depth].is(block))) {
                    SunkenBuildings.write(level, base.above(i), Column.AIR);
                }
            }
        }
    }

    /**
     * A tick later. A noted place that is written, or a write that is undone, says of no moment: there the blocks alone tell how
     * deep a column is.
     *
     * @return whether there was one
     */
    boolean followBlocks(ServerLevel level) {
        boolean any = byHistory && !columns.isEmpty();
        if (any) {
            for (long packed : columns) {
                BlockPos at = BlockPos.of(packed);
                LevelChunk chunk = ColumnLedger.chunk(level, at);
                ColumnLedger ledger = ColumnLedger.find(level, at);
                if (ledger != null) {
                    followBlocks(chunk, ledger, ColumnLedger.key(at.getX(), at.getZ()), level.getGameTime());
                }
            }
        }
        columns.clear();
        byHistory = false;
        before.clear();
        return any;
    }

    // Of the domains that have had this column at most one has it in the ground.
    private static void followBlocks(LevelChunk chunk, ColumnLedger ledger, int key, long now) {
        Patch holder = null;
        int depth = 0;
        int most = 0;
        for (Patch patch : ledger.patches) {
            if (!(patch.columns.get(key) instanceof Column column)) {
                continue;
            }
            BlockState[] cells = ColumnMove.read(chunk, ColumnLedger.base(chunk.getPos(), patch, key), column.rows.length);
            int risen = column.fits(cells, 0);
            for (int i = 1; i <= cells.length; i++) {
                int better = column.fits(cells, i) - risen;
                if (better > most || better == most && i == column.depth()) {
                    holder = patch;
                    depth = i;
                    most = better;
                }
            }
        }
        for (Patch patch : ledger.patches) {
            if (patch.columns.get(key) instanceof Column column) {
                patch.moved(column, now, patch == holder ? depth : 0);
                patch.rewritten = true;
            }
        }
        chunk.setUnsaved(true);
    }
}
