package rotp.addons.oasis.building;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.util.INBTSerializable;
import rotp.addons.oasis.OasisAddon;

/**
 * How far each column of one chunk has sunk, and the blocks the ground has swallowed of it. Saved with the chunk, so it goes back
 * with it in a rewind, and whatever ended the domain, the buildings can be raised again from it. It stays for a while after they
 * have risen: a rewind of the blocks alone may put them back into the ground.
 */
public final class ColumnLedger implements INBTSerializable<CompoundTag> {
    private static final String PATCHES = "Patches";
    private static final String DOMAIN = "Domain";
    private static final String MIDDLE = "Middle";
    private static final String CHANGED_AT = "ChangedAt";
    private static final String REWRITTEN = "Rewritten";
    private static final String BLOCKS = "Blocks";
    private static final String COLUMNS = "Columns";

    /** What one domain has sunk in this chunk. */
    static final class Patch {
        final UUID domain;
        /** The lowest row that sinks is at its height. */
        final BlockPos middle;
        /** By {@link #key}, in the order in which they first went down. */
        final Int2ObjectMap<Column> columns = new Int2ObjectLinkedOpenHashMap<>();
        /** The game time of the last change of any of them. */
        long changedAt;
        /** Whether an area write has changed one of them; it can be undone much later. */
        boolean rewritten;

        Patch(UUID domain, BlockPos middle) {
            this.domain = domain;
            this.middle = middle;
        }

        boolean isSunk() {
            return columns.values().stream().anyMatch(column -> column.depth() > 0);
        }

        /** A rewind has brought one of them to this depth. */
        void moved(Column column, long now, int depth) {
            if (column.depth() != depth) {
                column.moved(now, depth);
                changedAt = now;
            }
        }
    }

    final List<Patch> patches = new ArrayList<>();

    /** The chunk of this block if it is there now, else null. */
    @Nullable
    static LevelChunk chunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** The ledger of the chunk this block is in; null if it has none or is not there. */
    @Nullable
    static ColumnLedger find(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = chunk(level, pos);
        return chunk != null ? chunk.getExistingDataOrNull(OasisAddon.COLUMNS) : null;
    }

    static int key(int x, int z) {
        return x & 15 | (z & 15) << 4;
    }

    static BlockPos base(ChunkPos chunk, Patch patch, int key) {
        return new BlockPos(chunk.getMinBlockX() + (key & 15), patch.middle.getY(), chunk.getMinBlockZ() + (key >> 4));
    }

    /** Somebody is about to break this block. If it stands on, somebody else may be the last. */
    void takenBy(UUID who, BlockPos pos, BlockState state) {
        for (Patch patch : patches) {
            if (patch.columns.get(key(pos.getX(), pos.getZ())) instanceof Column column) {
                int row = pos.getY() - patch.middle.getY() + column.depth();
                if (column.holds(row, state)) {
                    column.takers.put(row, who);
                    // Whoever strikes one half of a door has the door.
                    if (row > 0 && Column.areHalves(column.rows[row - 1], column.rows[row])) {
                        column.takers.put(row - 1, who);
                    }
                }
            }
        }
    }

    /** Leaves only those who have really taken something that is still gone. */
    void sortTakers(LevelChunk chunk) {
        for (Patch patch : patches) {
            patch.columns.int2ObjectEntrySet().forEach(entry -> {
                Column column = entry.getValue();
                BlockPos ground = base(chunk.getPos(), patch, entry.getIntKey()).below(column.depth());
                column.takers.keySet().removeIf(row -> column.holds(row, chunk.getBlockState(ground.above(row))));
            });
        }
    }

    @Nullable
    Patch of(UUID domain) {
        return patches.stream().filter(patch -> patch.domain.equals(domain)).findFirst().orElse(null);
    }

    /** Whether some rows of this column are in the ground, whoever has sunk them. */
    boolean isSunk(int key) {
        return patches.stream().anyMatch(patch -> patch.columns.get(key) instanceof Column column && column.depth() > 0);
    }

    /** Whether some rows of this column are in the ground by another domain than this one. */
    boolean isSunkByAnother(UUID domain, int key) {
        return patches.stream().anyMatch(patch -> !patch.domain.equals(domain) && patch.columns.get(key) instanceof Column column
                && column.depth() > 0);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Patch patch : patches) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID(DOMAIN, patch.domain);
            tag.putLong(MIDDLE, patch.middle.asLong());
            tag.putLong(CHANGED_AT, patch.changedAt);
            tag.putBoolean(REWRITTEN, patch.rewritten);
            ListTag blocks = new ListTag();
            Object2IntOpenHashMap<BlockState> numbers = new Object2IntOpenHashMap<>();
            IntArrayList columns = new IntArrayList();
            for (Int2ObjectMap.Entry<Column> entry : patch.columns.int2ObjectEntrySet()) {
                Column column = entry.getValue();
                columns.add(entry.getIntKey());
                columns.add(column.lost);
                columns.add(column.waiting);
                columns.add(column.rows.length);
                for (BlockState row : column.rows) {
                    if (!numbers.containsKey(row)) {
                        numbers.put(row, numbers.size());
                        blocks.add(NbtUtils.writeBlockState(row));
                    }
                    columns.add(numbers.getInt(row));
                }
                columns.add(column.changes());
                for (int change = 0; change < column.changes(); change++) {
                    columns.add((int) (column.time(change) - patch.changedAt));
                    columns.add(column.depth(change));
                }
            }
            tag.put(BLOCKS, blocks);
            tag.putIntArray(COLUMNS, columns.toIntArray());
            list.add(tag);
        }
        CompoundTag tag = new CompoundTag();
        tag.put(PATCHES, list);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag saved) {
        patches.clear();
        for (Tag entry : saved.getList(PATCHES, Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) entry;
            Patch patch = new Patch(tag.getUUID(DOMAIN), BlockPos.of(tag.getLong(MIDDLE)));
            patch.changedAt = tag.getLong(CHANGED_AT);
            patch.rewritten = tag.getBoolean(REWRITTEN);
            BlockState[] blocks = tag.getList(BLOCKS, Tag.TAG_COMPOUND).stream()
                    .map(block -> NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), (CompoundTag) block)).toArray(BlockState[]::new);
            int[] columns = tag.getIntArray(COLUMNS);
            for (int at = 0; at < columns.length;) {
                int key = columns[at++];
                int lost = columns[at++];
                int waiting = columns[at++];
                Column column = new Column(new BlockState[columns[at++]]);
                column.lost = lost;
                column.waiting = waiting;
                for (int row = 0; row < column.rows.length; row++) {
                    column.rows[row] = blocks[columns[at++]];
                }
                for (int changes = columns[at++]; changes > 0; changes--) {
                    column.moved(patch.changedAt + columns[at++], columns[at++]);
                }
                patch.columns.put(key, column);
            }
            patches.add(patch);
        }
    }
}
