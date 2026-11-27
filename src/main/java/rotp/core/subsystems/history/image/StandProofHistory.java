package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.api.stand.StandProofItems;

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
		return items;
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
				prior.removeIf(tag -> ((CompoundTag) tag).getByte("Slot") == slot.getByte("Slot"));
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
