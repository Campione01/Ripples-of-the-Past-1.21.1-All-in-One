package rotp.addons.twoh.overwrite;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * What of a stack ends with an arena of the Dark Dimension: the stack itself, if it was made in there, or what was written on its
 * components, of which this keeps what they were before. Numbers keep that in {@link ItemWrites}. Server side.
 *
 * @param made    the stack goes
 * @param covered for each kind of overwrite that ends what the stack itself had said of its components before; what is left out
 *                was as its item has it
 */
public record ArenaHold(UUID arena, boolean made, Map<Kind, DataComponentPatch> covered) {
    static final Codec<ArenaHold> CODEC = RecordCodecBuilder.create(hold -> hold.group(
            UUIDUtil.CODEC.fieldOf("arena").forGetter(ArenaHold::arena),
            Codec.BOOL.optionalFieldOf("made", false).forGetter(ArenaHold::made),
            Codec.unboundedMap(Kind.CODEC, DataComponentPatch.CODEC).optionalFieldOf("covered", Map.of()).forGetter(ArenaHold::covered)
    ).apply(hold, ArenaHold::new));

    /** Components that belong to one overwrite. */
    public enum Kind implements StringRepresentable {
        EFFECTS("effects"), NEVER_CONSUMED("never_consumed"), LOOK("look");

        private static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        private List<DataComponentType<?>> types() {
            return switch (this) {
                // A meal changes what the food or the drink does.
                case EFFECTS -> List.of(ItemGrantComponents.AURA.get(), ItemGrantComponents.MEAL.get(), DataComponents.FOOD,
                        DataComponents.POTION_CONTENTS);
                case NEVER_CONSUMED -> List.of(NeverConsumed.TYPE.get());
                case LOOK -> List.of(ItemGrantComponents.LOOK.get());
            };
        }

        private DataComponentPatch on(ItemStack stack) {
            var types = types();
            return stack.getComponentsPatch().forget(type -> !types.contains(type));
        }
    }

    public ArenaHold {
        covered = Map.copyOf(covered);
    }

    /** The stack was made in this arena and ends with it. */
    public static void make(ItemStack stack, UUID arena) {
        stack.set(ItemGrantComponents.ARENA.get(), new ArenaHold(arena, true, Map.of()));
    }

    /**
     * What was made of these stacks, or is left of one, ends with their arena if all of them do. With one among them that does not
     * it lasts, so that nobody loses a thing of his own by it.
     *
     * @param product changed in place
     * @param parts   an empty one is no part of it
     */
    public static void madeOf(ItemStack product, List<ItemStack> parts) {
        if (product.isEmpty()) return;
        var used = parts.stream().filter(part -> !part.isEmpty()).toList();
        boolean ends = !used.isEmpty() && used.stream().allMatch(part -> madeIn(part) != null);
        // Some products are one of the parts with something new on it, and have its hold.
        var hold = product.get(ItemGrantComponents.ARENA.get());
        if (!ends && hold == null) return;
        put(product, new ArenaHold(ends ? madeIn(used.getFirst()) : hold.arena, ends, hold == null ? Map.of() : hold.covered));
    }

    /**
     * What was just written on a stack ends with this arena.
     *
     * @param was the stack before
     */
    public static void cover(ItemStack was, ItemStack stack, Kind kind, UUID arena) {
        var hold = was.get(ItemGrantComponents.ARENA.get());
        var covered = new EnumMap<Kind, DataComponentPatch>(Kind.class);
        if (hold != null) covered.putAll(hold.covered);
        covered.putIfAbsent(kind, kind.on(was));
        if (covered.get(kind).equals(kind.on(stack))) covered.remove(kind);
        put(stack, new ArenaHold(arena, hold != null && hold.made, covered));
    }

    /** Whether an overwrite of this kind on the stack ends with an arena. */
    public static boolean covers(ItemStack stack, Kind kind) {
        var hold = stack.get(ItemGrantComponents.ARENA.get());
        return hold != null && hold.covered.containsKey(kind);
    }

    /**
     * Gives the stack back what an overwrite of this kind has covered until its arena ends.
     *
     * @return whether there was one
     */
    public static boolean takeOff(ItemStack stack, Kind kind) {
        if (!covers(stack, kind)) return false;
        var before = stack.get(ItemGrantComponents.ARENA.get()).covered.get(kind);
        kind.types().forEach(type -> giveBack(stack, type, before));
        forget(stack, kind);
        return true;
    }

    /** For a copy that is to be without this kind of overwrite and has nothing to get back. */
    public static void forget(ItemStack copy, Kind kind) {
        if (!covers(copy, kind)) return;
        var hold = copy.get(ItemGrantComponents.ARENA.get());
        var covered = new EnumMap<>(hold.covered);
        covered.remove(kind);
        put(copy, new ArenaHold(hold.arena, hold.made, covered));
    }

    /**
     * Gives the stack back all that was covered until an arena that is over.
     *
     * @return whether there was anything
     */
    public static boolean takeOffWhenOver(ItemStack stack, Predicate<UUID> over) {
        var hold = stack.get(ItemGrantComponents.ARENA.get());
        if (hold == null || hold.covered.isEmpty() || !over.test(hold.arena)) return false;
        hold.covered.keySet().forEach(kind -> takeOff(stack, kind));
        return true;
    }

    /** The arena in which the stack was made and with which it goes; null for any other. */
    @Nullable
    public static UUID madeIn(ItemStack stack) {
        var hold = stack.get(ItemGrantComponents.ARENA.get());
        return hold == null || !hold.made ? null : hold.arena;
    }

    /** Whether the stack was made in an arena that is over. */
    public static boolean isGone(ItemStack stack, Predicate<UUID> over) {
        var arena = madeIn(stack);
        return arena != null && over.test(arena);
    }

    private static void put(ItemStack stack, ArenaHold hold) {
        if (hold.made || !hold.covered.isEmpty()) stack.set(ItemGrantComponents.ARENA.get(), hold);
        else stack.remove(ItemGrantComponents.ARENA.get());
    }

    private static <T> void giveBack(ItemStack stack, DataComponentType<T> type, DataComponentPatch before) {
        var value = before.get(type);
        if (value == null) {
            // Setting the item's own value clears what the stack says of it.
            stack.set(type, stack.getPrototype().get(type));
        } else if (value.isPresent()) {
            stack.set(type, value.get());
        } else {
            stack.remove(type);
        }
    }
}
