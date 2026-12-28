package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blocks as they were and as an act left them. Saved with one list of the states that occur.
 *
 * @param contentBytes how much the contents of all of them take in memory, as the game counts it
 */
public record PastCells(ResourceKey<Level> dimension, List<Cell> cells, int contentBytes) {
    /** About what the id of a thing takes in memory. */
    private static final int ID_BYTES = 32;

    /**
     * @param contents what the block entity held before, without it for a plain block
     * @param left what the one that came held then, without it when that was nothing
     * @param loose what fell out as the block went, by the ids of the things on the ground
     */
    public record Cell(BlockPos pos, BlockState before, BlockState after, Optional<CompoundTag> contents, Optional<CompoundTag> left,
            List<UUID> loose) {
        public Cell {
            pos = pos.immutable();
            loose = List.copyOf(loose);
        }

        /** Nothing fell out, and what came is empty. */
        public Cell(BlockPos pos, BlockState before, BlockState after, Optional<CompoundTag> contents) {
            this(pos, before, after, contents, Optional.empty(), List.of());
        }

        private int contentBytes() {
            return contents.map(CompoundTag::sizeInBytes).orElse(0) + left.map(CompoundTag::sizeInBytes).orElse(0) + loose.size() * ID_BYTES;
        }
    }

    private record Packed(ResourceKey<Level> dimension, List<BlockState> states, List<Long> places, List<Integer> before,
            List<Integer> after, Map<String, CompoundTag> contents, Map<String, CompoundTag> left, Map<String, List<UUID>> loose) {}

    private static final Codec<Packed> PACKED = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Packed::dimension),
            BlockState.CODEC.listOf().fieldOf("states").forGetter(Packed::states),
            Codec.LONG.listOf().fieldOf("places").forGetter(Packed::places),
            Codec.INT.listOf().fieldOf("before").forGetter(Packed::before),
            Codec.INT.listOf().fieldOf("after").forGetter(Packed::after),
            Codec.unboundedMap(Codec.STRING, CompoundTag.CODEC).optionalFieldOf("contents", Map.of()).forGetter(Packed::contents),
            Codec.unboundedMap(Codec.STRING, CompoundTag.CODEC).optionalFieldOf("left", Map.of()).forGetter(Packed::left),
            Codec.unboundedMap(Codec.STRING, UUIDUtil.CODEC.listOf()).optionalFieldOf("loose", Map.of()).forGetter(Packed::loose)
    ).apply(instance, Packed::new));

    static final Codec<PastCells> CODEC = PACKED.comapFlatMap(PastCells::unpack, PastCells::pack);

    public PastCells {
        cells = List.copyOf(cells);
    }

    public PastCells(ResourceKey<Level> dimension, List<Cell> cells) {
        this(dimension, cells, cells.stream().mapToInt(Cell::contentBytes).sum());
    }

    private Packed pack() {
        var states = new ArrayList<BlockState>();
        var numbers = new HashMap<BlockState, Integer>();
        var places = new ArrayList<Long>(cells.size());
        var before = new ArrayList<Integer>(cells.size());
        var after = new ArrayList<Integer>(cells.size());
        var contents = new HashMap<String, CompoundTag>();
        var left = new HashMap<String, CompoundTag>();
        var loose = new HashMap<String, List<UUID>>();
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            places.add(cell.pos().asLong());
            before.add(number(states, numbers, cell.before()));
            after.add(number(states, numbers, cell.after()));
            if (cell.contents().isPresent()) contents.put(Integer.toString(i), cell.contents().get());
            if (cell.left().isPresent()) left.put(Integer.toString(i), cell.left().get());
            if (!cell.loose().isEmpty()) loose.put(Integer.toString(i), cell.loose());
        }
        return new Packed(dimension, states, places, before, after, contents, left, loose);
    }

    private static int number(List<BlockState> states, Map<BlockState, Integer> numbers, BlockState state) {
        return numbers.computeIfAbsent(state, added -> {
            states.add(added);
            return states.size() - 1;
        });
    }

    private static DataResult<PastCells> unpack(Packed packed) {
        int count = packed.places().size();
        if (packed.before().size() != count || packed.after().size() != count) {
            return DataResult.error(() -> "Blocks of a past act do not match in number");
        }
        var cells = new ArrayList<Cell>(count);
        for (int i = 0; i < count; i++) {
            int before = packed.before().get(i);
            int after = packed.after().get(i);
            if (before < 0 || after < 0 || before >= packed.states().size() || after >= packed.states().size()) {
                return DataResult.error(() -> "A block of a past act has no state");
            }
            String key = Integer.toString(i);
            cells.add(new Cell(BlockPos.of(packed.places().get(i)), packed.states().get(before), packed.states().get(after),
                    Optional.ofNullable(packed.contents().get(key)), Optional.ofNullable(packed.left().get(key)),
                    packed.loose().getOrDefault(key, List.of())));
        }
        return DataResult.success(new PastCells(packed.dimension(), cells));
    }

    int count() {
        return cells.size();
    }

    boolean has(BlockPos place) {
        return cells.stream().anyMatch(cell -> cell.pos().equals(place));
    }

    /** Where what came held something. */
    List<BlockPos> filled() {
        return cells.stream().filter(cell -> cell.left().isPresent()).map(Cell::pos).toList();
    }

    PastCells without(Set<BlockPos> places) {
        return places.isEmpty() ? this : new PastCells(dimension, cells.stream().filter(cell -> !places.contains(cell.pos())).toList());
    }

    /** One act that went on: a place that changed twice keeps how it was at first and how it is now. */
    PastCells and(PastCells later) {
        var merged = new java.util.LinkedHashMap<BlockPos, Cell>();
        for (Cell cell : cells) merged.put(cell.pos(), cell);
        for (Cell cell : later.cells) {
            Cell first = merged.get(cell.pos());
            merged.put(cell.pos(), first == null ? cell
                    : new Cell(cell.pos(), first.before(), cell.after(), first.contents(), cell.left(), first.loose()));
        }
        merged.values().removeIf(cell -> cell.before() == cell.after());
        return new PastCells(dimension, List.copyOf(merged.values()));
    }
}
