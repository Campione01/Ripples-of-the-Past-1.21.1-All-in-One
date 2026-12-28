package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.IntStream;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import rotp.core.subsystems.history.image.StandProofHistory;

/** Temporary inputs belong to the player. Real storage has its own history, and previews are never items. */
final class MandomMenu {
    private MandomMenu() {}

    // Input ownership adapted from Aevum PlayerState (MIT, see SOURCE_AND_LICENSE.md).
    static boolean temporary(AbstractContainerMenu menu, Slot slot) {
        // A crafter's grid is the block's own.
        if (slot.container instanceof BlockEntity || slot.container instanceof Entity) return false;
        if (slot.container instanceof ResultContainer) return false;
        // The loom shows its preview in a plain container, not a result one.
        if (menu instanceof LoomMenu loom && slot == loom.getResultSlot()) return false;
        if (slot.container instanceof MerchantContainer) return slot.getContainerSlot() < 2;
        if (slot.container instanceof CraftingContainer) return true;
        return slot.container instanceof SimpleContainer && (menu instanceof EnchantmentMenu
                || menu instanceof ItemCombinerMenu || menu instanceof GrindstoneMenu
                || menu instanceof StonecutterMenu || menu instanceof LoomMenu
                || menu instanceof CartographyTableMenu || menu instanceof BeaconMenu);
    }

    static void capture(ServerPlayer player, CompoundTag tag, List<ItemStack> craftingGrid, ItemStack carried) {
        AbstractContainerMenu menu = player.containerMenu;
        tag.putInt("MandomXpDelay", player.takeXpDelay);
        if (!carried.isEmpty()) tag.put("MandomCursor", carried.save(player.registryAccess()));
        ListTag inputs = new ListTag();
        // The four slots of the grid come back from the sample's own list.
        for (ItemStack stack : craftingGrid) {
            if (!stack.isEmpty()) inputs.add(stack.save(player.registryAccess()));
        }
        if (menu != player.inventoryMenu) {
            tag.putInt("MandomMenu", menu.containerId);
            for (Slot slot : menu.slots) {
                if (temporary(menu, slot) && slot.hasItem()) {
                    CompoundTag item = (CompoundTag) slot.getItem().save(player.registryAccess());
                    item.putInt("MenuSlot", slot.index);
                    inputs.add(item);
                }
            }
        }
        if (!inputs.isEmpty()) tag.put("MandomInputs", inputs);
    }

    /**
     * Gives the cursor, the 2 x 2 grid and the open menu the inputs of the sample. A stack proof against Stands stays
     * where it is now, and what the sample has there moves to where that one lay.
     *
     * @param protect false to undo a rewind: every place as sampled
     * @return the stacks that have no place there any more, for {@link #giveBack}
     */
    static List<ItemStack> restore(ServerPlayer player, CompoundTag tag, List<ItemStack> craftingGrid, ItemStack carried,
            boolean protect) {
        player.takeXpDelay = tag.getInt("MandomXpDelay");
        AbstractContainerMenu menu = player.containerMenu;
        List<Slot> slots = new ArrayList<>(player.inventoryMenu.slots.subList(1, 1 + craftingGrid.size()));
        List<ItemStack> sample = new ArrayList<>(craftingGrid);
        if (menu != player.inventoryMenu) {
            for (Slot slot : menu.slots) {
                if (temporary(menu, slot)) {
                    slots.add(slot);
                    sample.add(ItemStack.EMPTY);
                }
            }
        }
        List<ItemStack> displaced = new ArrayList<>();
        boolean sameMenu = menu != player.inventoryMenu && tag.getInt("MandomMenu") == menu.containerId;
        for (Tag entry : tag.getList("MandomInputs", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) entry;
            if (!saved.contains("MenuSlot")) continue;
            ItemStack stack = ItemStack.parseOptional(player.registryAccess(), saved);
            int index = saved.getInt("MenuSlot");
            int place = sameMenu && index < menu.slots.size() ? slots.indexOf(menu.getSlot(index)) : -1;
            if (place >= 0) {
                sample.set(place, stack);
                continue;
            }
            ItemStack back = protect ? StandProofHistory.withoutProof(stack, player.registryAccess()) : stack;
            if (!back.isEmpty()) {
                displaced.add(back);
            }
        }
        List<ItemStack> present = new ArrayList<>();
        slots.forEach(slot -> present.add(slot.getItem()));
        // The cursor is the last place.
        present.add(menu.getCarried());
        sample.add(carried);
        if (protect) {
            displaced.addAll(turnBack(sample, present, player.registryAccess()));
        }
        for (int place = 0; place < present.size(); place++) {
            ItemStack stack = sample.get(place);
            if (ItemStack.matches(present.get(place), stack)) continue;
            if (place < slots.size()) slots.get(place).set(stack.copy());
            else menu.setCarried(stack.copy());
        }
        return displaced;
    }

    /** @param sample becomes what is to lie in each place @return the stacks that have no place there any more */
    private static List<ItemStack> turnBack(List<ItemStack> sample, List<ItemStack> present, HolderLookup.Provider registries) {
        SortedMap<Integer, ItemStack> image = places(sample);
        List<ItemStack> over = new ArrayList<>();
        // No place counts as just free: not every input takes every stack, and the bag is the better place.
        StandProofHistory.turnBack(image, places(present), IntStream.empty(), registries, over);
        sample.replaceAll(ignored -> ItemStack.EMPTY);
        image.forEach(sample::set);
        return over;
    }

    private static SortedMap<Integer, ItemStack> places(List<ItemStack> stacks) {
        SortedMap<Integer, ItemStack> places = new TreeMap<>();
        for (int place = 0; place < stacks.size(); place++) {
            if (!stacks.get(place).isEmpty()) {
                places.put(place, stacks.get(place));
            }
        }
        return places;
    }

    /** Into the bag, and what does not fit to the ground at the player's feet. */
    static void giveBack(ServerPlayer player, List<ItemStack> stacks) {
        stacks.forEach(stack -> player.getInventory().placeItemBackInInventory(stack, false));
    }
}
