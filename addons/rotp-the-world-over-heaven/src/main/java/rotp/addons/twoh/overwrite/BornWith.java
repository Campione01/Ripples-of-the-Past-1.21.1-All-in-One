package rotp.addons.twoh.overwrite;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.overwrite.undo.Contents;

/**
 * What a made body came into the world with. Nobody gave it these items, so nobody gets them when the body goes; what it was
 * given since stays behind. Server side.
 */
public final class BornWith {
    private static final String KEY = "rotp_twoh:born_with";
    private static final String ITEM = "item";
    private static final String COMPONENTS = "components";
    private static final String AMOUNT = "amount";
    /** What a merchant sells is nobody's before it is bought. */
    private static final String WARES = "Offers";
    private static final String DAMAGE = "minecraft:damage";

    /** An item however worn it is. */
    private record Kind(String item, CompoundTag components) {
        static Kind of(CompoundTag savedStack) {
            CompoundTag components = savedStack.getCompound(COMPONENTS).copy();
            components.remove(DAMAGE);
            return new Kind(savedStack.getString("id"), components);
        }
    }

    private final Map<Kind, Integer> own = new HashMap<>();

    private BornWith() {}

    /** Notes all that the body holds now as its own. */
    public static void mark(LivingEntity body) {
        var born = new BornWith();
        Contents.items(saved(body)).forEach(stack -> born.own.merge(Kind.of(stack), stack.getInt("count"), Integer::sum));
        if (born.own.isEmpty()) return;
        var list = new ListTag();
        born.own.forEach((kind, amount) -> {
            var entry = new CompoundTag();
            entry.putString(ITEM, kind.item());
            entry.put(COMPONENTS, kind.components());
            entry.putInt(AMOUNT, amount);
            list.add(entry);
        });
        body.getPersistentData().put(KEY, list);
    }

    /** What is its own; nothing for a body that no change of form made. Each {@link #given} takes from it. */
    public static BornWith of(LivingEntity body) {
        var born = new BornWith();
        for (Tag tag : body.getPersistentData().getList(KEY, Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            born.own.put(new Kind(entry.getString(ITEM), entry.getCompound(COMPONENTS)), entry.getInt(AMOUNT));
        }
        return born;
    }

    /** Whether the body holds anything that it was given. */
    public static boolean holdsGiven(LivingEntity body) {
        var born = of(body);
        return Contents.items(saved(body)).stream().anyMatch(stack -> born.given(stack) > 0);
    }

    /** @return how many items of this stack are not its own; 0 for an empty one */
    public int given(ItemStack stack, HolderLookup.Provider registries) {
        return stack.isEmpty() ? 0 : own.isEmpty() ? stack.getCount() : given((CompoundTag) stack.save(registries));
    }

    private int given(CompoundTag savedStack) {
        int count = savedStack.getInt("count");
        var kind = Kind.of(savedStack);
        int mine = Math.min(count, own.getOrDefault(kind, 0));
        if (mine > 0) own.merge(kind, -mine, Integer::sum);
        return count - mine;
    }

    private static CompoundTag saved(LivingEntity body) {
        var saved = body.saveWithoutId(new CompoundTag());
        saved.remove(WARES);
        return saved;
    }
}
