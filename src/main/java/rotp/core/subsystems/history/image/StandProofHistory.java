package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PrimitiveIterator;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.api.stand.StandProofItems;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.OutsideContents;
import rotp.core.subsystems.time.ForeignMotion;

public final class StandProofHistory {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final List<String> SLOTTED = List.of("Inventory", "EnderItems", "Items");
	private static final List<String> EQUIPMENT = List.of("HandItems", "ArmorItems");
	private static final List<String> SINGLE = List.of("Item", "RecordItem", "item", "body_armor_item", "SaddleItem");
	private static final String BACKPACK = "jojo_ripples:creature_backpack";
	/** The number of the off hand in a player's saved inventory. */
	private static final int SAVED_OFF_HAND = 150;

	private StandProofHistory() {}

	public static boolean keepsStack(ItemStack stack) {
		if (StandProofItems.isProtected(stack)) {
			return true;
		}
		var container = stack.get(DataComponents.CONTAINER);
		var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		return container != null && container.nonEmptyStream().anyMatch(StandProofHistory::keepsStack)
				|| bundle != null && bundle.itemCopyStream().anyMatch(StandProofHistory::keepsStack);
	}

	public static boolean keepDrop(Entity entity) {
		return entity instanceof ItemEntity item && keepsStack(item.getItem());
	}

	public static boolean hasProtectedContents(Entity entity) {
		if (entity instanceof ItemEntity) {
			return keepDrop(entity);
		}
		CompoundTag saved = EntityImages.save(entity);
		return saved != null && hasProtectedContents(saved, entity.registryAccess());
	}

	public static boolean hasProtectedContents(CompoundTag saved, HolderLookup.Provider registries) {
		return !protectedStacks(saved, registries).isEmpty();
	}

	public static boolean wasProtectedDrop(CompoundTag saved, HolderLookup.Provider registries) {
		return saved.getString("id").equals("minecraft:item")
				&& keepsStack(ItemStack.parseOptional(registries, saved.getCompound("Item")));
	}

	/** The stacks in the places this class knows, without the protected ones. */
	public static List<ItemStack> unprotectedStacks(CompoundTag saved, HolderLookup.Provider registries) {
		List<ItemStack> items = new ArrayList<>();
		visitStacks(saved, tag -> {
			ItemStack stack = ItemStack.parseOptional(registries, tag);
			if (!stack.isEmpty() && !keepsStack(stack)) {
				items.add(stack);
			}
		});
		return items;
	}

	public static List<ItemStack> protectedStacks(CompoundTag current, HolderLookup.Provider registries) {
		List<ItemStack> items = new ArrayList<>();
		visitStacks(current, tag -> {
			ItemStack stack = ItemStack.parseOptional(registries, tag);
			if (keepsStack(stack)) {
				items.add(stack);
			}
		});
		if (current.getBoolean("ChestedHorse") && StandProofItems.isProtected(new ItemStack(Items.CHEST))) {
			items.add(new ItemStack(Items.CHEST));
		}
		items.addAll(withoutPlace(current, registries));
		return items;
	}

	/**
	 * The protected stacks that another mod's block or creature holds in a form of its own. {@link #restoreSlots} takes
	 * them out of an image, but cannot say where they belong in it: whoever replaces the carrier has to hand them on.
	 */
	public static List<ItemStack> withoutPlace(CompoundTag current, HolderLookup.Provider registries) {
		List<ItemStack> stacks = new ArrayList<>();
		if (!ownForm(current)) {
			return stacks;
		}
		visitOwnForm(current, (parent, key, value) -> collect(value, registries, stacks));
		if (current.contains(BlockCopies.PARTS, Tag.TAG_COMPOUND)) {
			List<ItemStack> known = new ArrayList<>(stacks);
			visitStacks(current, tag -> known.add(ItemStack.parseOptional(registries, tag)));
			stacks.addAll(OutsideContents.protectedItems(current.getCompound(BlockCopies.PARTS), registries, known));
		}
		return stacks;
	}

	/** Whether the saved data is another mod's: a stack can be anywhere in it. */
	private static boolean ownForm(CompoundTag saved) {
		ResourceLocation id = saved.contains("id", Tag.TAG_STRING) ? ResourceLocation.tryParse(saved.getString("id")) : null;
		return id != null && !id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)
				&& !ForeignMotion.awareMod(id.getNamespace());
	}

	private interface OwnForm {
		void at(CompoundTag parent, String key, Tag value);
	}

	// every entry but those whose slots this class knows
	private static void visitOwnForm(CompoundTag saved, OwnForm visit) {
		for (String key : List.copyOf(saved.getAllKeys())) {
			Tag value = saved.get(key);
			if (key.equals(AttachmentHolder.ATTACHMENTS_NBT_KEY) && value instanceof CompoundTag attachments) {
				for (String id : List.copyOf(attachments.getAllKeys())) {
					if (!id.equals(BACKPACK)) {
						visit.at(attachments, id, attachments.get(id));
					}
				}
			}
			else if (!key.equals(BlockCopies.PARTS) && !(SINGLE.contains(key) && value instanceof CompoundTag)
					&& !((SLOTTED.contains(key) || EQUIPMENT.contains(key)) && value instanceof ListTag)) {
				visit.at(saved, key, value);
			}
		}
	}

	private static void collect(Tag tag, HolderLookup.Provider registries, List<ItemStack> into) {
		if (tag instanceof CompoundTag compound) {
			ItemStack stack = protectedIn(compound, registries);
			if (stack.isEmpty()) {
				compound.getAllKeys().forEach(key -> collect(compound.get(key), registries, into));
			}
			else {
				into.add(stack);
			}
		}
		else if (tag instanceof ListTag list) {
			list.forEach(element -> collect(element, registries, into));
		}
	}

	private static void takeOut(CompoundTag parent, String key, Tag value, HolderLookup.Provider registries) {
		if (value instanceof CompoundTag compound) {
			if (protectedIn(compound, registries).isEmpty()) {
				for (String inner : List.copyOf(compound.getAllKeys())) {
					takeOut(compound, inner, compound.get(inner), registries);
				}
			}
			else {
				parent.remove(key);
			}
		}
		else if (value instanceof ListTag list) {
			takeOut(list, registries);
		}
	}

	private static void takeOut(ListTag list, HolderLookup.Provider registries) {
		for (int index = list.size() - 1; index >= 0; index--) {
			if (list.get(index) instanceof ListTag inner) {
				takeOut(inner, registries);
			}
			else if (list.get(index) instanceof CompoundTag compound) {
				if (protectedIn(compound, registries).isEmpty()) {
					for (String inner : List.copyOf(compound.getAllKeys())) {
						takeOut(compound, inner, compound.get(inner), registries);
					}
				}
				else if (compound.contains("Slot") || compound.contains("slot")) {
					list.remove(index);
				}
				else {
					// a list without slot numbers counts its places
					list.set(index, new CompoundTag());
				}
			}
		}
	}

	private static ItemStack protectedIn(CompoundTag tag, HolderLookup.Provider registries) {
		ResourceLocation id = tag.contains("id", Tag.TAG_STRING) ? ResourceLocation.tryParse(tag.getString("id")) : null;
		if (id == null || !BuiltInRegistries.ITEM.containsKey(id)
				|| !tag.contains("components", Tag.TAG_COMPOUND)
						&& !BuiltInRegistries.ITEM.wrapAsHolder(BuiltInRegistries.ITEM.get(id)).is(StandProofItems.TAG)) {
			return ItemStack.EMPTY;
		}
		CompoundTag one = tag.copy();
		one.putInt("count", 1);
		ItemStack stack = ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), one).result()
				.orElse(ItemStack.EMPTY);
		return !stack.isEmpty() && keepsStack(stack)
				? stack.copyWithCount(Math.max(1, tag.getInt(tag.contains("count") ? "count" : "Count"))) : ItemStack.EMPTY;
	}

	private static void visitStacks(CompoundTag saved, Consumer<CompoundTag> visit) {
		for (String field : SINGLE) {
			if (saved.contains(field, Tag.TAG_COMPOUND)) {
				visit.accept(saved.getCompound(field));
			}
		}
		for (String field : SLOTTED) {
			saved.getList(field, Tag.TAG_COMPOUND).forEach(tag -> visit.accept((CompoundTag) tag));
		}
		for (String field : EQUIPMENT) {
			saved.getList(field, Tag.TAG_COMPOUND).forEach(tag -> visit.accept((CompoundTag) tag));
		}
		saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound(BACKPACK)
				.getList("Items", Tag.TAG_COMPOUND).forEach(tag -> visit.accept((CompoundTag) tag));
	}

	/**
	 * A protected slot belongs to its current carrier. The image cannot supply that stack or replace its slot: what it has
	 * there moves to where the stack lay at the mark, or to a free slot.
	 */
	public static void restoreSlots(CompoundTag image, CompoundTag current, HolderLookup.Provider registries) {
		preserveCarrierSettings(image, current, registries);
		for (String field : SINGLE) {
			CompoundTag now = current.getCompound(field);
			if (protectedTag(now, registries)) {
				image.put(field, now.copy());
			}
			else if (protectedTag(image.getCompound(field), registries)) {
				image.remove(field);
			}
		}
		for (String field : SLOTTED) {
			mergeSlotted(image, current, field, registries);
		}
		for (String field : EQUIPMENT) {
			mergeEquipment(image, current, field, registries);
		}
		CompoundTag attachments = image.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
		CompoundTag oldBackpack = attachments.getCompound(BACKPACK);
		CompoundTag newBackpack = current.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound(BACKPACK);
		if (mergeSlotted(oldBackpack, newBackpack, "Items", registries)) {
			oldBackpack.putInt("Slots", Math.max(oldBackpack.getInt("Slots"), newBackpack.getInt("Slots")));
			attachments.put(BACKPACK, oldBackpack);
			image.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
		}
		if (ownForm(image)) {
			visitOwnForm(image, (parent, key, value) -> takeOut(parent, key, value, registries));
		}
	}

	private static void preserveCarrierSettings(CompoundTag image, CompoundTag current, HolderLookup.Provider registries) {
		boolean protectsChest = StandProofItems.isProtected(new ItemStack(Items.CHEST));
		if (protectsChest && (image.contains("ChestedHorse") || current.contains("ChestedHorse"))) {
			image.putBoolean("ChestedHorse", current.getBoolean("ChestedHorse"));
		}
		if (!hasProtectedContents(current, registries)) {
			return;
		}
		if (!current.contains("LootTable")) {
			image.remove("LootTable");
			image.remove("LootTableSeed");
		}
		if (current.getBoolean("ChestedHorse")) {
			image.putBoolean("ChestedHorse", true);
			if (current.contains("Strength")) {
				image.putInt("Strength", Math.max(current.getInt("Strength"), image.getInt("Strength")));
			}
		}
	}

	private static boolean mergeSlotted(CompoundTag image, CompoundTag current, String field,
			HolderLookup.Provider registries) {
		ListTag prior = image.getList(field, Tag.TAG_COMPOUND);
		ListTag live = current.getList(field, Tag.TAG_COMPOUND);
		if (Stream.concat(prior.stream(), live.stream())
				.anyMatch(tag -> !((CompoundTag) tag).contains("Slot", Tag.TAG_ANY_NUMERIC))) {
			// such a list does not say where its stacks lie: with a protected one in it, it stays as it is now
			boolean had = prior.removeIf(tag -> protectedTag((CompoundTag) tag, registries));
			boolean has = live.stream().anyMatch(tag -> protectedTag((CompoundTag) tag, registries));
			if (had || has) {
				image.put(field, has ? live.copy() : prior);
			}
			return had || has;
		}
		SortedMap<Integer, CompoundTag> stacks = new TreeMap<>();
		SortedMap<Integer, CompoundTag> now = new TreeMap<>();
		prior.forEach(tag -> stacks.put(slotOf((CompoundTag) tag), (CompoundTag) tag));
		live.forEach(tag -> now.put(slotOf((CompoundTag) tag), (CompoundTag) tag));
		int seen = Stream.concat(stacks.keySet().stream(), now.keySet().stream()).mapToInt(slot -> slot + 1).max().orElse(0);
		if (!mergePlaces(stacks, now, slotsOf(image, field, seen), registries)) {
			return false;
		}
		ListTag merged = new ListTag();
		stacks.forEach((slot, stack) -> {
			stack.put("Slot", stack.contains("Slot", Tag.TAG_BYTE) ? ByteTag.valueOf(slot.byteValue()) : IntTag.valueOf(slot));
			merged.add(stack);
		});
		image.put(field, merged);
		return true;
	}

	private static int slotOf(CompoundTag stack) {
		return stack.contains("Slot", Tag.TAG_BYTE) ? stack.getByte("Slot") & 0xFF : stack.getInt("Slot");
	}

	/** The slots there are for certain: a stack in any other would be gone. */
	private static IntStream slotsOf(CompoundTag carrier, String field, int seen) {
		return switch (field) {
			case "Inventory" -> IntStream.concat(IntStream.range(0, Inventory.INVENTORY_SIZE), IntStream.of(SAVED_OFF_HAND));
			case "EnderItems" -> IntStream.range(0, 27);
			default -> IntStream.range(0, Math.max(seen, switch (carrier.getString("id")) {
				case "minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "minecraft:shulker_box",
						"minecraft:chest_minecart", "minecraft:chest_boat" -> 27;
				case "minecraft:donkey", "minecraft:mule" -> 15;
				case "minecraft:llama", "minecraft:trader_llama" -> 3 * carrier.getInt("Strength");
				case "minecraft:dispenser", "minecraft:dropper", "minecraft:crafter" -> 9;
				case "minecraft:hopper", "minecraft:hopper_minecart" -> 5;
				default -> carrier.getInt("Slots");
			}));
		};
	}

	private static void mergeEquipment(CompoundTag image, CompoundTag current, String field,
			HolderLookup.Provider registries) {
		ListTag prior = image.getList(field, Tag.TAG_COMPOUND);
		ListTag live = current.getList(field, Tag.TAG_COMPOUND);
		int size = Math.max(prior.size(), live.size());
		SortedMap<Integer, CompoundTag> stacks = new TreeMap<>();
		SortedMap<Integer, CompoundTag> now = new TreeMap<>();
		for (int index = 0; index < size; index++) {
			stacks.put(index, prior.getCompound(index));
			now.put(index, live.getCompound(index));
		}
		stacks.values().removeIf(CompoundTag::isEmpty);
		if (mergePlaces(stacks, now, IntStream.range(0, size), registries)) {
			ListTag merged = new ListTag();
			for (int index = 0; index < size; index++) {
				merged.add(stacks.getOrDefault(index, new CompoundTag()));
			}
			image.put(field, merged);
		}
	}

	/**
	 * Makes one of two states of an inventory, by place: every protected stack where it lies now, all else as in the image.
	 * What the image has in such a place goes to where that stack lay then, or to a free place.
	 *
	 * @param stacks the image; becomes the result
	 * @param now    what is there now; only the protected stacks are left in it
	 * @param places the places that can be filled
	 * @return whether there is a protected stack in either
	 */
	private static boolean mergePlaces(SortedMap<Integer, CompoundTag> stacks, SortedMap<Integer, CompoundTag> now,
			IntStream places, HolderLookup.Provider registries) {
		SortedMap<Integer, CompoundTag> then = new TreeMap<>(stacks);
		then.values().removeIf(stack -> !protectedTag(stack, registries));
		now.values().removeIf(stack -> !protectedTag(stack, registries));
		if (then.isEmpty() && now.isEmpty()) {
			return false;
		}
		Map<Integer, Integer> cameFrom = new HashMap<>();
		// first those that have not moved, or one of two alike would be taken for the other
		for (boolean stayed : new boolean[] {true, false}) {
			now.forEach((place, stack) -> then.forEach((before, old) -> {
				if (place.equals(before) == stayed && sameItem(old, stack)
						&& !cameFrom.containsKey(place) && !cameFrom.containsValue(before)) {
					cameFrom.put(place, before);
				}
			}));
		}

		stacks.keySet().removeAll(then.keySet());
		SortedMap<Integer, CompoundTag> displaced = new TreeMap<>(stacks);
		displaced.keySet().retainAll(now.keySet());
		now.forEach((place, stack) -> stacks.put(place, stack.copy()));
		List<CompoundTag> left = new ArrayList<>();
		displaced.forEach((place, stack) -> {
			Integer to = cameFrom.get(place);
			while (to != null && now.containsKey(to)) {
				to = cameFrom.get(to);
			}
			if (to != null) {
				stacks.put(to, stack);
			}
			else if (cameFrom.containsKey(place) || !isNowProtected(stack, now.get(place), registries)) {
				left.add(stack);
			}
		});
		PrimitiveIterator.OfInt free = IntStream.concat(then.keySet().stream().mapToInt(Integer::intValue), places)
				.filter(place -> !stacks.containsKey(place)).iterator();
		for (CompoundTag stack : left) {
			if (free.hasNext()) {
				stacks.put(free.nextInt(), stack);
			}
			else {
				LOGGER.warn("A rewind found no free slot for {} {}, where an item proof against Stands lies now: it is gone",
						stack.getInt("count"), stack.getString("id"));
			}
		}
		return true;
	}

	/** Whether this is one and the same box, which got a protected stack into it after the mark. */
	private static boolean isNowProtected(CompoundTag then, CompoundTag now, HolderLookup.Provider registries) {
		return sameItem(then, now) && !StandProofItems.isProtected(ItemStack.parseOptional(registries, now));
	}

	private static boolean sameItem(CompoundTag one, CompoundTag other) {
		return one.getString("id").equals(other.getString("id"));
	}

	private static boolean protectedTag(CompoundTag saved, HolderLookup.Provider registries) {
		return !saved.isEmpty() && keepsStack(ItemStack.parseOptional(registries, saved));
	}
}
