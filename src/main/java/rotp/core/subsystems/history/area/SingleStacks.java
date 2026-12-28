package rotp.core.subsystems.history.area;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import rotp.core.api.stand.StandProofItems;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.history.image.SavedStack;

import net.minecraft.core.HolderLookup;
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
public final class SingleStacks {
	private static final String ID_TAG = "id";
	private static final String COMPONENTS_TAG = "components";
	private static final String CUSTOM_DATA_TAG =
			String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(DataComponents.CUSTOM_DATA));
	/** What a creature holds and wears: where a stack stands in the list says where it is. */
	private static final Set<String> WORN_TAGS = Set.of("HandItems", "ArmorItems");
	private static final CompoundTag NOTHING = new CompoundTag();

	private SingleStacks() {}

	/**
	 * Takes them out of the data of a block or a creature; what lies beside them stays where it is.
	 *
	 * @return whether there was one
	 */
	static boolean takeOut(CompoundTag saved, HolderLookup.Provider registries) {
		return takeOut(saved, stack -> isSingle(stack, registries));
	}

	/** Takes every stack there is out of the data of a creature or a thing. */
	static boolean takeOutAll(CompoundTag saved) {
		return takeOut(saved, SavedStack::is);
	}

	/**
	 * Takes discs with the Stand of somebody they were taken from out of the data of a block, a creature or a player.
	 *
	 * @param which asked with a disc's id in the record of all discs, and with the Stand on it
	 * @return whether one was taken out
	 */
	public static boolean takeOutDiscs(CompoundTag saved, HolderLookup.Provider registries,
			BiPredicate<UUID, ResourceLocation> which) {
		return takeOut(saved, stack -> {
			UUID disc = StandDiscItem.discId(customData(stack));
			StandInstance stand = disc != null
					? StandDiscItem.getStandInstance(ItemStack.parseOptional(registries, stack)) : null;
			return stand != null && which.test(disc, stand.getStandId());
		});
	}

	/** The Stand on each such disc in the data, by the disc's id. */
	public static Map<UUID, ResourceLocation> discs(CompoundTag saved, HolderLookup.Provider registries) {
		Map<UUID, ResourceLocation> discs = new HashMap<>();
		takeOutDiscs(saved, registries, (disc, stand) -> {
			discs.put(disc, stand);
			return false;
		});
		return discs;
	}

	/** @param which asked with every stack there is; one that stays is looked into */
	private static boolean takeOut(CompoundTag saved, Predicate<CompoundTag> which) {
		boolean found = false;
		for (String key : Set.copyOf(saved.getAllKeys())) {
			Tag value = saved.get(key);
			if (isStack(value, which)) {
				saved.remove(key);
				found = true;
			}
			else if (value instanceof ListTag list) {
				// a list with empty places in it counts them too
				found |= takeOut(list, WORN_TAGS.contains(key) || list.contains(NOTHING), which);
			}
			else if (value instanceof CompoundTag inner) {
				found |= takeOut(inner, which);
			}
		}
		return found;
	}

	private static boolean takeOut(ListTag list, boolean placesCount, Predicate<CompoundTag> which) {
		boolean found = false;
		for (int index = list.size() - 1; index >= 0; index--) {
			Tag element = list.get(index);
			if (isStack(element, which) || isSlotOf(element, which)) {
				found = true;
				if (placesCount) {
					list.set(index, NOTHING.copy());
				}
				else {
					list.remove(index);
				}
			}
			else if (element instanceof CompoundTag inner) {
				found |= takeOut(inner, which);
			}
			else if (element instanceof ListTag inner) {
				found |= takeOut(inner, inner.contains(NOTHING), which);
			}
		}
		return found;
	}

	/** A box in item form saves a slot as its number and the stack in it. */
	private static boolean isSlotOf(Tag element, Predicate<CompoundTag> which) {
		return element instanceof CompoundTag slot && !slot.contains(ID_TAG, Tag.TAG_STRING)
				&& slot.getAllKeys().stream().anyMatch(key -> isStack(slot.get(key), which));
	}

	private static boolean isStack(Tag tag, Predicate<CompoundTag> which) {
		return tag instanceof CompoundTag stack && stack.contains(ID_TAG, Tag.TAG_STRING) && which.test(stack);
	}

	private static boolean isSingle(CompoundTag stack, HolderLookup.Provider registries) {
		if (StandDiscItem.isPutOut(customData(stack))) {
			return true;
		}
		ResourceLocation id = ResourceLocation.tryParse(stack.getString(ID_TAG));
		// one of many alike can be proof by its components
		return id != null && BuiltInRegistries.ITEM.getOptional(id)
				.map(item -> stack.contains(COMPONENTS_TAG) ? ItemStack.parseOptional(registries, stack) : new ItemStack(item))
				.filter(StandProofItems::isProtected).isPresent();
	}

	private static CompoundTag customData(CompoundTag stack) {
		return stack.getCompound(COMPONENTS_TAG).getCompound(CUSTOM_DATA_TAG);
	}
}
