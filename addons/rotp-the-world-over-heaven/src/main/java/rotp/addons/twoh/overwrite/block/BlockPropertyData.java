package rotp.addons.twoh.overwrite.block;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

final class BlockPropertyData extends SavedData {
    private static final String FILE = "rotp_twoh_block_overwrites";
    private static final String RECORDS_KEY = "records";
    private static final Factory<BlockPropertyData> FACTORY = new Factory<>(BlockPropertyData::new, BlockPropertyData::load);

    enum Property implements StringRepresentable {
        UNBREAKABLE("unbreakable"), FIREPROOF("fireproof"), NO_FALL("no_fall"),
        STASIS("stasis"), SEAL("lock");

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

    record Cell(BlockPos pos, Block block) {
        private static final Codec<Cell> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Cell::pos),
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(Cell::block)
        ).apply(instance, Cell::new));

        Cell {
            pos = pos.immutable();
        }
    }

    record Write(UUID id, UUID author, ResourceLocation operation, Property property, long souls, List<Cell> cells) {
        private static final Codec<Write> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Write::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(Write::author),
                ResourceLocation.CODEC.fieldOf("operation").forGetter(Write::operation),
                Property.CODEC.fieldOf("property").forGetter(Write::property),
                Codec.LONG.fieldOf("souls").forGetter(Write::souls),
                Cell.CODEC.listOf().fieldOf("cells").forGetter(Write::cells)
        ).apply(instance, Write::new));

        Write {
            cells = List.copyOf(cells);
        }

        int units() {
            return property == Property.SEAL ? 1 : cells.size();
        }
    }

    private record OwnerProperty(UUID author, Property property) {}

    private static final Codec<List<Write>> CODEC = Write.CODEC.listOf();
    private final Map<UUID, Write> writes = new HashMap<>();
    private final Map<Property, Map<BlockPos, CellWrite>> index = new EnumMap<>(Property.class);
    private final Map<OwnerProperty, Integer> usage = new HashMap<>();

    private record CellWrite(Write write, Block block) {}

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

    boolean contains(Property property) {
        return !index.getOrDefault(property, Map.of()).isEmpty();
    }

    boolean contains(Property property, BlockPos pos) {
        return index.getOrDefault(property, Map.of()).containsKey(pos);
    }

    @Nullable Write at(Property property, BlockPos pos, Block block) {
        var indexed = index.getOrDefault(property, Map.of()).get(pos);
        return indexed != null && indexed.block() == block ? indexed.write() : null;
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
        var positions = index.computeIfAbsent(record.property(), property -> new HashMap<>());
        for (Cell cell : record.cells()) {
            if (positions.containsKey(cell.pos())) {
                return false;
            }
        }
        for (Cell cell : record.cells()) {
            positions.put(cell.pos(), new CellWrite(record, cell.block()));
        }
        writes.put(record.id(), record);
        usage.merge(new OwnerProperty(record.author(), record.property()), record.units(), Integer::sum);
        return true;
    }

    @Nullable Write remove(UUID id) {
        Write record = writes.remove(id);
        if (record == null) {
            return null;
        }
        var positions = index.get(record.property());
        for (Cell cell : record.cells()) {
            positions.remove(cell.pos());
        }
        var owner = new OwnerProperty(record.author(), record.property());
        usage.computeIfPresent(owner, (key, count) -> count == record.units() ? null : count - record.units());
        setDirty();
        return record;
    }

    void discardCell(BlockPos pos, Block oldBlock) {
        for (Property property : Property.values()) {
            Write record = at(property, pos, oldBlock);
            if (record != null) {
                remove(record.id());
                List<Cell> remaining = record.cells().stream().filter(cell -> !cell.pos().equals(pos)).toList();
                if (!remaining.isEmpty()) {
                    insert(new Write(record.id(), record.author(), record.operation(), record.property(), record.souls(), remaining));
                }
            }
        }
    }
}
