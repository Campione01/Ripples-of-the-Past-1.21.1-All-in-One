package rotp.addons.twoh.overwrite.blockstate;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * Something a block says of itself just now that there is a plain word for: whether it is open, lit, ripe, which way it
 * faces. Read from the game's own names of properties, so a block of another mod that uses them tells it too. A property
 * that nothing here reads stays hidden, and so does a fact on the blocks of its tag {@code overwrite/untold/<fact>}.
 * Works on either side.
 */
public enum BlockFact {
    OPEN(List.of(either("open")), "open", "shut"),
    LIT(List.of(either("lit")), "lit", "dark"),
    RIPE(List.of(either("berries"), share("age")), "ripe", "nearly_ripe", "half_grown", "sprouting", "sown"),
    HATCH(List.of(steps("hatch")), "hatching", "cracked", "whole"),
    FULL(List.of(share("level"), share("honey_level"), share("charges")), "full", "mostly", "half", "little", "empty"),
    COUNT(List.of(count("layers"), count("candles"), count("pickles"), count("eggs"), count("flower_amount"), rest("bites")),
            "eight", "seven", "six", "five", "four", "three", "two", "one"),
    FACING(List.of(name("facing"), named("axis", Map.of("z", "north", "x", "east", "y", "up")),
            named("rotation", Map.of("8", "north", "12", "east", "0", "south", "4", "west")), front("orientation")),
            "north", "east", "south", "west", "up", "down"),
    POWER(List.of(either("powered"), any("power")), "on", "off"),
    WET(List.of(whole("moisture"), either("waterlogged")), "wet", "dry"),
    HALF(List.of(name("half"), name("type"), either("hanging")), "top", "bottom");

    /** For each of the five words of an amount: up to which share of the most there can be it is told, and near which share it is written. */
    private static final double[][] SHARES = {{1, 1}, {0.99, 0.75}, {0.65, 0.5}, {0.35, 0.25}, {0, 0}};

    /** The game's own halves: how they stand to each other is known. */
    private static final Set<Property<?>> HALVES =
            Set.of(BlockStateProperties.BED_PART, BlockStateProperties.DOUBLE_BLOCK_HALF, BlockStateProperties.HALF);

    /** The word for a value, and how far the value is from what the word means: a word is written as the nearest. */
    private record Said(String word, double off) {}

    private interface Reader {
        /** Null for a value without a word. {@code number} and {@code most} are -1 where the property is no number. */
        @Nullable
        Said say(List<String> words, String value, int number, int most);
    }

    private record Source(String property, Reader reader) {
        private <T extends Comparable<T>> @Nullable Said say(List<String> words, Property<T> property, T value) {
            return property instanceof IntegerProperty numbers
                    ? reader.say(words, property.getName(value), (Integer) value, Collections.max(numbers.getPossibleValues()))
                    : reader.say(words, property.getName(value), -1, -1);
        }

        private <T extends Comparable<T>> @Nullable BlockState write(List<String> words, BlockState state, Property<T> property,
                String word) {
            return property.getAllValues().map(Property.Value::value)
                    .filter(value -> say(words, property, value) instanceof Said said && said.word().equals(word))
                    .min(Comparator.comparingDouble(value -> Objects.requireNonNull(say(words, property, value)).off()))
                    .map(value -> state.setValue(property, value)).orElse(null);
        }
    }

    private final List<Source> sources;
    private final List<String> words;
    private final TagKey<Block> untold;

    BlockFact(List<Source> sources, String... words) {
        this.sources = sources;
        this.words = List.of(words);
        untold = TagKey.create(Registries.BLOCK, TheWorldOverHeavenAddon.id("overwrite/untold/" + id()));
    }

    // ---------------------------------------------------------------------------------------------- the properties
    private static Source either(String property) {
        return new Source(property, (words, value, number, most) -> switch (value) {
            case "true" -> new Said(words.getFirst(), 0);
            case "false" -> new Said(words.getLast(), 0);
            default -> null;
        });
    }

    private static Source name(String property) {
        return new Source(property, (words, value, number, most) -> words.contains(value) ? new Said(value, 0) : null);
    }

    private static Source named(String property, Map<String, String> names) {
        return new Source(property, (words, value, number, most) ->
                names.containsKey(value) ? new Said(names.get(value), 0) : null);
    }

    /** The way the front looks, of a value that also names its top. */
    private static Source front(String property) {
        return new Source(property, (words, value, number, most) -> {
            String front = value.substring(0, Math.max(0, value.indexOf('_')));
            return words.contains(front) ? new Said(front, 0) : null;
        });
    }

    /** A part of the most there can be, in five words. */
    private static Source share(String property) {
        return new Source(property, (words, value, number, most) -> {
            if (most <= 0) return null;
            double share = (double) number / most;
            int place = 0;
            while (place + 1 < SHARES.length && share <= SHARES[place + 1][0]) place++;
            return new Said(words.get(place), Math.abs(share - SHARES[place][1]));
        });
    }

    /** One word for each number, the first for the highest. */
    private static Source steps(String property) {
        return new Source(property, (words, value, number, most) ->
                most == words.size() - 1 ? new Said(words.get(most - number), 0) : null);
    }

    private static Source count(String property) {
        return new Source(property, (words, value, number, most) -> counted(words, number));
    }

    /** As many as are left, where the number says how many are gone and the last one never is. */
    private static Source rest(String property) {
        return new Source(property, (words, value, number, most) -> most < 0 ? null : counted(words, most + 1 - number));
    }

    private static @Nullable Said counted(List<String> words, int count) {
        return count < 1 || count > words.size() ? null : new Said(words.get(words.size() - count), 0);
    }

    /** The first word at the highest number alone, else the last one, written as the lowest. */
    private static Source whole(String property) {
        return new Source(property, (words, value, number, most) -> most <= 0 ? null
                : number == most ? new Said(words.getFirst(), 0) : new Said(words.getLast(), number));
    }

    /** The first word at any number but 0, written as the highest. */
    private static Source any(String property) {
        return new Source(property, (words, value, number, most) -> most <= 0 ? null
                : number > 0 ? new Said(words.getFirst(), most - number) : new Said(words.getLast(), 0));
    }

    // ---------------------------------------------------------------------------------------------- the words
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The path of this module's own operation that writes it. */
    public String operation() {
        return "block_" + id();
    }

    /** What it can be on one block or another, from the most to the least. */
    public List<String> words() {
        return words;
    }

    /** The fact that all these are words of; null when there is none. */
    public static @Nullable BlockFact of(List<String> words) {
        for (var fact : values()) {
            if (!words.isEmpty() && fact.words.containsAll(words)) return fact;
        }
        return null;
    }

    /** The game's own name of the property that the block says it with; null when it says nothing of it. */
    public @Nullable String property(BlockState state) {
        var source = source(state);
        return source == null ? null : source.property();
    }

    /** What the block says of it now; null when it says nothing of it, or stands between two of its words. */
    public @Nullable String now(BlockState state) {
        var source = source(state);
        return source == null ? null : said(state, source, property(state, source));
    }

    /** The words that can be true of the block, the present one among them; empty when it says nothing of it. */
    public List<String> choices(BlockState state) {
        return words.stream().filter(word -> with(state, word) != null).toList();
    }

    /** The block with this word true of it: the same state when it is already, null when it cannot be. */
    public @Nullable BlockState with(BlockState state, String word) {
        var source = source(state);
        if (source == null) return null;
        String now = now(state);
        if (word.equals(now)) return state;
        if (switch (this) {
            case LIT -> word.equals("lit") && drowned(state);
            case WET -> word.equals("wet") && state.getBlock() instanceof LiquidBlockContainer holder
                    && !holder.canPlaceLiquid(null, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, state, Fluids.WATER);
            // the other half would have to stand in another cell
            case FACING -> joined(state) && !word.equals(opposite(now));
            default -> false;
        }) return null;
        var next = source.write(words, state, property(state, source), turned(state, source, word));
        if (next == null) return null;
        if (this == FACING && joined(state)) {
            return state.hasProperty(BlockStateProperties.BED_PART)
                    ? next.setValue(BlockStateProperties.BED_PART,
                            state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD ? BedPart.FOOT : BedPart.HEAD)
                    : next.setValue(ChestBlock.TYPE, state.getValue(ChestBlock.TYPE).getOpposite());
        }
        return this == WET && drowned(next) && is(next, BlockStateProperties.LIT)
                ? next.setValue(BlockStateProperties.LIT, false) : next;
    }

    private @Nullable Source source(BlockState state) {
        if (!tells(state)) return null;
        for (var source : sources) {
            var property = property(state, source);
            // something turned askew can still be set straight
            if (property != null && (said(state, source, property) != null || this == FACING)) return source;
        }
        return null;
    }

    private boolean tells(BlockState state) {
        var block = state.getBlock();
        return !state.is(untold) && switch (this) {
            // other blocks count their height or the time until they go out as an age
            case RIPE -> state.hasProperty(BlockStateProperties.BERRIES) || block instanceof CocoaBlock || state.is(BlockTags.CROPS)
                    || block instanceof BushBlock && !(block instanceof MangrovePropaguleBlock
                            && !state.getValue(MangrovePropaguleBlock.HANGING));
            case FULL -> !(block instanceof LiquidBlock);
            // a piston that is out has its head in the next cell
            case FACING -> !is(state, BlockStateProperties.EXTENDED) && !piece(state);
            // what opens by a signal only follows it
            case POWER -> !state.hasProperty(BlockStateProperties.OPEN);
            default -> true;
        };
    }

    private static @Nullable Property<?> property(BlockState state, Source source) {
        return state.getBlock().getStateDefinition().getProperty(source.property());
    }

    private <T extends Comparable<T>> @Nullable String said(BlockState state, Source source, Property<T> property) {
        var said = source.say(words, property, state.getValue(property));
        return said == null ? null : turned(state, source, said.word());
    }

    /** A skull looks the other way than a sign or a banner with the same rotation. */
    private static String turned(BlockState state, Source source, String word) {
        return state.getBlock() instanceof SkullBlock && source.property().equals("rotation") ? opposite(word) : word;
    }

    private static @Nullable String opposite(@Nullable String way) {
        var direction = way == null ? null : Direction.byName(way);
        return direction == null ? null : direction.getOpposite().getName();
    }

    /** Half of a bed, or of two chests in one. */
    private static boolean joined(BlockState state) {
        return state.hasProperty(BlockStateProperties.BED_PART)
                || state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
    }

    /** One piece of a larger thing whose shape is not known here: turned by itself it would come apart. */
    private static boolean piece(BlockState state) {
        return state.getProperties().stream().anyMatch(property -> !HALVES.contains(property)
                && (property.getName().endsWith("part") || property.getName().endsWith("half")));
    }

    /** Water puts out what burns with an open flame. */
    private static boolean drowned(BlockState state) {
        return is(state, BlockStateProperties.WATERLOGGED) && (state.is(BlockTags.CANDLES) || state.is(BlockTags.CAMPFIRES));
    }

    private static boolean is(BlockState state, BooleanProperty property) {
        return state.hasProperty(property) && state.getValue(property);
    }
}
