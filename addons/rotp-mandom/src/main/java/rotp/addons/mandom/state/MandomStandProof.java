package rotp.addons.mandom.state;

import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentHolder;

final class MandomStandProof {
    private static final TagKey<Item> PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final List<String> SLOTTED = List.of("Inventory", "EnderItems", "Items");
    private static final List<String> EQUIPMENT = List.of("HandItems", "ArmorItems");
    private static final List<String> SINGLE = List.of("body_armor_item", "SaddleItem");
    private static final String BACKPACK = "jojo_ripples:creature_backpack";

    private MandomStandProof() {}

    static boolean keepsStack(ItemStack stack) {
        if (stack.is(PROOF)) {
            return true;
        }
        var container = stack.get(DataComponents.CONTAINER);
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return container != null && container.nonEmptyStream().anyMatch(MandomStandProof::keepsStack)
                || bundle != null && bundle.itemCopyStream().anyMatch(MandomStandProof::keepsStack);
    }

    static boolean keepsSavedStack(CompoundTag stack, HolderLookup.Provider registries) {
        return !stack.isEmpty() && keepsStack(ItemStack.parseOptional(registries, stack));
    }

    static boolean hasProtectedContents(LivingEntity entity) {
        CompoundTag saved = entity.saveWithoutId(new CompoundTag());
        var registries = entity.registryAccess();
        return SINGLE.stream().anyMatch(key -> keepsSavedStack(saved.getCompound(key), registries))
                || SLOTTED.stream().anyMatch(key -> hasProtectedStack(stacks(saved, key), registries))
                || EQUIPMENT.stream().anyMatch(key -> hasProtectedStack(stacks(saved, key), registries))
                || hasProtectedStack(stacks(backpack(saved), "Items"), registries);
    }

    /** Only the present owner can supply a protected stack. Ordinary slots still come from the sample. */
    static void mergeSlots(CompoundTag sample, CompoundTag current, HolderLookup.Provider registries) {
        for (String field : SINGLE) {
            CompoundTag live = current.getCompound(field);
            if (keepsSavedStack(live, registries)) {
                sample.put(field, live.copy());
            }
            else if (keepsSavedStack(sample.getCompound(field), registries)) {
                sample.remove(field);
            }
        }
        for (String field : SLOTTED) {
            mergeSlotted(sample, current, field, registries);
        }
        for (String field : EQUIPMENT) {
            mergeEquipment(sample, current, field, registries);
        }

        CompoundTag savedPack = backpack(sample);
        CompoundTag currentPack = backpack(current);
        if (mergeSlotted(savedPack, currentPack, "Items", registries)) {
            savedPack.putInt("Slots", Math.max(savedPack.getInt("Slots"), currentPack.getInt("Slots")));
            CompoundTag attachments = sample.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            attachments.put(BACKPACK, savedPack);
            sample.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
        }
    }

    private static boolean mergeSlotted(CompoundTag sample, CompoundTag current, String field,
            HolderLookup.Provider registries) {
        ListTag saved = stacks(sample, field);
        ListTag live = stacks(current, field);
        boolean changed = saved.removeIf(stack -> keepsSavedStack((CompoundTag) stack, registries));
        for (Tag entry : live) {
            CompoundTag stack = (CompoundTag) entry;
            if (!keepsSavedStack(stack, registries)) {
                continue;
            }
            if (!stack.contains("Slot", Tag.TAG_ANY_NUMERIC)) {
                // A list without slot indices is an ordered inventory. It cannot combine positions safely.
                sample.put(field, live.copy());
                return true;
            }
            saved.removeIf(other -> ((CompoundTag) other).getByte("Slot") == stack.getByte("Slot"));
            saved.add(stack.copy());
            changed = true;
        }
        if (changed) {
            sample.put(field, saved);
        }
        return changed;
    }

    private static void mergeEquipment(CompoundTag sample, CompoundTag current, String field,
            HolderLookup.Provider registries) {
        ListTag saved = stacks(sample, field);
        ListTag live = stacks(current, field);
        boolean changed = false;
        for (int slot = 0; slot < Math.max(saved.size(), live.size()); slot++) {
            CompoundTag stack = live.getCompound(slot);
            if (keepsSavedStack(stack, registries)) {
                while (saved.size() <= slot) {
                    saved.add(new CompoundTag());
                }
                saved.set(slot, stack.copy());
                changed = true;
            }
            else if (keepsSavedStack(saved.getCompound(slot), registries)) {
                saved.set(slot, new CompoundTag());
                changed = true;
            }
        }
        if (changed) {
            sample.put(field, saved);
        }
    }

    private static boolean hasProtectedStack(ListTag stacks, HolderLookup.Provider registries) {
        return stacks.stream().anyMatch(stack -> keepsSavedStack((CompoundTag) stack, registries));
    }

    private static ListTag stacks(CompoundTag state, String field) {
        return state.getList(field, Tag.TAG_COMPOUND);
    }

    private static CompoundTag backpack(CompoundTag state) {
        return state.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound(BACKPACK);
    }
}
