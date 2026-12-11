package rotp.addons.twoh.overwrite.revive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** Transient pre-drop inventory. Only the holder/slot ids and actual item entities are persisted. */
final class DeathPossessions {
    private static final int HOLDER_SHIFT = 28;
    private static final int INDEX_MASK = (1 << HOLDER_SHIFT) - 1;
    private static final int EQUIPMENT = 0;
    private static final int PLAYER = 1;
    private static final int INVENTORY_CARRIER = 2;
    private static final int ENTITY_ITEM_HANDLER = 3;
    private static final EquipmentSlot[] EQUIPMENT_SLOTS = EquipmentSlot.values();

    private record Possession(int slot, ItemStack original, ItemStack beforeDeath) {}

    private final List<Possession> entries = new ArrayList<>();
    private final Map<ItemStack, Integer> references = new IdentityHashMap<>();

    private DeathPossessions(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            for (int index = 0; index < player.getInventory().getContainerSize(); index++) {
                add(PLAYER, index, player.getInventory().getItem(index));
            }
        }
        for (EquipmentSlot slot : EQUIPMENT_SLOTS) {
            add(EQUIPMENT, slot.ordinal(), entity.getItemBySlot(slot));
        }
        if (entity instanceof InventoryCarrier carrier) {
            for (int index = 0; index < carrier.getInventory().getContainerSize(); index++) {
                add(INVENTORY_CARRIER, index, carrier.getInventory().getItem(index));
            }
        }
        IItemHandler handler = entity.getCapability(Capabilities.ItemHandler.ENTITY);
        if (handler != null) {
            for (int index = 0; index < handler.getSlots(); index++) {
                add(ENTITY_ITEM_HANDLER, index, handler.getStackInSlot(index));
            }
        }
    }

    static DeathPossessions of(LivingEntity entity) {
        return new DeathPossessions(entity);
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    private void add(int holder, int index, ItemStack stack) {
        if (stack.isEmpty() || index > INDEX_MASK || references.containsKey(stack)) {
            return;
        }
        references.put(stack, entries.size());
        entries.add(new Possession(holder << HOLDER_SHIFT | index, stack, stack.copy()));
    }

    Map<ItemEntity, Integer> match(LivingEntity entity, List<ItemEntity> drops) {
        Map<ItemEntity, Integer> matched = new HashMap<>();
        int[] remaining = entries.stream().mapToInt(entry -> entry.beforeDeath().getCount()).toArray();

        // Vanilla hands the actual stack to the ItemEntity, including equipment whose durability changed when dropped.
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            Integer index = references.get(stack);
            if (index != null && !stack.isEmpty() && stack.getCount() <= remaining[index]) {
                matched.put(drop, entries.get(index).slot());
                remaining[index] -= stack.getCount();
            }
        }

        // A copied drop can only use the budget of a slot that actually lost that item.
        for (int index = 0; index < entries.size(); index++) {
            Possession entry = entries.get(index);
            ItemStack current = inSlot(entity, entry.slot());
            if (ItemStack.isSameItemSameComponents(current, entry.beforeDeath())) {
                remaining[index] = Math.max(0, remaining[index] - current.getCount());
            }
        }
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            if (stack.isEmpty() || matched.containsKey(drop)) {
                continue;
            }
            for (int index = 0; index < entries.size(); index++) {
                Possession entry = entries.get(index);
                if (stack.getCount() <= remaining[index]
                        && ItemStack.isSameItemSameComponents(stack, entry.beforeDeath())) {
                    matched.put(drop, entry.slot());
                    remaining[index] -= stack.getCount();
                    break;
                }
            }
        }
        return matched;
    }

    private static ItemStack inSlot(LivingEntity entity, int slot) {
        int index = slot & INDEX_MASK;
        return switch (slot >>> HOLDER_SHIFT) {
            case EQUIPMENT -> index < EQUIPMENT_SLOTS.length
                    ? entity.getItemBySlot(EQUIPMENT_SLOTS[index]) : ItemStack.EMPTY;
            case PLAYER -> entity instanceof ServerPlayer player && index < player.getInventory().getContainerSize()
                    ? player.getInventory().getItem(index) : ItemStack.EMPTY;
            case INVENTORY_CARRIER -> entity instanceof InventoryCarrier carrier
                    && index < carrier.getInventory().getContainerSize()
                    ? carrier.getInventory().getItem(index) : ItemStack.EMPTY;
            case ENTITY_ITEM_HANDLER -> {
                IItemHandler handler = entity.getCapability(Capabilities.ItemHandler.ENTITY);
                yield handler != null && index < handler.getSlots() ? handler.getStackInSlot(index) : ItemStack.EMPTY;
            }
            default -> ItemStack.EMPTY;
        };
    }

    /** Inserts only the offered count and returns the part that should stay on the ground. */
    static ItemStack insert(LivingEntity entity, int slot, ItemStack offered) {
        int index = slot & INDEX_MASK;
        return switch (slot >>> HOLDER_SHIFT) {
            case EQUIPMENT -> putEquipment(entity, index, offered);
            case PLAYER -> {
                if (!(entity instanceof ServerPlayer player) || index >= player.getInventory().getContainerSize()) {
                    yield offered;
                }
                var inventory = player.getInventory();
                ItemStack leftover = insertEmptySlot(new InvWrapper(inventory), index, offered);
                if (!leftover.isEmpty()) {
                    // Inventory.add consumes its argument and follows the player's normal main/offhand insertion rules.
                    leftover = leftover.copy();
                    inventory.add(leftover);
                }
                yield leftover;
            }
            case INVENTORY_CARRIER -> entity instanceof InventoryCarrier carrier
                    ? putInHandler(new InvWrapper(carrier.getInventory()), index, offered) : offered;
            case ENTITY_ITEM_HANDLER -> {
                IItemHandler handler = entity.getCapability(Capabilities.ItemHandler.ENTITY);
                yield handler != null ? putInHandler(handler, index, offered) : offered;
            }
            default -> offered;
        };
    }

    private static ItemStack putEquipment(LivingEntity entity, int index, ItemStack offered) {
        if (index >= EQUIPMENT_SLOTS.length) {
            return offered;
        }
        EquipmentSlot recordedSlot = EQUIPMENT_SLOTS[index];
        ItemStack remainder = putInEquipmentSlot(entity, recordedSlot, offered);
        EquipmentSlot preferredSlot = entity.getEquipmentSlotForItem(remainder);
        if (!remainder.isEmpty() && preferredSlot != recordedSlot) {
            return putInEquipmentSlot(entity, preferredSlot, remainder);
        }
        return remainder;
    }

    private static ItemStack putInEquipmentSlot(LivingEntity entity, EquipmentSlot slot, ItemStack offered) {
        if (!entity.canUseSlot(slot) || !entity.getItemBySlot(slot).isEmpty()) {
            return offered;
        }
        ItemStack toEquip = slot.limit(offered.copy());
        entity.setItemSlot(slot, toEquip);
        ItemStack equipped = entity.getItemBySlot(slot);
        return ItemStack.isSameItemSameComponents(toEquip, equipped)
                ? offered.copyWithCount(offered.getCount() - equipped.getCount()) : offered;
    }

    private static ItemStack putInHandler(IItemHandler handler, int index, ItemStack offered) {
        if (index >= handler.getSlots()) {
            return offered;
        }
        ItemStack leftover = insertEmptySlot(handler, index, offered);
        return leftover.isEmpty() ? leftover : ItemHandlerHelper.insertItemStacked(handler, leftover, false);
    }

    private static ItemStack insertEmptySlot(IItemHandler handler, int index, ItemStack offered) {
        return handler.getStackInSlot(index).isEmpty() ? handler.insertItem(index, offered, false) : offered;
    }
}

