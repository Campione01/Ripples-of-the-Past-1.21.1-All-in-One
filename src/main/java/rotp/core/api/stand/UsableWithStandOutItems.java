package rotp.core.api.stand;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Items that keep their own right click while the Stand is out (R773 G6-D4: DIO's Diary is held with The World
 * summoned). With the Stand's controls up, a bare press of the use key (no Shift, no Variation key, so not the grab
 * chord either) goes to vanilla when the hand vanilla tries first holds an item of {@link #TAG}: a tap and a hold alike,
 * so an item with a use duration is held to its end. A press with a modifier, and every other item, go to the Stand as
 * before. An add-on opts in with a data file, data/jojo_ripples/tags/item/usable_with_stand_out.json, and needs no code:
 * a core without the tag never reads it. No client class here: the client's InputHandler and the GameTests ask it.
 */
public final class UsableWithStandOutItems {
	public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM,
			ResourceLocation.fromNamespaceAndPath("jojo_ripples", "usable_with_stand_out"));

	private UsableWithStandOutItems() {}

	public static boolean isTagged(ItemStack stack) {
		return !stack.isEmpty() && stack.is(TAG);
	}

	/** Whether the hand vanilla tries first holds a tagged item: the main hand, or the off hand while the main hand is empty. */
	public static boolean inUseHand(ItemStack mainHand, ItemStack offHand) {
		return inUseHand(isTagged(mainHand), mainHand.isEmpty(), isTagged(offHand));
	}

	public static boolean inUseHand(boolean mainHandTagged, boolean mainHandEmpty, boolean offHandTagged) {
		return mainHandTagged || mainHandEmpty && offHandTagged;
	}

	/**
	 * Whether a press keeps the vanilla right click instead of going to the Stand's controls.
	 *
	 * @param standControls the press would go to the Stand's controls (the Stand's HUD, with the Stand out or never summoned)
	 * @param useKey the press is the vanilla use key
	 * @param bare no modifier key and no Variation key is held
	 * @param taggedInUseHand {@link #inUseHand}
	 */
	public static boolean keepsRightClick(boolean standControls, boolean useKey, boolean bare, boolean taggedInUseHand) {
		return standControls && useKey && bare && taggedInUseHand;
	}
}
