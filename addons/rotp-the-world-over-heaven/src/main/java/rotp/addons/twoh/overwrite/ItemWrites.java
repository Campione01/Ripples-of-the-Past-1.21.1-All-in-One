package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * What an author wrote on a stack, each with what was there before his first write; it travels with the stack. Granted
 * effects and "never consumed" keep the same in components of their own.
 */
public record ItemWrites(List<Write> writes) {
    private static final int VERSION = 1;
    static final Codec<ItemWrites> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("version", VERSION).forGetter(writes -> VERSION),
            Write.CODEC.listOf().fieldOf("writes").forGetter(ItemWrites::writes)
    ).apply(instance, (version, writes) -> new ItemWrites(writes)));

    /** Stacks written on alike must still go together, so of all this only the author sets two apart. */
    public record Origin(UUID id, UUID author, long created) {
        static final Codec<Origin> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Origin::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(Origin::author),
                Codec.LONG.fieldOf("created").forGetter(Origin::created)
        ).apply(instance, Origin::new));

        @Override
        public boolean equals(Object other) {
            return other instanceof Origin origin && author.equals(origin.author);
        }

        @Override
        public int hashCode() {
            return author.hashCode();
        }
    }

    /**
     * {@code option} is the enchantment; the numbers are its level, the maximum durability or 0 and 1.
     *
     * @param arena the arena of the Dark Dimension that it ends with; empty for one that lasts
     */
    public record Write(ResourceLocation operation, String option, int before, int written, Origin origin, Optional<UUID> arena) {
        private static final Codec<Write> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("operation").forGetter(Write::operation),
                Codec.STRING.optionalFieldOf("option", "").forGetter(Write::option),
                Codec.INT.fieldOf("before").forGetter(Write::before),
                Codec.INT.fieldOf("written").forGetter(Write::written),
                Origin.CODEC.fieldOf("origin").forGetter(Write::origin),
                UUIDUtil.CODEC.optionalFieldOf("arena").forGetter(Write::arena)
        ).apply(instance, Write::new));

        private boolean of(ResourceLocation operation, String option) {
            return this.operation.equals(operation) && this.option.equals(option);
        }
    }

    public ItemWrites {
        writes = List.copyOf(writes);
    }

    public static List<Write> on(ItemStack stack) {
        var writes = stack.get(ItemGrantComponents.WRITES.get());
        return writes == null ? List.of() : writes.writes();
    }

    /** The newest of its kind: what ends with an arena is written over what lasts. */
    public static @Nullable Write find(ItemStack stack, ResourceLocation operation, String option) {
        return on(stack).stream().filter(write -> write.of(operation, option)).reduce((older, newer) -> newer).orElse(null);
    }

    /**
     * Puts this write in place of the one of its kind; one that ends with an arena leaves one that lasts under it. A write that
     * only leads back to what was there leaves nothing.
     */
    public static void put(ItemStack stack, Write write) {
        var writes = new ArrayList<>(on(stack));
        writes.removeIf(kept -> kept.of(write.operation(), write.option())
                && (write.arena().isEmpty() || kept.arena().equals(write.arena())));
        if (write.written() != write.before()) writes.add(write);
        set(stack, writes);
    }

    public static void drop(ItemStack stack, Write write) {
        var writes = new ArrayList<>(on(stack));
        if (writes.remove(write)) set(stack, writes);
    }

    private static void set(ItemStack stack, List<Write> writes) {
        if (writes.isEmpty()) {
            stack.remove(ItemGrantComponents.WRITES.get());
        } else {
            stack.set(ItemGrantComponents.WRITES.get(), new ItemWrites(writes));
        }
    }
}
