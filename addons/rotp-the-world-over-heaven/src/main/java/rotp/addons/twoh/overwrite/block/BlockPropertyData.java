package rotp.addons.twoh.overwrite.block;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;

final class BlockPropertyData extends SavedData {
    private static final String FILE = "rotp_twoh_block_overwrites";
    private static final String RECORDS_KEY = "records";
    private static final Factory<BlockPropertyData> FACTORY = new Factory<>(BlockPropertyData::new, BlockPropertyData::load);

    enum Property implements StringRepresentable {
        UNBREAKABLE("unbreakable"), FIREPROOF("fireproof"), NO_FALL("no_fall"),
        STASIS("stasis"), SEAL("lock"),
        /** Another block's picture; {@link BlockLooks}. */
        LOOK("look");

        private static final Codec<Property> CODEC = StringRepresentable.fromEnum(Property::values);
        private final String option;

        Property(String option) {
            this.option = option;
        }

        @Override
        public String getSerializedName() {
            return option;
        }

        static @Nullable Property forOption(String option) {
            for (Property property : values()) {
                if (property.option.equals(option)) {
                    return property;
                }
            }
            return null;
        }
    }

    /**
     * @param block  what it is written on
     * @param shown  what a look shows here, air for nothing at all; null for every other property
     * @param second whether it is the other half of the thing whose first half is written on too
     */
    record Cell(BlockPos pos, Block block, @Nullable BlockState shown, boolean second) {
        private static final Codec<Cell> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Cell::pos),
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(Cell::block),
                BlockState.CODEC.optionalFieldOf("shown").forGetter(cell -> Optional.ofNullable(cell.shown())),
                Codec.BOOL.optionalFieldOf("second", false).forGetter(Cell::second)
        ).apply(instance, (pos, block, shown, second) -> new Cell(pos, block, shown.orElse(null), second)));

        Cell {
            pos = pos.immutable();
        }

        Cell(BlockPos pos, Block block) {
            this(pos, block, null, false);
        }

        Cell with(BlockPos place, Block other) {
            return new Cell(place, other, shown, second);
        }
    }

    /** @param end when a look is over, in ticks of the overworld's game time; 0 = when it is undone */
    record Write(UUID id, UUID author, ResourceLocation operation, Property property, long souls, List<Cell> cells, long created,
            long end) {
        private static final Codec<Write> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Write::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(Write::author),
                ResourceLocation.CODEC.fieldOf("operation").forGetter(Write::operation),
                Property.CODEC.fieldOf("property").forGetter(Write::property),
                Codec.LONG.fieldOf("souls").forGetter(Write::souls),
                Cell.CODEC.listOf().fieldOf("cells").forGetter(Write::cells),
                Codec.LONG.optionalFieldOf("created", 0L).forGetter(Write::created),
                Codec.LONG.optionalFieldOf("end", 0L).forGetter(Write::end)
        ).apply(instance, Write::new));

        Write {
            cells = List.copyOf(cells);
        }

        Write(UUID id, UUID author, ResourceLocation operation, Property property, long souls, List<Cell> cells, long created) {
            this(id, author, operation, property, souls, cells, created, 0);
        }

        int units() {
            return switch (property) {
                case SEAL -> 1;
                case LOOK -> things(cells);
                default -> cells.size();
            };
        }

        Write over(List<Cell> others) {
            return new Write(id, author, operation, property, souls, others, created, end);
        }

        /** The block a look shows; null for every other property. */
        @Nullable Block look() {
            return cells.stream().map(Cell::shown).filter(shown -> shown != null && !shown.isAir()).findFirst()
                    .map(BlockState::getBlock).orElse(null);
        }

        boolean isOver(long gameTime) {
            return end != 0 && gameTime >= end;
        }
    }

    /** How many things these cells of a look are; of one that has lost a half the other half counts. */
    static int things(List<Cell> cells) {
        return Math.max(1, (int) cells.stream().filter(cell -> !cell.second()).count());
    }

    private record OwnerProperty(UUID author, Property property) {}

    static final Codec<List<Write>> CODEC = Write.CODEC.listOf();
    private final Map<UUID, Write> writes = new HashMap<>();
    // Chunk, then cell: the hooks ask on every block update, and nearly all of them are in a chunk without records.
    private final Long2ObjectMap<Long2ObjectMap<Map<Property, CellWrite>>> chunks = new Long2ObjectOpenHashMap<>();
    private final Map<OwnerProperty, Integer> usage = new HashMap<>();
    /** The writes that end by themselves. */
    private final Set<UUID> timed = new HashSet<>();
    /** Chunks where a look has begun, changed or ended, with the server tick from which their viewers may hear of it. Not saved. */
    final Long2IntMap news = new Long2IntOpenHashMap();

    private record CellWrite(Write write, Cell cell) {}

    static BlockPropertyData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, FILE);
    }

    static BlockPropertyData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new BlockPropertyData();
        if (tag.contains(RECORDS_KEY)) {
            CODEC.parse(NbtOps.INSTANCE, tag.get(RECORDS_KEY))
                    .resultOrPartial(error -> LogUtils.getLogger().warn("Could not read all TWOH block overwrites: {}", error))
                    .ifPresent(rows -> rows.forEach(data::insert));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put(RECORDS_KEY, CODEC.encodeStart(NbtOps.INSTANCE, List.copyOf(writes.values())).getOrThrow());
        return tag;
    }

    int count(UUID author, Property property) {
        return usage.getOrDefault(new OwnerProperty(author, property), 0);
    }

    @Nullable Write resolve(UUID id) {
        return writes.get(id);
    }

    Stream<Write> records() {
        return writes.values().stream();
    }

    boolean isEmpty() {
        return writes.isEmpty();
    }

    boolean contains(Property property) {
        for (OwnerProperty used : usage.keySet()) {
            if (used.property() == property) {
                return true;
            }
        }
        return false;
    }

    boolean contains(Property property, BlockPos pos) {
        return cell(property, pos) != null;
    }

    @Nullable Write at(Property property, BlockPos pos, Block block) {
        var indexed = cell(property, pos);
        return indexed != null && indexed.cell().block() == block ? indexed.write() : null;
    }

    /** The writes on one cell, each with this cell alone. */
    List<Write> on(BlockPos pos, Block block) {
        return Stream.of(Property.values()).map(property -> cell(property, pos)).filter(Objects::nonNull)
                .filter(indexed -> indexed.cell().block() == block)
                .map(indexed -> indexed.write().over(List.of(indexed.cell()))).toList();
    }

    /** The cells of this chunk that look like something else. */
    List<Cell> looks(long chunk) {
        var cells = chunks.get(chunk);
        return cells == null ? List.of() : cells.values().stream().map(rows -> rows.get(Property.LOOK))
                .filter(look -> look != null && look.cell().shown() != null).map(CellWrite::cell).toList();
    }

    List<Write> runOut(long gameTime) {
        return timed.isEmpty() ? List.of() : timed.stream().map(writes::get).filter(write -> write.isOver(gameTime)).toList();
    }

    /** A write that lost a cell has it again, wherever that is now. False where the same property is written already. */
    boolean regain(Write write, Cell cell) {
        if (contains(write.property(), cell.pos())) {
            return false;
        }
        var left = remove(write.id());
        var cells = left == null ? List.of(cell) : Stream.concat(left.cells().stream(), Stream.of(cell)).toList();
        insert(write.over(cells));
        setDirty();
        return true;
    }

    private @Nullable CellWrite cell(Property property, BlockPos pos) {
        var cells = chunks.get(ChunkPos.asLong(pos));
        var rows = cells == null ? null : cells.get(pos.asLong());
        return rows == null ? null : rows.get(property);
    }

    boolean write(Write record) {
        if (!insert(record)) {
            return false;
        }
        setDirty();
        return true;
    }

    private boolean insert(Write record) {
        if (record.cells().isEmpty() || record.souls() < 0 || writes.containsKey(record.id())) {
            return false;
        }
        for (Cell cell : record.cells()) {
            if (contains(record.property(), cell.pos())) {
                return false;
            }
        }
        for (Cell cell : record.cells()) {
            chunks.computeIfAbsent(ChunkPos.asLong(cell.pos()), chunk -> new Long2ObjectOpenHashMap<>())
                    .computeIfAbsent(cell.pos().asLong(), pos -> new EnumMap<>(Property.class))
                    .put(record.property(), new CellWrite(record, cell));
        }
        writes.put(record.id(), record);
        if (record.end() != 0) {
            timed.add(record.id());
        }
        usage.merge(new OwnerProperty(record.author(), record.property()), record.units(), Integer::sum);
        return true;
    }

    @Nullable Write remove(UUID id) {
        Write record = writes.remove(id);
        if (record == null) {
            return null;
        }
        timed.remove(id);
        for (Cell cell : record.cells()) {
            chunks.computeIfPresent(ChunkPos.asLong(cell.pos()), (chunk, cells) -> {
                cells.computeIfPresent(cell.pos().asLong(), (pos, rows) -> {
                    rows.remove(record.property());
                    return rows.isEmpty() ? null : rows;
                });
                return cells.isEmpty() ? null : cells;
            });
        }
        var owner = new OwnerProperty(record.author(), record.property());
        usage.computeIfPresent(owner, (key, count) -> count == record.units() ? null : count - record.units());
        setDirty();
        return record;
    }

    Write replaceBlock(Write record, BlockPos pos, Block block) {
        remove(record.id());
        var replaced = record.over(record.cells().stream().map(cell -> cell.pos().equals(pos) ? cell.with(pos, block) : cell).toList());
        insert(replaced);
        return replaced;
    }

    /** What is written stays written, what was lifted stays lifted, and a block that is back has again what was on it. */
    void merge(ServerLevel level, BlockPropertyData before, Left left) {
        if (before == this || !left.request().respectsTimeImmunities()) {
            return;
        }
        var marked = new HashMap<>(writes);
        marked.keySet().forEach(this::remove);
        for (Write present : before.writes.values()) {
            var cells = new LinkedHashSet<>(present.cells());
            Write earlier = marked.remove(present.id());
            if (earlier != null) {
                cells.addAll(earlier.cells());
            }
            writeAgain(level, present, cells);
        }
        for (Write earlier : marked.values()) {
            if (!left.touched(earlier.id())) {
                writeAgain(level, earlier, earlier.cells());
            }
        }
        setDirty();
    }

    private void writeAgain(ServerLevel level, Write write, Collection<Cell> cells) {
        var taken = new HashSet<BlockPos>();
        List<Cell> standing = cells.stream().filter(cell -> !contains(write.property(), cell.pos()))
                .map(cell -> level.hasChunkAt(cell.pos()) ? standing(write.property(), cell, level.getBlockState(cell.pos())) : cell)
                .filter(cell -> cell != null && taken.add(cell.pos())).toList();
        insert(write.over(standing));
    }

    /** What is written on this cell with that block in it; null when it is over. A look belongs to the place, not to the block. */
    private static @Nullable Cell standing(Property property, Cell cell, BlockState now) {
        if (now.is(cell.block())) {
            return cell;
        }
        return property == Property.LOOK && ChunkLooks.stays(cell.block(), now) ? cell.with(cell.pos(), now.getBlock()) : null;
    }

    void discardCell(BlockPos pos, Block oldBlock) {
        if (!chunks.containsKey(ChunkPos.asLong(pos))) {
            return;
        }
        for (Property property : Property.values()) {
            if (at(property, pos, oldBlock) != null) {
                discard(property, Set.of(pos));
            }
        }
    }

    /** Whoever has written this property on one of these cells has it there no more, but still in the other cells of that write. */
    void discard(Property property, Set<BlockPos> cells) {
        var losing = new LinkedHashSet<UUID>();
        for (BlockPos pos : cells) {
            var indexed = cell(property, pos);
            if (indexed != null) {
                losing.add(indexed.write().id());
            }
        }
        for (UUID id : losing) {
            Write record = remove(id);
            insert(record.over(record.cells().stream().filter(cell -> !cells.contains(cell.pos())).toList()));
        }
    }
}
