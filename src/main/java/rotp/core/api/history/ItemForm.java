package rotp.core.api.history;

import java.util.function.ObjLongConsumer;

import rotp.core.subsystems.history.image.StackForms;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * An item with all it says of itself, whatever the size of its stack. What lies in a box, a bundle or a loaded crossbow is no
 * part of that and counts for itself. For whoever counts what went from one holder to another.
 */
public record ItemForm(Item item, DataComponentPatch components) {
	/**
	 * Names a stack and everything in it, however deep, with the number of each. Items proof against Stands are left out: no
	 * rewind moves them. Server thread only.
	 */
	public static void forEach(ItemStack stack, HolderLookup.Provider registries, ObjLongConsumer<ItemForm> visit) {
		StackForms.forEach(stack, registries, visit);
	}

	/** So many of it in one stack, be it more than the item allows. A box is empty. */
	public ItemStack stack(int count) {
		return new ItemStack(item.builtInRegistryHolder(), count, components);
	}

	/**
	 * Whether one may be the other after a while of use: the same form, or the same item if that does not stack. No
	 * proof of it: two tools of a kind in two places are two things.
	 */
	public boolean standsFor(ItemForm other) {
		return equals(other) || item == other.item && stack(1).getMaxStackSize() == 1;
	}
}
