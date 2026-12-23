package rotp.core.subsystems.history.area;

import java.util.Set;

import rotp.core.api.stand.StandProofItems;
import rotp.core.mechanics.standdisc.StandDiscItem;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Stacks there is only one of in the world, looked for in saved data: Stand-proof things, and a disc with the Stand of
 * somebody it was taken from. A stack is known by its own form and not by where it lies, so one in a box in a box, or in
 * a container only its own mod knows, is found as well.
 */
final class SingleStacks {
	private static final String ID_TAG = "id";
	private static final String COMPONENTS_TAG = "components";
	private static final String CUSTOM_DATA_TAG =
			String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(DataComponents.CUSTOM_DATA));
	/** What a creature holds and wears: where a stack stands in the list says where it is. */
	private static final Set<String> WORN_TAGS = Set.of("HandItems", "ArmorItems");
	private static final CompoundTag NOTHING = new CompoundTag();

	private SingleStacks() {}

	/** Takes them out of the data of a block or a creature; what lies beside them stays where it is. */
	static void takeOut(CompoundTag saved) {
		for (String key : Set.copyOf(saved.getAllKeys())) {
			Tag value = saved.get(key);
			if (isSingle(value)) {
				saved.remove(key);
			}
			else if (value instanceof ListTag list) {
				// a list with empty places in it counts them too
				takeOut(list, WORN_TAGS.contains(key) || list.contains(NOTHING));
			}
			else if (value instanceof CompoundTag inner) {
				takeOut(inner);
			}
		}
	}

	private static void takeOut(ListTag list, boolean placesCount) {
		for (int index = list.size() - 1; index >= 0; index--) {
			Tag element = list.get(index);
			if (isSingle(element) || isSlotOfSingle(element)) {
				if (placesCount) {
					list.set(index, NOTHING.copy());
				}
				else {
					list.remove(index);
				}
			}
			else if (element instanceof CompoundTag inner) {
				takeOut(inner);
			}
			else if (element instanceof ListTag inner) {
				takeOut(inner, inner.contains(NOTHING));
			}
		}
	}

	/** A box in item form saves a slot as its number and the stack in it. */
	private static boolean isSlotOfSingle(Tag element) {
		return element instanceof CompoundTag slot && !slot.contains(ID_TAG, Tag.TAG_STRING)
				&& slot.getAllKeys().stream().anyMatch(key -> isSingle(slot.get(key)));
	}

	private static boolean isSingle(Tag tag) {
		if (!(tag instanceof CompoundTag stack) || !stack.contains(ID_TAG, Tag.TAG_STRING)) {
			return false;
		}
		if (StandDiscItem.isPutOut(stack.getCompound(COMPONENTS_TAG).getCompound(CUSTOM_DATA_TAG))) {
			return true;
		}
		ResourceLocation id = ResourceLocation.tryParse(stack.getString(ID_TAG));
		return id != null && BuiltInRegistries.ITEM.getOptional(id)
				.filter(item -> StandProofItems.isProtected(new ItemStack(item))).isPresent();
	}
}
