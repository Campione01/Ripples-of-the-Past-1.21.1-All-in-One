package rotp.addons.bastet.magnet;

import java.util.List;
import java.util.Set;

import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;

/**
 * The dropped things on the server that a magnetized creature holds or has held, so that nobody has to go through all entities
 * to find that there is none. What says so is the owner written on the thing itself, which is saved with it.
 */
public final class HeldItems {
    private static final Set<ItemEntity> ITEMS = new ReferenceLinkedOpenHashSet<>();

    private HeldItems() {}

    /** A creature has just drawn this. A thing in no level, such as a copy made to look ahead, is not meant. */
    static void drawn(ItemEntity item) {
        if (item.isAddedToLevel()) ITEMS.add(item);
    }

    /** A thing comes into a level, new or loaded with its chunk, or has gone back in time. */
    public static void look(ItemEntity item) {
        if (isHeld(item)) ITEMS.add(item);
    }

    /** Those of this level that can be reached now. A list of its own: letting go changes the set. */
    public static List<ItemEntity> in(ServerLevel level) {
        if (ITEMS.isEmpty()) return List.of();
        ITEMS.removeIf(item -> item.isRemoved() || !isHeld(item));
        return ITEMS.stream().filter(item -> item.level() == level && level.getEntity(item.getId()) == item).toList();
    }

    static void clear() {
        ITEMS.clear();
    }

    private static boolean isHeld(ItemEntity item) {
        return item.getPersistentData().hasUUID(MagnetForceHandler.ITEM_OWNER_TAG);
    }
}
