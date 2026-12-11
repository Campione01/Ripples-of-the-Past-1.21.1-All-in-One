package rotp.addons.ger.state;

import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentHolder;

/** The stand_proof item tag and the inventory slots in GER's rewind images. */
public final class GerStandProof {
    private static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final List<String> SINGLE = List.of(
            "Item", "item", "RecordItem", "Book", "SaddleItem", "ArmorItem", "DecorItem", "body_armor_item");
    private static final List<String> INVENTORIES = List.of("Inventory", "EnderItems", "Items");
    private static final List<String> EQUIPMENT = List.of("HandItems", "ArmorItems");
    private static final String BACKPACK = "jojo_ripples:creature_backpack";

    private GerStandProof() {}

    public static boolean keepsStack(ItemStack stack) {
        if (stack.is(STAND_PROOF)) {
            return true;
        }
        var container = stack.get(DataComponents.CONTAINER);
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return container != null && container.nonEmptyStream().anyMatch(GerStandProof::keepsStack)
                || bundle != null && bundle.itemCopyStream().anyMatch(GerStandProof::keepsStack);
    }

    static boolean hasTaggedItems() {
        return BuiltInRegistries.ITEM.getTag(STAND_PROOF).map(tag -> tag.size() > 0).orElse(false);
    }

    static boolean keepsDrop(Entity entity) {
        return entity instanceof ItemEntity item && keepsStack(item.getItem());
    }

    static boolean wasProtectedDrop(CompoundTag saved, HolderLookup.Provider registries) {
        return "minecraft:item".equals(saved.getString("id"))
                && keepsEncodedStack(saved.getCompound("Item"), registries);
    }

    static boolean hasProtectedStacks(CompoundTag saved, HolderLookup.Provider registries) {
        for (String field : SINGLE) {
            if (keepsEncodedStack(saved.getCompound(field), registries)) {
                return true;
            }
        }
        for (String field : INVENTORIES) {
            if (keepsContents(saved.getList(field, Tag.TAG_COMPOUND), registries)) {
                return true;
            }
        }
        for (String field : EQUIPMENT) {
            if (keepsContents(saved.getList(field, Tag.TAG_COMPOUND), registries)) {
                return true;
            }
        }
        return keepsContents(backpack(saved).getList("Items", Tag.TAG_COMPOUND), registries);
    }

    /** Historical stacks never supply protected items. Current protected slots take precedence. */
    static void restoreSlots(CompoundTag image, CompoundTag current, HolderLookup.Provider registries) {
        for (String field : SINGLE) {
            CompoundTag now = current.getCompound(field);
            if (keepsEncodedStack(now, registries)) {
                image.put(field, now.copy());
            }
            else if (keepsEncodedStack(image.getCompound(field), registries)) {
                image.remove(field);
            }
        }
        for (String field : INVENTORIES) {
            ListTag prior = image.getList(field, Tag.TAG_COMPOUND);
            ListTag now = current.getList(field, Tag.TAG_COMPOUND);
            // SimpleContainer inventories store their stacks in order. Other inventories encode each slot.
            boolean slotted = hasSlotNumbers(prior) && hasSlotNumbers(now);
            boolean changed = slotted ? mergeSlotted(prior, now, registries) : mergeIndexed(prior, now, registries);
            if (changed) {
                if (!slotted) {
                    // SimpleContainer loads a compact list of real stacks.
                    prior.removeIf(tag -> ((CompoundTag) tag).isEmpty());
                }
                image.put(field, prior);
            }
        }
        for (String field : EQUIPMENT) {
            ListTag prior = image.getList(field, Tag.TAG_COMPOUND);
            if (mergeIndexed(prior, current.getList(field, Tag.TAG_COMPOUND), registries)) {
                image.put(field, prior);
            }
        }
        if (keepsContents(current.getList("Items", Tag.TAG_COMPOUND), registries)) {
            // These carrier fields determine whether the saved slots will be loaded.
            image.remove("LootTable");
            image.remove("LootTableSeed");
            if (current.getBoolean("ChestedHorse")) {
                image.putBoolean("ChestedHorse", true);
                if (current.contains("Strength", Tag.TAG_ANY_NUMERIC)) {
                    image.putInt("Strength", Math.max(image.getInt("Strength"), current.getInt("Strength")));
                }
            }
        }
        CompoundTag priorBackpack = backpack(image);
        CompoundTag nowBackpack = backpack(current);
        ListTag priorItems = priorBackpack.getList("Items", Tag.TAG_COMPOUND);
        if (mergeSlotted(priorItems, nowBackpack.getList("Items", Tag.TAG_COMPOUND), registries)) {
            priorBackpack.put("Items", priorItems);
            priorBackpack.putInt("Slots", Math.max(priorBackpack.getInt("Slots"), nowBackpack.getInt("Slots")));
            var attachments = image.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            attachments.put(BACKPACK, priorBackpack);
            image.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
        }
    }

    static boolean mergeSlotted(ListTag prior, ListTag now, HolderLookup.Provider registries) {
        boolean changed = prior.removeIf(tag -> keepsEncodedStack((CompoundTag) tag, registries));
        for (Tag entry : now) {
            CompoundTag slot = (CompoundTag) entry;
            if (keepsEncodedStack(slot, registries)) {
                prior.removeIf(tag -> ((CompoundTag) tag).getInt("Slot") == slot.getInt("Slot"));
                prior.add(slot.copy());
                changed = true;
            }
        }
        return changed;
    }

    private static boolean mergeIndexed(ListTag prior, ListTag now, HolderLookup.Provider registries) {
        boolean changed = false;
        for (int index = 0; index < Math.max(prior.size(), now.size()); index++) {
            CompoundTag stack = now.getCompound(index);
            if (keepsEncodedStack(stack, registries)) {
                while (prior.size() <= index) {
                    prior.add(new CompoundTag());
                }
                prior.set(index, stack.copy());
                changed = true;
            }
            else if (keepsEncodedStack(prior.getCompound(index), registries)) {
                prior.set(index, new CompoundTag());
                changed = true;
            }
        }
        return changed;
    }

    private static boolean hasSlotNumbers(ListTag contents) {
        return contents.stream().allMatch(tag -> ((CompoundTag) tag).contains("Slot", Tag.TAG_ANY_NUMERIC));
    }

    private static CompoundTag backpack(CompoundTag saved) {
        return saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound(BACKPACK);
    }

    private static boolean keepsContents(ListTag contents, HolderLookup.Provider registries) {
        return contents.stream().anyMatch(tag -> keepsEncodedStack((CompoundTag) tag, registries));
    }

    private static boolean keepsEncodedStack(CompoundTag saved, HolderLookup.Provider registries) {
        return !saved.isEmpty() && keepsStack(ItemStack.parseOptional(registries, saved));
    }
}
