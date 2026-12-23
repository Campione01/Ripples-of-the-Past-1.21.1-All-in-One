package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.ObjIntConsumer;
import java.util.function.ObjLongConsumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.ItemForm;
import rotp.core.api.stand.StandProofItems;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.copy.OutsideContents;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Stacks by the form of their items ({@link ItemForm}): what is in a stack, and saved data without some of what is in it.
 * Items proof against Stands are in no account. Server thread.
 */
public final class StackForms {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** Where the game's own items keep others. Any component of another mod may hold some. */
	private static final Set<DataComponentType<?>> GAMES_HOLDERS = Set.of(DataComponents.CONTAINER,
			DataComponents.BUNDLE_CONTENTS, DataComponents.CHARGED_PROJECTILES, DataComponents.BLOCK_ENTITY_DATA,
			DataComponents.ENTITY_DATA);

	private StackForms() {}

	/** One of a stack: its form, and the stacks in it, of any size. */
	private record Opened(ItemForm form, List<ItemStack> inside) {}

	/** See {@link ItemForm#forEach}. */
	public static void forEach(ItemStack stack, HolderLookup.Provider registries, ObjLongConsumer<ItemForm> visit) {
		forEach(stack, stack.getCount(), registries, visit);
	}

	/** {@link #forEach(ItemStack, HolderLookup.Provider, ObjLongConsumer)} for a saved stack, whose own count may be another. */
	public static void forEach(CompoundTag saved, int count, HolderLookup.Provider registries, ObjLongConsumer<ItemForm> visit) {
		forEach(SavedStack.one(saved, registries), count, registries, visit);
	}

	private static void forEach(ItemStack stack, long count, HolderLookup.Provider registries, ObjLongConsumer<ItemForm> visit) {
		if (stack.isEmpty() || count <= 0L || StandProofItems.isProtected(stack)) {
			return;
		}
		Opened opened = open(stack, registries);
		visit.accept(opened.form(), count);
		opened.inside().forEach(inner -> forEach(inner, inner.getCount() * count, registries, visit));
	}

	private static Opened open(ItemStack stack, HolderLookup.Provider registries) {
		DataComponentPatch components = stack.getComponentsPatch();
		List<ItemStack> inside = new ArrayList<>();
		Set<DataComponentType<?>> holders = new HashSet<>();
		for (Map.Entry<DataComponentType<?>, Optional<?>> component : components.entrySet()) {
			Tag saved = component.getValue().isPresent() && mayHold(component.getKey())
					? save(component.getKey(), component.getValue().get(), registries) : null;
			if (saved != null) {
				BlockCopies.eachStack(saved, (one, count) -> {
					ItemStack inner = SavedStack.one(one, registries);
					if (!inner.isEmpty()) {
						inside.add(inner.copyWithCount(count));
						holders.add(component.getKey());
					}
				});
			}
		}
		return new Opened(new ItemForm(stack.getItem(), components.forget(holders::contains)), inside);
	}

	private static boolean mayHold(DataComponentType<?> type) {
		ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
		return id != null && (!id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) || GAMES_HOLDERS.contains(type));
	}

	@Nullable
	private static Tag save(DataComponentType<?> type, Object value, HolderLookup.Provider registries) {
		return ForeignCode.get(() -> TypedDataComponent.createUnchecked(type, value)
				.encodeValue(registries.createSerializationContext(NbtOps.INSTANCE)).getOrThrow(),
				failure -> LogOnce.warn(LOGGER, type, "World history: the component {} cannot be saved, so what is in it is not "
						+ "counted", BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type), failure));
	}

	private static void forEachHeld(CompoundTag components, ObjIntConsumer<CompoundTag> visit) {
		for (String key : components.getAllKeys()) {
			DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.tryParse(key));
			if (type != null && mayHold(type)) {
				BlockCopies.eachStack(components.get(key), visit);
			}
		}
	}

	/**
	 * Saved data without some of the items in it, as if somebody had taken them out.
	 *
	 * @param places  names the stacks in it, as {@link BlockCopies#forEachStack} does
	 * @param amounts how many of each; what is not there is not missed
	 * @param over    gets what lies in a box that goes and is not among the amounts
	 * @return the same object if there is none of them in it
	 */
	public static CompoundTag without(CompoundTag saved, BiConsumer<CompoundTag, ObjIntConsumer<CompoundTag>> places,
			Map<ItemForm, Long> amounts, HolderLookup.Provider registries, List<ItemStack> over) {
		CompoundTag changed = saved.copy();
		Set<Tag> gone = Collections.newSetFromMap(new IdentityHashMap<>());
		CompoundTag parts = changed.getCompound(BlockCopies.PARTS);
		if (OutsideContents.showsStacks(parts)) {
			// what is seen from outside is put in at the end, whatever its own data says
			boolean[] first = { true };
			OutsideContents.lower(parts, () -> {
				TakeOut takeOut = new TakeOut(amounts, registries, first[0] ? over : new ArrayList<>(), gone);
				first[0] = false;
				return (stack, count) -> takeOut.from(stack, count, true);
			});
			letGo(changed, gone, false);
		}
		else {
			TakeOut takeOut = new TakeOut(amounts, registries, over, gone);
			// a box with just that in it goes before any other of its kind; what is taken out of one is out before the next look,
			// or it would go once more with its box
			for (boolean anyBox : new boolean[] { false, true }) {
				places.accept(changed, (stack, count) -> takeOut.take(stack, count, anyBox));
				letGo(changed, gone, false);
			}
		}
		return changed.equals(saved) ? saved : changed;
	}

	private static final class TakeOut {
		private final Map<ItemForm, Long> wanted;
		private final HolderLookup.Provider registries;
		private final List<ItemStack> over;
		private final Set<Tag> gone;

		private TakeOut(Map<ItemForm, Long> amounts, HolderLookup.Provider registries, List<ItemStack> over, Set<Tag> gone) {
			this.wanted = new HashMap<>(amounts);
			this.registries = registries;
			this.over = over;
			this.gone = gone;
		}

		private void take(CompoundTag saved, int count, boolean anyBox) {
			int left = from(saved, count, anyBox);
			if (left == 0) {
				gone.add(saved);
			}
			else if (left < count) {
				SavedStack.setCount(saved, left);
			}
		}

		/**
		 * @param anyBox whether a box goes too if what is in it is not all wanted
		 * @return how many of the stack are left
		 */
		private int from(CompoundTag saved, int count, boolean anyBox) {
			ItemStack one = SavedStack.one(saved, registries);
			if (one.isEmpty() || StandProofItems.isProtected(one)) {
				return count;
			}
			Opened opened = open(one, registries);
			int out = (int) Math.min(count, wanted(opened.form()));
			Map<ItemForm, Long> inside = new HashMap<>();
			for (ItemStack inner : opened.inside()) {
				forEach(inner, (long) inner.getCount() * out, registries, (form, number) -> inside.merge(form, number, Long::sum));
			}
			if (!anyBox && inside.entrySet().stream().anyMatch(inner -> wanted(inner.getKey()) < inner.getValue())) {
				out = 0;
			}
			if (out > 0) {
				lower(opened.form(), out);
				inside.forEach((form, number) -> {
					long goes = Math.min(number, wanted(form));
					lower(form, goes);
					for (long left = number - goes; left > 0L; left -= Integer.MAX_VALUE) {
						over.add(form.stack((int) Math.min(left, Integer.MAX_VALUE)));
					}
				});
			}
			// several boxes in one stack all hold the same
			if (count - out == 1 && !opened.inside().isEmpty()) {
				forEachHeld(saved.getCompound(SavedStack.COMPONENTS), (inner, each) -> take(inner, each, anyBox));
			}
			return count - out;
		}

		private long wanted(ItemForm form) {
			return Math.max(0L, wanted.getOrDefault(form, 0L));
		}

		private void lower(ItemForm form, long by) {
			wanted.computeIfPresent(form, (known, number) -> number - by);
		}
	}

	/** Lets the holders go of the stacks that are gone. @return whether one of them was directly in this one */
	private static boolean letGo(CompoundTag holder, Set<Tag> gone, boolean inStack) {
		boolean lost = holder.getAllKeys().removeIf(key -> gone.contains(holder.get(key)));
		for (String key : holder.getAllKeys()) {
			if (holder.get(key) instanceof CompoundTag inner) {
				letGo(inner, gone, inStack || key.equals(SavedStack.COMPONENTS));
			}
			else if (holder.get(key) instanceof ListTag list) {
				letGo(list, gone, inStack, StandProofHistory.EQUIPMENT.contains(key));
			}
		}
		return lost;
	}

	private static void letGo(ListTag list, Set<Tag> gone, boolean inStack, boolean fixedPlaces) {
		// a list in a stack has no empty places
		boolean countsPlaces = fixedPlaces || !inStack
				&& list.stream().anyMatch(element -> element instanceof CompoundTag place && place.isEmpty());
		for (int index = list.size() - 1; index >= 0; index--) {
			Tag element = list.get(index);
			boolean goes = gone.contains(element);
			if (!goes && element instanceof CompoundTag place) {
				goes = letGo(place, gone, inStack)
						&& place.getAllKeys().stream().allMatch(key -> place.get(key) instanceof NumericTag);
			}
			else if (element instanceof ListTag inner) {
				letGo(inner, gone, inStack, false);
			}
			if (goes && countsPlaces) {
				list.set(index, new CompoundTag());
			}
			else if (goes) {
				list.remove(index);
			}
		}
	}
}
