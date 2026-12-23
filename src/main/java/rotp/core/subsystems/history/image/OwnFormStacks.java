package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.api.stand.StandProofItems;
import rotp.core.subsystems.time.ForeignMotion;

/**
 * Items proof against Stands in the saved data of another mod's block or creature. It keeps its items under names and in
 * lists of its own, so a stack can be anywhere in it. The places that {@link StandProofHistory} knows are left to that
 * class.
 */
final class OwnFormStacks {
	private static final String ATTACHMENTS = AttachmentHolder.ATTACHMENTS_NBT_KEY;
	/** Of a stack: in here a list without slot numbers has no empty places. */
	private static final String COMPONENTS = "components";
	private static final List<String> SLOT_NAMES = List.of("Slot", "slot");

	private final HolderLookup.Provider registries;
	private final boolean boxesStay;
	/** What the carrier has now and the image does not hold yet. */
	private final List<ItemStack> there;
	private final Set<Tag> placed = Collections.newSetFromMap(new IdentityHashMap<>());

	private OwnFormStacks(CompoundTag current, HolderLookup.Provider registries, boolean boxesStay) {
		this.registries = registries;
		this.boxesStay = boxesStay;
		this.there = new ArrayList<>();
		collect(current, StandProofHistory::knowsPlace, there);
		collect(current.getCompound(ATTACHMENTS), StandProofHistory::knowsAttachment, there);
	}

	/** Whether the saved data is another mod's. */
	static boolean isIn(CompoundTag saved) {
		ResourceLocation id = saved.contains("id", Tag.TAG_STRING) ? ResourceLocation.tryParse(saved.getString("id")) : null;
		return id != null && !id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)
				&& !ForeignMotion.awareMod(id.getNamespace());
	}

	/** The items themselves, also those in a box or bundle. */
	static List<ItemStack> in(CompoundTag saved, HolderLookup.Provider registries) {
		return new OwnFormStacks(saved, registries, false).there;
	}

	/**
	 * Makes an image say of these stacks what its carrier says now: each lies where it lies now, and one the carrier no
	 * longer has is gone from the image. A stack whose place the image does not have, or gives to something else, stays
	 * out of it unless the image has the same one elsewhere: whoever makes a new carrier hands it on.
	 *
	 * @param boxesStay whether a box or bundle with such an item in it counts as one itself
	 */
	static void merge(CompoundTag image, CompoundTag current, HolderLookup.Provider registries, boolean boxesStay) {
		CompoundTag now = image.getString("id").equals(current.getString("id")) ? current : new CompoundTag();
		OwnFormStacks stacks = new OwnFormStacks(now, registries, boxesStay);
		CompoundTag attachments = image.getCompound(ATTACHMENTS);
		if (!stacks.there.isEmpty()) {
			stacks.stay(image, now, StandProofHistory::knowsPlace);
			stacks.stay(attachments, now.getCompound(ATTACHMENTS), StandProofHistory::knowsAttachment);
		}
		stacks.takeOut(image, StandProofHistory::knowsPlace, false);
		stacks.takeOut(attachments, StandProofHistory::knowsAttachment, false);
		if (attachments.isEmpty()) {
			image.remove(ATTACHMENTS);
		}
		else {
			image.put(ATTACHMENTS, attachments);
		}
	}

	private static boolean knowsNone(String key, Tag value) {
		return false;
	}

	private void collect(CompoundTag saved, BiPredicate<String, Tag> known, List<ItemStack> into) {
		for (String key : saved.getAllKeys()) {
			if (!known.test(key, saved.get(key))) {
				collect(saved.get(key), into);
			}
		}
	}

	private void collect(Tag tag, List<ItemStack> into) {
		if (tag instanceof CompoundTag compound) {
			ItemStack stack = protectedStack(compound);
			if (stack.isEmpty()) {
				collect(compound, OwnFormStacks::knowsNone, into);
			}
			else {
				into.add(stack);
			}
		}
		else if (tag instanceof ListTag list) {
			list.forEach(element -> collect(element, into));
		}
	}

	private ItemStack protectedStack(CompoundTag tag) {
		ResourceLocation id = tag.contains("id", Tag.TAG_STRING) ? ResourceLocation.tryParse(tag.getString("id")) : null;
		if (id == null || !BuiltInRegistries.ITEM.containsKey(id)
				|| !tag.contains(COMPONENTS, Tag.TAG_COMPOUND)
						&& !BuiltInRegistries.ITEM.wrapAsHolder(BuiltInRegistries.ITEM.get(id)).is(StandProofItems.TAG)) {
			return ItemStack.EMPTY;
		}
		CompoundTag one = tag.copy();
		one.putInt("count", 1);
		ItemStack stack = ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), one).result()
				.orElse(ItemStack.EMPTY);
		return !stack.isEmpty() && (boxesStay ? StandProofHistory.keepsStack(stack) : StandProofItems.isProtected(stack))
				? stack.copyWithCount(Math.max(1, tag.getInt(countName(tag)))) : ItemStack.EMPTY;
	}

	private static String countName(CompoundTag stack) {
		return stack.contains("count") ? "count" : "Count";
	}

	private boolean isProtected(@Nullable Tag tag) {
		return tag instanceof CompoundTag compound && !protectedStack(compound).isEmpty();
	}

	// ---- each where it lies now

	private void stay(CompoundTag image, CompoundTag now, BiPredicate<String, Tag> known) {
		for (String key : now.getAllKeys()) {
			Tag live = now.get(key);
			Tag then = image.get(key);
			if (known.test(key, live)) {
				continue;
			}
			if (then == null && live instanceof ListTag list) {
				ListTag slots = new ListTag();
				stay(slots, list);
				if (!slots.isEmpty()) {
					image.put(key, slots);
				}
			}
			else if (then == null && key.equals(COMPONENTS) && live instanceof CompoundTag box) {
				CompoundTag empty = new CompoundTag();
				stay(empty, box, OwnFormStacks::knowsNone);
				if (!empty.isEmpty()) {
					image.put(key, empty);
				}
			}
			else if (givesWay(then, live)) {
				if (isOnlyProtected(live)) {
					image.put(key, place(live));
				}
			}
			else {
				stayWithin(then, live);
			}
		}
	}

	private void stay(ListTag image, ListTag now) {
		boolean numbered = isNumbered(image) && isNumbered(now);
		boolean sameLength = image.size() == now.size();
		for (int index = 0; index < now.size(); index++) {
			Tag live = now.get(index);
			int at = numbered ? indexOf(image, slot(live)) : sameLength ? index : -1;
			if (at < 0) {
				if (numbered && isOnlyProtected(live)) {
					image.add(place(live));
				}
			}
			else if (givesWay(image.get(at), live)) {
				if (isOnlyProtected(live)) {
					image.set(at, place(live));
				}
			}
			else {
				stayWithin(image.get(at), live);
			}
		}
	}

	private void stayWithin(Tag then, Tag live) {
		if (then instanceof CompoundTag image && live instanceof CompoundTag now) {
			// a protected stack is no box to look into, and another thing with the same names is not the box it lies in
			if (!isProtected(now) && now.getString("id").equals(image.getString("id"))) {
				stay(image, now, OwnFormStacks::knowsNone);
			}
		}
		else if (then instanceof ListTag image && live instanceof ListTag now) {
			stay(image, now);
		}
	}

	private Tag place(Tag live) {
		Tag here = live.copy();
		List<ItemStack> stacks = new ArrayList<>();
		collect(here, stacks);
		stacks.forEach(this::takeOff);
		placed.add(here);
		return here;
	}

	/** A stack, or what one lies in with nothing beside it but numbers: {@code {Slot: 3, Item: {...}}}. */
	private boolean isOnlyProtected(Tag tag) {
		if (!(tag instanceof CompoundTag compound)) {
			return false;
		}
		if (isProtected(compound)) {
			return true;
		}
		boolean holds = false;
		for (String key : compound.getAllKeys()) {
			if (isProtected(compound.get(key))) {
				holds = true;
			}
			else if (!(compound.get(key) instanceof NumericTag)) {
				return false;
			}
		}
		return holds;
	}

	private boolean givesWay(@Nullable Tag then, Tag live) {
		return isFree(then) || isProtected(then) || then instanceof CompoundTag box && live instanceof CompoundTag now
				&& isProtected(now) && StandProofHistory.isNowProtected(box, now, registries);
	}

	private static boolean isFree(@Nullable Tag then) {
		return then == null || then instanceof CompoundTag place
				&& (SLOT_NAMES.containsAll(place.getAllKeys()) || place.getString("id").equals("minecraft:air"));
	}

	private static boolean isNumbered(ListTag list) {
		return list.stream().allMatch(element -> slot(element) != null);
	}

	@Nullable
	private static Integer slot(Tag element) {
		if (element instanceof CompoundTag compound) {
			for (String name : SLOT_NAMES) {
				if (compound.contains(name, Tag.TAG_ANY_NUMERIC)) {
					return compound.getInt(name);
				}
			}
		}
		return null;
	}

	private static int indexOf(ListTag list, @Nullable Integer slot) {
		for (int index = 0; index < list.size(); index++) {
			if (slot != null && slot.equals(slot(list.get(index)))) {
				return index;
			}
		}
		return -1;
	}

	// ---- what the carrier no longer has

	/** @param inBox whether this is a part of what lies in a box or bundle */
	private void takeOut(CompoundTag image, BiPredicate<String, Tag> known, boolean inBox) {
		for (String key : List.copyOf(image.getAllKeys())) {
			Tag value = image.get(key);
			if (!known.test(key, value) && goesOut(value, inBox || key.equals(COMPONENTS))) {
				image.remove(key);
			}
		}
	}

	private void takeOut(ListTag image, boolean inBox) {
		for (int index = image.size() - 1; index >= 0; index--) {
			Tag element = image.get(index);
			boolean held = isOnlyProtected(element);
			boolean out = goesOut(element, inBox);
			if (out && inBox || slot(element) != null && (out || held && !isOnlyProtected(element))) {
				image.remove(index);
			}
			else if (out) {
				// a list without slot numbers counts its places
				image.set(index, new CompoundTag());
			}
		}
	}

	/** Takes out what is inside. @return whether the tag itself is a stack that the carrier does not have */
	private boolean goesOut(Tag tag, boolean inBox) {
		if (placed.contains(tag)) {
			return false;
		}
		if (tag instanceof ListTag list) {
			takeOut(list, inBox);
		}
		if (!(tag instanceof CompoundTag compound)) {
			return false;
		}
		ItemStack stack = protectedStack(compound);
		if (stack.isEmpty()) {
			takeOut(compound, OwnFormStacks::knowsNone, inBox);
			return false;
		}
		int left = takeOff(stack);
		if (left > 0 && left < stack.getCount()) {
			compound.putInt(countName(compound), left);
		}
		return left == 0;
	}

	/** @return how many of these the carrier still has; they are counted once */
	private int takeOff(ItemStack stack) {
		int taken = 0;
		for (ItemStack other : there) {
			if (taken < stack.getCount() && ItemStack.isSameItemSameComponents(other, stack)) {
				int part = Math.min(other.getCount(), stack.getCount() - taken);
				other.shrink(part);
				taken += part;
			}
		}
		return taken;
	}
}
