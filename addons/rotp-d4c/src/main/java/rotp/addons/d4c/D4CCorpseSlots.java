package rotp.addons.d4c;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Server data and actions for the Saint's Corpse panel. */
public final class D4CCorpseSlots {
    public enum Result { MOVED, EMPTY, INCOMPATIBLE, ABSORBED, INVENTORY_FULL }

    public record Slot(ResourceLocation id, Component name, ItemStack stack, boolean collected, boolean absorbed) {}

    public record View(List<Slot> slots, int collected, boolean loveTrainReady) {}

    private D4CCorpseSlots() {}

    public static View view(ServerPlayer player) {
        List<Slot> slots = D4CSaintCorpse.parts().stream().map(part -> {
            ResourceLocation id = D4CSaintCorpse.id(part);
            return new Slot(id, part.getDescription(), stack(player, part).copy(),
                    D4CSaintCorpse.hasPart(player, id), D4CSaintCorpse.hasAbsorbed(player, part));
        }).toList();
        int collected = (int) slots.stream().filter(Slot::collected).count();
        return new View(slots, collected, D4CPhase2BService.hasCorpseItem(player, D4CAddon.COMPLETE_SAINT_CORPSE.get()));
    }

    public static Result swapCursor(ServerPlayer player, ResourceLocation slotId) {
        var menu = player.containerMenu;
        return exchange(player, slotId, menu.getCarried(), menu::setCarried);
    }

    public static Result swapInventory(ServerPlayer player, ResourceLocation slotId, int index) {
        var inventory = player.getInventory();
        if (index < 0 || index >= inventory.items.size()) return Result.INCOMPATIBLE;
        return exchange(player, slotId, inventory.getItem(index), stack -> inventory.setItem(index, stack));
    }

    public static Result extractToInventory(ServerPlayer player, ResourceLocation slotId) {
        Item part = D4CSaintCorpse.part(slotId);
        if (part == null) return Result.INCOMPATIBLE;
        if (stack(player, part).isEmpty()) {
            return D4CSaintCorpse.hasAbsorbed(player, part) ? Result.ABSORBED : Result.EMPTY;
        }
        int free = player.getInventory().getFreeSlot();
        return free < 0 ? Result.INVENTORY_FULL : swapInventory(player, slotId, free);
    }

    /**
     * Settles an extracted cursor part before the panel closes. A full inventory reverses the exchange at
     * its source slot. The original cursor stack stays with the player until there is inventory space.
     */
    public static Result settleCursor(ServerPlayer player, ResourceLocation sourceSlot) {
        var menu = player.containerMenu;
        ItemStack carried = menu.getCarried();
        Item part = D4CSaintCorpse.part(sourceSlot);
        if (part == null || !carried.is(part)) return Result.INCOMPATIBLE;
        int free = player.getInventory().getFreeSlot();
        if (free >= 0) {
            if (!D4CCorpseRegistry.get(player.server).moveWithinSlots(player, carried)) return Result.INCOMPATIBLE;
            player.getInventory().setItem(free, carried);
            menu.setCarried(ItemStack.EMPTY);
            D4CCorpseEvents.refreshHeld(player);
            return Result.MOVED;
        }
        Result result = swapCursor(player, sourceSlot);
        if (result != Result.MOVED) return result;
        ItemStack original = menu.getCarried();
        if (!original.isEmpty()) {
            D4CCorpseEvents.keepUntilInventorySpace(player, original);
            menu.setCarried(ItemStack.EMPTY);
        }
        return Result.INVENTORY_FULL;
    }

    public static Result absorb(ServerPlayer player, ResourceLocation slotId) {
        Item part = D4CSaintCorpse.part(slotId);
        if (part == null) return Result.INCOMPATIBLE;
        if (D4CSaintCorpse.hasAbsorbed(player, part)) return Result.ABSORBED;
        ItemStack current = stack(player, part);
        if (current.isEmpty()) return Result.EMPTY;
        if (!D4CCorpseRegistry.get(player.server).mayUseStack(player, current)) return Result.INCOMPATIBLE;
        ItemStack remainder = D4CCorpseEvents.absorb(player, current);
        if (!remainder.isEmpty()) return Result.INCOMPATIBLE;
        set(player, part, ItemStack.EMPTY);
        D4CCorpseEvents.refreshHeld(player);
        return Result.MOVED;
    }

    private static Result exchange(ServerPlayer player, ResourceLocation slotId, ItemStack incoming,
            Consumer<ItemStack> setSource) {
        Item part = D4CSaintCorpse.part(slotId);
        if (part == null) return Result.INCOMPATIBLE;
        ItemStack current = stack(player, part);
        if (current.isEmpty() && D4CSaintCorpse.hasAbsorbed(player, part)) return Result.ABSORBED;
        if (incoming.isEmpty() && current.isEmpty()) return Result.EMPTY;
        var registry = D4CCorpseRegistry.get(player.server);
        if (!incoming.isEmpty() && D4CCorpseRegistry.isWrapper(incoming.getItem())) {
            List<Item> parts = D4CCorpseRegistry.wrappedKinds(incoming.getItem());
            if (!parts.contains(part) || parts.stream().anyMatch(kind -> !stack(player, kind).isEmpty()
                    || D4CSaintCorpse.hasAbsorbed(player, kind))) return Result.INCOMPATIBLE;
            Map<Item, ItemStack> split = registry.unbundleForSlots(player, incoming);
            if (split.isEmpty()) return Result.INCOMPATIBLE;
            split.forEach((kind, stack) -> set(player, kind, stack));
            setSource.accept(ItemStack.EMPTY);
        } else {
            if (!current.isEmpty() && !registry.moveWithinSlots(player, current)) return Result.INCOMPATIBLE;
            if (!incoming.isEmpty() && (!incoming.is(part) || incoming.getCount() != 1
                    || !registry.moveWithinSlots(player, incoming))) return Result.INCOMPATIBLE;
            set(player, part, incoming);
            setSource.accept(current);
        }
        D4CCorpseEvents.refreshHeld(player);
        return Result.MOVED;
    }

    static ItemStack stack(Player player, Item part) {
        return contents(player).getOrDefault(D4CSaintCorpse.id(part), ItemStack.EMPTY);
    }

    static Map<ResourceLocation, ItemStack> contents(Player player) {
        Map<ResourceLocation, ItemStack> slots = player.getExistingDataOrNull(D4CSaintCorpse.SLOTS);
        return slots == null ? Map.of() : slots;
    }

    static void set(ServerPlayer player, Item part, ItemStack stack) {
        Map<ResourceLocation, ItemStack> slots = new LinkedHashMap<>(contents(player));
        ResourceLocation id = D4CSaintCorpse.id(part);
        if (stack.isEmpty()) {
            slots.remove(id);
        } else {
            slots.put(id, stack);
        }
        if (slots.isEmpty()) {
            player.removeData(D4CSaintCorpse.SLOTS);
        } else {
            player.setData(D4CSaintCorpse.SLOTS, Map.copyOf(slots));
        }
    }
}
