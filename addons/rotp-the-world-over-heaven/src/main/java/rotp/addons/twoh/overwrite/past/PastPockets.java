package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * What a being wears, holds and has in its pockets, and what lies on the ground. The places go by the numbers that the game
 * gives them; the pockets of a piglin or an allay, which have none, by those of a villager.
 */
final class PastPockets {
    private static final int FIRST_POCKET = 300;

    /**
     * What has just come into somebody's bag.
     *
     * @param rest what had no room there and lies at their feet; null when all of it had
     * @param back takes all of it away again, while nobody has touched it yet
     */
    record Handed(@Nullable ItemEntity rest, Runnable back) {}

    private PastPockets() {}

    static int number(EquipmentSlot slot) {
        return slot.getIndex(switch (slot.getType()) {
            case HAND -> LivingEntity.EQUIPMENT_SLOT_OFFSET;
            case HUMANOID_ARMOR -> LivingEntity.ARMOR_SLOT_OFFSET;
            case ANIMAL_ARMOR -> LivingEntity.BODY_ARMOR_OFFSET;
        });
    }

    /** The place of one of the pockets of a creature. */
    static int pocket(int index) {
        return FIRST_POCKET + index;
    }

    static SlotAccess at(LivingEntity being, int slot) {
        SlotAccess place = being.getSlot(slot);
        int pocket = slot - FIRST_POCKET;
        return place == SlotAccess.NULL && being instanceof InventoryCarrier carrier && pocket >= 0
                && pocket < carrier.getInventory().getContainerSize() ? SlotAccess.forContainer(carrier.getInventory(), pocket) : place;
    }

    /** All places that hold something, of a player the bag first and not their chests. */
    private static List<Integer> filled(LivingEntity being) {
        var slots = new ArrayList<Integer>();
        if (being instanceof Player player) {
            for (int i = 0; i < player.getInventory().items.size(); i++) slots.add(i);
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            // What a player holds in the main hand is in their bag.
            if (slot != EquipmentSlot.MAINHAND || !(being instanceof Player)) slots.add(number(slot));
        }
        if (being instanceof InventoryCarrier carrier) {
            for (int i = 0; i < carrier.getInventory().getContainerSize(); i++) slots.add(pocket(i));
        }
        slots.removeIf(slot -> at(being, slot).get().isEmpty());
        return slots;
    }

    /** The places that hold the same, though it may be worn by now. */
    static List<Integer> holding(LivingEntity being, ItemStack wanted, boolean whole) {
        return filled(being).stream().filter(slot -> isSame(wanted, at(being, slot).get(), whole)).toList();
    }

    static int count(LivingEntity being, ItemStack wanted, boolean whole) {
        return holding(being, wanted, whole).stream().mapToInt(slot -> at(being, slot).get().getCount()).sum();
    }

    /** @param whole false when of the first one only the item is known, and not what was in or on it */
    static boolean isSame(ItemStack kept, ItemStack found, boolean whole) {
        return whole ? ItemStack.isSameItemSameComponents(unworn(kept), unworn(found)) : ItemStack.isSameItem(kept, found);
    }

    private static ItemStack unworn(ItemStack stack) {
        ItemStack plain = stack.copy();
        plain.remove(DataComponents.DAMAGE);
        return plain;
    }

    /** Takes so many of them off a being, or as many as it has. */
    static List<ItemStack> take(LivingEntity being, ItemStack wanted, int most, boolean whole) {
        var taken = new ArrayList<ItemStack>();
        int left = most;
        for (int slot : holding(being, wanted, whole)) {
            ItemStack some = left > 0 ? take(being, slot, left) : ItemStack.EMPTY;
            if (some.isEmpty()) continue;
            taken.add(some);
            left -= some.getCount();
        }
        return taken;
    }

    /** Takes so many out of one place; empty when that place does not let go of it. */
    static ItemStack take(LivingEntity being, int slot, int most) {
        SlotAccess place = at(being, slot);
        ItemStack held = place.get().copy();
        ItemStack taken = held.split(most);
        return !taken.isEmpty() && place.set(held) ? taken : ItemStack.EMPTY;
    }

    /** Into an empty place, or onto more of the same. */
    static boolean put(LivingEntity being, int slot, ItemStack stack) {
        SlotAccess place = at(being, slot);
        ItemStack held = place.get();
        if (held.isEmpty()) return place.set(stack.copy());
        int count = held.getCount() + stack.getCount();
        return ItemStack.isSameItemSameComponents(held, stack) && count <= held.getMaxStackSize() && place.set(held.copyWithCount(count));
    }

    /** Into the bag, and at their feet what has no room there. Null when another mod does not let that lie there: then nothing has moved. */
    @Nullable
    static Handed give(Player player, ItemStack stack) {
        Runnable before = asItIs(player);
        ItemStack left = stack.copy();
        player.getInventory().add(left);
        if (left.isEmpty()) return new Handed(null, before);
        ItemEntity rest = drop(player, left);
        if (rest == null) {
            before.run();
            return null;
        }
        return new Handed(rest, () -> {
            rest.discard();
            before.run();
        });
    }

    /** @return what puts everything that this player has on them back as it is now */
    static Runnable asItIs(Player player) {
        Inventory bag = player.getInventory();
        List<ItemStack> now = IntStream.range(0, bag.getContainerSize()).mapToObj(slot -> bag.getItem(slot).copy()).toList();
        return () -> {
            for (int slot = 0; slot < now.size(); slot++) {
                if (!ItemStack.matches(bag.getItem(slot), now.get(slot))) bag.setItem(slot, now.get(slot));
            }
        };
    }

    /** Lets this lie at somebody's feet. Null when another mod does not let it. */
    @Nullable
    static ItemEntity drop(Entity at, ItemStack stack) {
        var item = new ItemEntity(at.level(), at.getX(), at.getY(), at.getZ(), stack.copy());
        item.setDefaultPickUpDelay();
        return lies(item) ? item : null;
    }

    /** Brings it into its world. False when another mod does not let it lie there, but not when that puts something else in its place. */
    static boolean lies(ItemEntity item) {
        return item.level().addFreshEntity(item) || item.isRemoved();
    }

    /** This thing while it lies somewhere in a loaded world. */
    @Nullable
    static ItemEntity lying(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof ItemEntity item && item.isAlive()) return item;
        }
        return null;
    }

    /** Takes so many from a heap on the ground. */
    static ItemStack take(ItemEntity lying, int most) {
        ItemStack rest = lying.getItem().copy();
        ItemStack taken = rest.split(most);
        if (rest.isEmpty()) lying.discard();
        else lying.setItem(rest);
        return taken;
    }
}
