package rotp.addons.twoh.overwrite.undo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import rotp.addons.twoh.overwrite.LedgerData;

/**
 * What writes covered in one region of a level: blocks with their data, and things they took. A file for each region,
 * or every world save after a long run of erasing would write all of it again. Not in the chunks: a rewind that leaves
 * overwritten blocks alone still puts a chunk's own data back.
 */
final class CoveredCells extends LedgerData<CoveredCells.Back> {
    private static final int VERSION = 1;
    private static final int REGION_SHIFT = 9;
    static final Factory<CoveredCells> FACTORY = new Factory<>(CoveredCells::new, CoveredCells::load);

    /**
     * What a write covered in a cell, and the block it put there.
     *
     * @param marks     the properties somebody had written on the block
     * @param stateOnly the block stayed and keeps what it holds, only its state was written; {@code data} is then no more
     *                  than what of its data was written with that, and {@code marks} is null
     */
    record Cover(UUID write, BlockState before, @Nullable CompoundTag data, @Nullable Tag marks, BlockState written,
            boolean stateOnly) {
        /** Whether this block is the one the write put here, or what that has turned into by itself. */
        boolean put(BlockState state) {
            return state.is(written.getBlock()) || Aging.turnsInto(written.getBlock(), state.getBlock());
        }
    }

    /** What an undo has put back into the world. */
    sealed interface Back {}

    /** A block that stands at {@code home} again. It was number {@code index} of the covers in its own cell. */
    private record Stood(BlockPos pos, BlockPos home, int index, Cover cover) implements Back {}

    /**
     * A thing a write took out of the world, as it was.
     *
     * @param holder the player who had it in his hand; null for what stood or lay in the world
     */
    record Taken(UUID write, BlockPos place, CompoundTag body, @Nullable UUID holder) implements Back {
        UUID id() {
            return body.getUUID("UUID");
        }
    }

    /** The oldest cover of each cell first. */
    private final Long2ObjectLinkedOpenHashMap<List<Cover>> cells = new Long2ObjectLinkedOpenHashMap<>();
    private final List<Taken> things = new ArrayList<>();
    private final LongSet unsavedChunks = new LongOpenHashSet();
    /** Chunks that were not saved since a block came back into them. */
    private final LongSet homes = new LongOpenHashSet();

    static long region(BlockPos pos) {
        return ChunkPos.asLong(pos.getX() >> REGION_SHIFT, pos.getZ() >> REGION_SHIFT);
    }

    static CoveredCells at(ServerLevel level, long region) {
        return level.getDataStorage().computeIfAbsent(FACTORY, name(region));
    }

    static boolean covered(ServerLevel level, BlockPos pos) {
        var data = level.getDataStorage().get(FACTORY, name(region(pos)));
        return data != null && data.cells.containsKey(pos.asLong());
    }

    /** Whether the block there still is as somebody wrote it. */
    static boolean holdsState(ServerLevel level, BlockPos pos) {
        var covers = on(level, pos);
        return !covers.isEmpty() && covers.getLast().stateOnly() && covers.getLast().written() == level.getBlockState(pos);
    }

    /** What writes covered in this cell, the oldest first. */
    static List<Cover> on(ServerLevel level, BlockPos pos) {
        var data = level.getDataStorage().get(FACTORY, name(region(pos)));
        return data == null ? List.of() : data.covers(pos);
    }

    /** The writes that covered something in this part of a level. */
    static Set<UUID> writes(ServerLevel level, AABB area) {
        var found = new HashSet<UUID>();
        var from = new ChunkPos(region(BlockPos.containing(area.getMinPosition())));
        var to = new ChunkPos(region(BlockPos.containing(area.getMaxPosition())));
        ChunkPos.rangeClosed(from, to).forEach(region -> {
            var data = level.getDataStorage().get(FACTORY, name(region.toLong()));
            if (data == null) return;
            for (var cell : data.cells.long2ObjectEntrySet()) {
                if (area.intersects(new AABB(BlockPos.of(cell.getLongKey())))) cell.getValue().forEach(cover -> found.add(cover.write()));
            }
            for (var thing : data.things) {
                if (area.intersects(new AABB(thing.place()))) found.add(thing.write());
            }
        });
        return found;
    }

    /** Whether a chunk has records that are not on the disk yet. */
    static boolean unsaved(ServerLevel level, ChunkPos chunk) {
        var data = level.getDataStorage().get(FACTORY, name(region(chunk.getWorldPosition())));
        return data != null && data.unsavedChunks.contains(chunk.toLong());
    }

    /** A chunk goes to the disk with all that came back into it. */
    static void saved(ServerLevel level, ChunkPos chunk) {
        // A block that had to move can stand in the next region.
        var from = new ChunkPos(region(chunk.getBlockAt(-WriteUndo.SEARCH, 0, -WriteUndo.SEARCH)));
        var to = new ChunkPos(region(chunk.getBlockAt(15 + WriteUndo.SEARCH, 0, 15 + WriteUndo.SEARCH)));
        ChunkPos.rangeClosed(from, to).forEach(region -> {
            var data = level.getDataStorage().get(FACTORY, name(region.toLong()));
            if (data != null) data.homes.remove(chunk.toLong());
        });
    }

    static String name(long region) {
        return WriteLog.FILES + ".r." + ChunkPos.getX(region) + "." + ChunkPos.getZ(region);
    }

    List<Cover> covers(BlockPos pos) {
        return List.copyOf(cells.getOrDefault(pos.asLong(), List.of()));
    }

    void cover(BlockPos pos, Cover cover) {
        var covers = cells.computeIfAbsent(pos.asLong(), ignored -> new ArrayList<>(1));
        var last = covers.isEmpty() ? null : covers.getLast();
        if (last != null && last.write().equals(cover.write()) && cover.data() == null && last.stateOnly() == cover.stateOnly()) {
            // The same write came by again: it still goes back to what it found first.
            covers.set(covers.size() - 1, new Cover(last.write(), last.before(), last.data(), last.marks(), cover.written(),
                    last.stateOnly()));
        } else {
            covers.add(cover);
        }
        changed(pos);
    }

    /** What an undo leaves of a cell. */
    void put(BlockPos pos, List<Cover> covers) {
        if (covers.isEmpty()) {
            cells.remove(pos.asLong());
        } else {
            cells.put(pos.asLong(), new ArrayList<>(covers));
        }
        setDirty();
    }

    /** The block under this cover stands at {@code home} again. */
    void stands(BlockPos pos, int index, Cover cover, BlockPos home) {
        givenBack(cover.write(), new Stood(pos, home, index, cover));
        homes.add(ChunkPos.asLong(home));
    }

    /** The cells a write covered, by chunk; a cell stands there once for each cover. */
    Map<Long, List<BlockPos>> cells(UUID write) {
        var found = new LinkedHashMap<Long, List<BlockPos>>();
        for (var cell : cells.long2ObjectEntrySet()) {
            for (var cover : cell.getValue()) {
                if (!cover.write().equals(write)) continue;
                var pos = BlockPos.of(cell.getLongKey());
                found.computeIfAbsent(ChunkPos.asLong(pos), ignored -> new ArrayList<>()).add(pos);
            }
        }
        return found;
    }

    List<Taken> things(UUID write) {
        return things.stream().filter(thing -> thing.write().equals(write)).toList();
    }

    void add(Taken thing) {
        things.add(thing);
        changed(thing.place());
    }

    /** It is in the world again. */
    void remove(Taken thing) {
        if (things.remove(thing)) givenBack(thing.write(), thing);
    }

    /** What this write took goes elsewhere, and what it covered here is forgotten. */
    List<Taken> giveUp(UUID write) {
        var taken = things(write);
        taken.forEach(this::remove);
        uncover(write);
        return taken;
    }

    /** Forgets a write and leaves the world as it is. */
    void drop(UUID write) {
        uncover(write);
        things.removeIf(thing -> thing.write().equals(write));
        forget(write);
    }

    private void uncover(UUID write) {
        cells.values().forEach(covers -> covers.removeIf(cover -> cover.write().equals(write)));
        cells.values().removeIf(List::isEmpty);
        setDirty();
    }

    private void changed(BlockPos pos) {
        unsavedChunks.add(ChunkPos.asLong(pos));
        setDirty();
    }

    private static CoveredCells load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new CoveredCells();
        var blocks = registries.lookupOrThrow(Registries.BLOCK);
        var writes = tag.getList("writes", Tag.TAG_INT_ARRAY).stream()
                .map(id -> UUIDUtil.uuidFromIntArray(((IntArrayTag) id).getAsIntArray())).toList();
        var states = tag.getList("states", Tag.TAG_COMPOUND).stream()
                .map(state -> NbtUtils.readBlockState(blocks, (CompoundTag) state)).toList();
        long[] cells = tag.getLongArray("cells");
        int[] by = tag.getIntArray("by");
        int[] before = tag.getIntArray("before");
        int[] written = tag.getIntArray("written");
        var stateOnly = new IntOpenHashSet(tag.getIntArray("state_only"));
        var more = new CompoundTag[cells.length];
        for (Tag entry : tag.getList("more", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            more[row.getInt("cell")] = row;
        }
        for (int cell = 0; cell < cells.length; cell++) {
            var row = more[cell];
            data.cells.computeIfAbsent(cells[cell], ignored -> new ArrayList<>(1)).add(new Cover(writes.get(by[cell]),
                    states.get(before[cell]), row == null ? null : (CompoundTag) row.get("data"),
                    row == null ? null : row.get("marks"), states.get(written[cell]), stateOnly.contains(cell)));
        }
        for (Tag entry : tag.getList("things", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            data.things.add(new Taken(writes.get(row.getInt("by")), BlockPos.of(row.getLong("place")), row.getCompound("body"),
                    row.hasUUID("holder") ? row.getUUID("holder") : null));
        }
        return data;
    }

    /** A full save passes over a chunk that was saved a few seconds before. */
    @Override
    protected boolean isSaved(Back back) {
        return !(back instanceof Stood block && homes.contains(ChunkPos.asLong(block.home())));
    }

    @Override
    protected void onWritten() {
        unsavedChunks.clear();
    }

    private Long2ObjectMap<List<Cover>> cellsWith(List<Back> back) {
        if (back.isEmpty()) return cells;
        var all = new Long2ObjectLinkedOpenHashMap<>(cells);
        var coveredAgain = new LongOpenHashSet();
        for (var one : back) {
            if (!(one instanceof Stood block) || coveredAgain.contains(block.pos().asLong())) continue;
            var covers = new ArrayList<>(all.getOrDefault(block.pos().asLong(), List.of()));
            int index = Math.min(block.index(), covers.size());
            var later = covers.subList(index, covers.size()).stream().filter(cover -> !cover.stateOnly()).findFirst();
            if (!block.cover().stateOnly() && block.home().equals(block.pos())
                    && later.filter(cover -> cover.before().is(block.cover().before().getBlock())).isPresent()) {
                // A later write holds it as it was then. With both, it would come back twice.
                coveredAgain.add(block.pos().asLong());
            } else {
                covers.add(index, block.cover());
                all.put(block.pos().asLong(), covers);
            }
        }
        return all;
    }

    private List<Taken> thingsWith(List<Back> back) {
        var all = new ArrayList<>(things);
        var ids = new HashSet<UUID>();
        things.forEach(thing -> ids.add(thing.id()));
        for (var one : back) {
            if (one instanceof Taken thing && ids.add(thing.id())) all.add(thing);
        }
        return all;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var back = heldBack();
        var writes = new Object2IntLinkedOpenHashMap<UUID>();
        var states = new Object2IntLinkedOpenHashMap<BlockState>();
        var positions = new LongArrayList();
        var by = new IntArrayList();
        var before = new IntArrayList();
        var written = new IntArrayList();
        var stateOnly = new IntArrayList();
        var more = new ListTag();
        for (var cell : cellsWith(back).long2ObjectEntrySet()) {
            for (var cover : cell.getValue()) {
                if (cover.data() != null || cover.marks() != null) {
                    var row = new CompoundTag();
                    row.putInt("cell", positions.size());
                    if (cover.data() != null) row.put("data", cover.data());
                    if (cover.marks() != null) row.put("marks", cover.marks());
                    more.add(row);
                }
                if (cover.stateOnly()) stateOnly.add(positions.size());
                positions.add(cell.getLongKey());
                by.add(index(writes, cover.write()));
                before.add(index(states, cover.before()));
                written.add(index(states, cover.written()));
            }
        }
        var taken = new ListTag();
        for (var thing : thingsWith(back)) {
            var row = new CompoundTag();
            row.putInt("by", index(writes, thing.write()));
            row.putLong("place", thing.place().asLong());
            row.put("body", thing.body());
            if (thing.holder() != null) row.putUUID("holder", thing.holder());
            taken.add(row);
        }
        var ids = new ListTag();
        writes.keySet().forEach(id -> ids.add(new IntArrayTag(UUIDUtil.uuidToIntArray(id))));
        var palette = new ListTag();
        states.keySet().forEach(state -> palette.add(NbtUtils.writeBlockState(state)));
        tag.putInt("version", VERSION);
        tag.put("writes", ids);
        tag.put("states", palette);
        tag.put("cells", new LongArrayTag(positions));
        tag.put("by", new IntArrayTag(by));
        tag.put("before", new IntArrayTag(before));
        tag.put("written", new IntArrayTag(written));
        tag.put("state_only", new IntArrayTag(stateOnly));
        tag.put("more", more);
        tag.put("things", taken);
        return tag;
    }

    private static <T> int index(Object2IntMap<T> known, T value) {
        return known.computeIfAbsent(value, ignored -> known.size());
    }
}
