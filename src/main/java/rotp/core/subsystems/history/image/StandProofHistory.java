package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.api.stand.StandProofItems;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.OutsideContents;
import rotp.core.subsystems.time.ForeignMotion;

public final class StandProofHistory {
	private static final List<String> SLOTTED = List.of("Inventory", "EnderItems", "Items");
	private static final List<String> EQUIPMENT = List.of("HandItems", "ArmorItems");
	private static final List<String> SINGLE = List.of("Item", "RecordItem", "item", "body_armor_item", "SaddleItem");
	private static final String BACKPACK = "jojo_ripples:creature_backpack";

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

	/** A protected slot belongs to its current carrier. The image cannot supply that stack or replace its slot. */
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
		boolean changed = prior.removeIf(tag -> protectedTag((CompoundTag) tag, registries));
		if (live.stream().anyMatch(tag -> !((CompoundTag) tag).contains("Slot", Tag.TAG_ANY_NUMERIC))
				&& live.stream().anyMatch(tag -> protectedTag((CompoundTag) tag, registries))) {
			image.put(field, live.copy());
			return true;
		}
		for (Tag element : live) {
			CompoundTag slot = (CompoundTag) element;
			if (protectedTag(slot, registries)) {
				// a chest of another mod may have more places than a byte can number
				prior.removeIf(tag -> ((CompoundTag) tag).getInt("Slot") == slot.getInt("Slot"));
				prior.add(slot.copy());
				changed = true;
			}
		}
		if (changed) {
			image.put(field, prior);
		}
		return changed;
	}

	private static void mergeEquipment(CompoundTag image, CompoundTag current, String field,
			HolderLookup.Provider registries) {
		ListTag prior = image.getList(field, Tag.TAG_COMPOUND);
		ListTag now = current.getList(field, Tag.TAG_COMPOUND);
		boolean changed = false;
		for (int index = 0; index < Math.max(prior.size(), now.size()); index++) {
			CompoundTag live = now.getCompound(index);
			if (protectedTag(live, registries)) {
				while (prior.size() <= index) {
					prior.add(new CompoundTag());
				}
				prior.set(index, live.copy());
				changed = true;
			}
			else if (protectedTag(prior.getCompound(index), registries)) {
				prior.set(index, new CompoundTag());
				changed = true;
			}
		}
		if (changed) {
			image.put(field, prior);
		}
	}

	private static boolean protectedTag(CompoundTag saved, HolderLookup.Provider registries) {
		return !saved.isEmpty() && keepsStack(ItemStack.parseOptional(registries, saved));
	}
}
