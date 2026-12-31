package rotp.core.modcompat;

import java.util.LinkedHashSet;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.init.ModItemDataComponents;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.itemdata.ClothesDataComponent;
import rotp.core.mechanics.standdisc.StandDiscItem;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The items a recipe viewer lists once for each of their kinds: a disc for each Stand, a piece for each outfit, and what the tag
 * names. Without it JEI lists one of each item. Either side; the tag is there once the world's data is.
 */
public final class ViewerItemKinds {
	/** Items whose kinds are what is written on the stack, each other writing another kind; a data tag, so an add-on can name its own. */
	public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM, JojoMod.resLoc("kinds_in_recipe_viewers"));

	private ViewerItemKinds() {}

	public static Set<Item> items() {
		Set<Item> items = new LinkedHashSet<>();
		items.add(ModItems.STAND_DISC.get());
		items.add(ModItems.CLOTHES_BASE_ITEM.get());
		BuiltInRegistries.ITEM.getTagOrEmpty(TAG).forEach(item -> items.add(item.value()));
		return items;
	}

	/** Equal for two stacks of one kind; null for a blank one and for an item with no kinds. */
	@Nullable
	public static Object kindOf(ItemStack stack) {
		if (stack.is(ModItems.STAND_DISC.get())) {
			return StandDiscItem.getStandId(stack);
		}
		if (stack.is(ModItems.CLOTHES_BASE_ITEM.get())) {
			return stack.get(ModItemDataComponents.CLOTHES_PIECE.get());
		}
		DataComponentPatch written = stack.is(TAG) ? stack.getComponentsPatch() : DataComponentPatch.EMPTY;
		return written.isEmpty() ? null : written;
	}

	/** The kind as text, for what keeps or compares it so; empty where {@link #kindOf} is null. */
	public static String textOf(ItemStack stack) {
		Object kind = kindOf(stack);
		if (kind instanceof ClothesDataComponent clothes) {
			ResourceLocation set = clothes.getClothesSet().unwrapKey().orElseThrow().location();
			String part = clothes.getSubType() != null ? "/" + clothes.getSubType().getSerializedName() : "";
			return set + "/" + clothes.getSlot().getSerializedName() + part;
		}
		return kind != null ? kind.toString() : "";
	}

	/** An item with kinds and none on this stack: nothing to look for in a list. */
	public static boolean isBlank(ItemStack stack) {
		return (stack.is(ModItems.STAND_DISC.get()) || stack.is(ModItems.CLOTHES_BASE_ITEM.get()) || stack.is(TAG)) && kindOf(stack) == null;
	}
}
