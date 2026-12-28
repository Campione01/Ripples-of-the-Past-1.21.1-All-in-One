package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.objects.Object2IntOpenCustomHashMap;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.capabilities.Capabilities;

/** What lies in a thing that holds others, in whatever way its mod keeps them. */
public final class StackContents {
    private StackContents() {}

    /**
     * What each one of this stack holds: what the game keeps with it, and what else the item shows when it is asked for its slots.
     * What lies in one of those again is not among them, and a box that shows a store elsewhere can even show itself. A new list of
     * stacks that are not to be changed, empty when there is nothing in it.
     */
    public static List<ItemStack> of(ItemStack stack) {
        var held = new ArrayList<ItemStack>();
        stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().forEach(held::add);
        stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).items().forEach(held::add);
        var slots = stack.getCapability(Capabilities.ItemHandler.ITEM);
        if (slots == null) return held;
        // A shulker box answers with the same things that the game keeps with it.
        var known = new Object2IntOpenCustomHashMap<ItemStack>(ItemStackLinkedSet.TYPE_AND_TAG);
        for (ItemStack one : held) known.addTo(one, one.getCount());
        for (int slot = 0; slot < slots.getSlots(); slot++) {
            ItemStack shown = slots.getStackInSlot(slot);
            if (shown.isEmpty()) continue;
            int again = Math.min(shown.getCount(), known.getInt(shown));
            if (again > 0) known.addTo(shown, -again);
            if (again < shown.getCount()) held.add(shown.copyWithCount(shown.getCount() - again));
        }
        return held;
    }

    /**
     * Takes out what the item shows when it is asked for its slots, in stacks that can lie on the ground. What the game keeps with it
     * in another way, as in a bundle, stays in it.
     */
    public static List<ItemStack> takeOut(ItemStack stack) {
        var out = new ArrayList<ItemStack>();
        var slots = stack.getCapability(Capabilities.ItemHandler.ITEM);
        for (int slot = 0; slots != null && slot < slots.getSlots(); slot++) {
            ItemStack shown = slots.getStackInSlot(slot);
            int most = shown.getMaxStackSize();
            // Not until it is empty, for some never are.
            int left = shown.getCount();
            while (left > 0) {
                ItemStack one = slots.extractItem(slot, Math.min(left, most), false);
                if (one.isEmpty()) break;
                out.add(one);
                left -= one.getCount();
            }
        }
        return out;
    }
}
