package rotp.addons.maidinheaven.backpack;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.init.ModItems;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * The maid's disc backpack and her Stand-fight switch, in her persistent entity data under {@link #KEY}: saved with her,
 * carried in her photo, never sent to any client, kept if the add-on is removed. No cap; a page reads only its own
 * entries. Server side.
 * <pre>{ v: 1, fight: 0b, discs: [ { id: UUID, item: ItemStack, from: UUID?, t: long } ] }</pre>
 */
public final class DiscBackpack {
    public static final String KEY = "rotp_maid_in_heaven";
    public static final int VERSION = 1;
    /** Seven rows fit TLM's content area under the page header. */
    public static final int PAGE_SIZE = 7;

    private static final String DISCS = "discs";
    private static final String FIGHT = "fight";

    /** One disc. {@code from} is the player whose Stand MiH extracted onto it, absent for a deposit. */
    public record Entry(UUID id, ItemStack disc, @Nullable UUID from, long time) {}

    private DiscBackpack() {}

    /** A core Stand disc with a Stand on it: the only thing the backpack takes. */
    public static boolean isStandDisc(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ModItems.STAND_DISC.get()) && StandDiscItem.getStandInstance(stack) != null;
    }

    @Nullable
    public static StandInstance standOf(ItemStack disc) {
        return StandDiscItem.getStandInstance(disc);
    }

    public static int size(Entity maid) {
        CompoundTag data = existing(maid);
        return data != null ? data.getList(DISCS, Tag.TAG_COMPOUND).size() : 0;
    }

    public static int pages(Entity maid) {
        return Math.max(1, (size(maid) + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    public static boolean fight(Entity maid) {
        CompoundTag data = existing(maid);
        return data != null && data.getBoolean(FIGHT);
    }

    public static void setFight(Entity maid, boolean fight) {
        data(maid).putBoolean(FIGHT, fight);
    }

    /** Appends one disc (a copy of one item) at the end and returns its entry. */
    public static Entry add(Entity maid, ItemStack disc, @Nullable UUID from) {
        Entry entry = new Entry(UUID.randomUUID(), disc.copyWithCount(1), from, maid.level().getGameTime());
        list(maid).add(write(entry, maid.registryAccess()));
        return entry;
    }

    public static Optional<Entry> get(Entity maid, int index) {
        CompoundTag data = existing(maid);
        ListTag discs = data != null ? data.getList(DISCS, Tag.TAG_COMPOUND) : new ListTag();
        return index >= 0 && index < discs.size()
                ? Optional.of(read(discs.getCompound(index), maid.registryAccess())) : Optional.empty();
    }

    public static Optional<Entry> find(Entity maid, UUID id) {
        CompoundTag data = existing(maid);
        if (data == null) {
            return Optional.empty();
        }
        ListTag discs = data.getList(DISCS, Tag.TAG_COMPOUND);
        for (int i = 0; i < discs.size(); i++) {
            CompoundTag tag = discs.getCompound(i);
            if (tag.hasUUID("id") && tag.getUUID("id").equals(id)) {
                return Optional.of(read(tag, maid.registryAccess()));
            }
        }
        return Optional.empty();
    }

    public static Optional<Entry> remove(Entity maid, UUID id) {
        CompoundTag data = existing(maid);
        if (data == null) {
            return Optional.empty();
        }
        ListTag discs = data.getList(DISCS, Tag.TAG_COMPOUND);
        for (int i = 0; i < discs.size(); i++) {
            CompoundTag tag = discs.getCompound(i);
            if (tag.hasUUID("id") && tag.getUUID("id").equals(id)) {
                discs.remove(i);
                return Optional.of(read(tag, maid.registryAccess()));
            }
        }
        return Optional.empty();
    }

    /** Makes an existing entry first, keeping its original id, item and provenance. */
    public static boolean moveToFront(Entity maid, int index) {
        CompoundTag data = existing(maid);
        if (data == null || index <= 0) {
            return false;
        }
        ListTag discs = data.getList(DISCS, Tag.TAG_COMPOUND);
        if (index >= discs.size()) {
            return false;
        }
        discs.add(0, discs.remove(index));
        return true;
    }

    /** The entries of one page (0-based), front first. */
    public static List<Entry> page(Entity maid, int page) {
        List<Entry> entries = new ArrayList<>();
        CompoundTag data = existing(maid);
        if (data == null || page < 0) {
            return entries;
        }
        ListTag discs = data.getList(DISCS, Tag.TAG_COMPOUND);
        for (int i = page * PAGE_SIZE; i < Math.min(discs.size(), (page + 1) * PAGE_SIZE); i++) {
            entries.add(read(discs.getCompound(i), maid.registryAccess()));
        }
        return entries;
    }

    /** The first {@code count} entries (her front discs). */
    public static List<Entry> front(Entity maid, int count) {
        List<Entry> entries = new ArrayList<>();
        CompoundTag data = existing(maid);
        if (data == null) {
            return entries;
        }
        ListTag discs = data.getList(DISCS, Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(count, discs.size()); i++) {
            entries.add(read(discs.getCompound(i), maid.registryAccess()));
        }
        return entries;
    }

    /** Takes every disc out of her data (her death); the switch stays. */
    public static List<ItemStack> takeAll(Entity maid) {
        List<ItemStack> discs = new ArrayList<>();
        CompoundTag data = existing(maid);
        if (data == null) {
            return discs;
        }
        ListTag list = data.getList(DISCS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ItemStack disc = read(list.getCompound(i), maid.registryAccess()).disc();
            if (!disc.isEmpty()) {
                discs.add(disc);
            }
        }
        data.remove(DISCS);
        return discs;
    }

    @Nullable
    private static CompoundTag existing(Entity maid) {
        CompoundTag persistent = maid.getPersistentData();
        return persistent.contains(KEY, Tag.TAG_COMPOUND) ? persistent.getCompound(KEY) : null;
    }

    private static CompoundTag data(Entity maid) {
        CompoundTag persistent = maid.getPersistentData();
        if (!persistent.contains(KEY, Tag.TAG_COMPOUND)) {
            CompoundTag fresh = new CompoundTag();
            fresh.putInt("v", VERSION);
            persistent.put(KEY, fresh);
        }
        return persistent.getCompound(KEY);
    }

    private static ListTag list(Entity maid) {
        CompoundTag data = data(maid);
        if (!data.contains(DISCS, Tag.TAG_LIST)) {
            data.put(DISCS, new ListTag());
        }
        return data.getList(DISCS, Tag.TAG_COMPOUND);
    }

    private static CompoundTag write(Entry entry, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", entry.id());
        tag.put("item", entry.disc().save(registries));
        if (entry.from() != null) {
            tag.putUUID("from", entry.from());
        }
        tag.putLong("t", entry.time());
        return tag;
    }

    private static Entry read(CompoundTag tag, HolderLookup.Provider registries) {
        // an entry edited by hand without its id still gets a stable one
        UUID id = tag.hasUUID("id") ? tag.getUUID("id")
                : UUID.nameUUIDFromBytes(tag.toString().getBytes(StandardCharsets.UTF_8));
        ItemStack disc = ItemStack.parseOptional(registries, tag.getCompound("item"));
        return new Entry(id, disc, tag.hasUUID("from") ? tag.getUUID("from") : null, tag.getLong("t"));
    }
}
