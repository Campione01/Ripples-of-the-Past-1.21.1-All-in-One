package rotp.core.api.stand;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Weapons that leave the right mouse button to the moves of the Stand holding them. Any other item in a Stand's hand
 * takes its user's right click, and the moves on the bare button step aside for it. A Stand that holds nothing but items
 * of {@link #TAG} keeps the button as with empty hands; an item in its other hand still takes the click. An add-on opts in
 * with a data file, data/jojo_ripples/tags/item/leaves_stand_right_click.json, and needs no code: a core without the tag
 * never reads it.
 */
public final class LeavesStandRightClickItems {
	public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM,
			ResourceLocation.fromNamespaceAndPath("jojo_ripples", "leaves_stand_right_click"));

	private LeavesStandRightClickItems() {}

	/** Whether this stack in a Stand's hand takes the right click. Never null; an empty stack takes none. Either side. */
	public static boolean takesRightClick(ItemStack stack) {
		return !stack.isEmpty() && !stack.is(TAG);
	}
}
