package rotp.addons.twoh.overwrite.undo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** What a block or a thing holds, read from its saved data: that asks nobody and opens no loot chest. */
public final class Contents {
    /** Its loot is made when somebody opens it, so nobody can know yet. */
    public static final int UNOPENED = -1;
    /** What every block entity saves, with nothing of its own. */
    private static final Set<String> BARE = Set.of("id", "x", "y", "z", "keepPacked");

    private Contents() {}

    /** How many items it holds. A stack inside another stack belongs to that one and is not counted. */
    public static int count(@Nullable CompoundTag saved) {
        if (saved == null) return 0;
        if (saved.contains("LootTable", Tag.TAG_STRING)) return UNOPENED;
        return items(saved).stream().mapToInt(stack -> stack.getInt("count")).sum();
    }

    /** The saved stacks in it, each with its id and count, but for those inside another stack. */
    public static List<CompoundTag> items(CompoundTag saved) {
        var items = new ArrayList<CompoundTag>();
        for (String key : saved.getAllKeys()) collect(saved.get(key), items);
        return items;
    }

    /**
     * Writes these values into what the block there saves of itself, and gives back those they replace; null when it saves
     * nothing. The holder stays the same one: whoever has it open goes on seeing it.
     */
    static @Nullable CompoundTag exchange(ServerLevel level, BlockPos pos, CompoundTag values) {
        var holder = level.getBlockEntity(pos);
        if (holder == null) return null;
        var saved = holder.saveCustomOnly(level.registryAccess());
        var replaced = new CompoundTag();
        for (String key : values.getAllKeys()) {
            if (saved.contains(key)) replaced.put(key, saved.get(key));
        }
        holder.loadCustomOnly(saved.merge(values), level.registryAccess());
        holder.setChanged();
        return replaced;
    }

    /** Two amounts as one. */
    public static int plus(int one, int other) {
        return one == UNOPENED || other == UNOPENED ? UNOPENED : one + other;
    }

    /** Whether a block is all there is: no contents, text, pattern or setting would be lost with it. */
    static boolean bare(@Nullable CompoundTag blockEntity) {
        return blockEntity == null || BARE.containsAll(blockEntity.getAllKeys());
    }

    private static void collect(Tag tag, List<CompoundTag> items) {
        if (tag instanceof ListTag list) {
            for (Tag entry : list) collect(entry, items);
        } else if (tag instanceof CompoundTag compound) {
            if (compound.contains("id", Tag.TAG_STRING) && compound.contains("count", Tag.TAG_ANY_NUMERIC)) {
                var id = ResourceLocation.tryParse(compound.getString("id"));
                if (id != null && BuiltInRegistries.ITEM.containsKey(id)) items.add(compound);
            } else {
                for (String key : compound.getAllKeys()) collect(compound.get(key), items);
            }
        }
    }
}
