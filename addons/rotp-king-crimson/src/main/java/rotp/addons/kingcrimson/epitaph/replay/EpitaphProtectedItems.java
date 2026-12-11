package rotp.addons.kingcrimson.epitaph.replay;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.init.ModDataAttachmentTypes;

/** Keeps live protected items out of Epitaph's recorded item changes. */
public final class EpitaphProtectedItems {
    private static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final List<String> SINGLE_STACKS = List.of("Item", "item", "body_armor_item", "SaddleItem");
    private static final List<String> EQUIPMENT = List.of("HandItems", "ArmorItems");
    private static final String BACKPACK = "jojo_ripples:creature_backpack";

    private EpitaphProtectedItems() {}

    static boolean protects(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.is(STAND_PROOF)) {
            return true;
        }
        var container = stack.get(DataComponents.CONTAINER);
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return container != null && container.nonEmptyStream().anyMatch(EpitaphProtectedItems::protects)
                || bundle != null && bundle.itemCopyStream().anyMatch(EpitaphProtectedItems::protects);
    }

    public static boolean protectsDrop(@Nullable Entity entity) {
        return entity instanceof ItemEntity item && protects(item.getItem());
    }

    static boolean protectsCarrier(Entity entity) {
        if (entity instanceof ItemEntity item) {
            return protects(item.getItem());
        }
        if (entity instanceof ItemFrame frame) {
            return protects(frame.getItem());
        }
        if (entity instanceof Display.ItemDisplay display) {
            return protects(display.getSlot(0).get());
        }
        if (entity instanceof ContainerEntity container) {
            return container.getItemStacks().stream().anyMatch(EpitaphProtectedItems::protects);
        }
        if (entity instanceof LivingEntity living) {
            if (nativeDropStacks(living).stream().anyMatch(EpitaphProtectedItems::protects)) {
                return true;
            }
            if (living instanceof Mob mob) {
                var backpack = mob.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_BACKPACK);
                return backpack != null && backpack.items().getItems().stream().anyMatch(EpitaphProtectedItems::protects);
            }
        }
        return false;
    }

    static List<ItemStack> nativeDropStacks(LivingEntity living) {
        List<ItemStack> stacks = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            stacks.add(living.getItemBySlot(slot));
        }
        if (living instanceof InventoryCarrier carrier) {
            stacks.addAll(carrier.getInventory().getItems());
        }
        if (living instanceof AbstractHorse horse) {
            stacks.add(horse.getSlot(400).get());
            for (int index = 500; ; index++) {
                SlotAccess slot = horse.getSlot(index);
                if (slot == SlotAccess.NULL) {
                    break;
                }
                stacks.add(slot.get());
            }
        }
        return stacks;
    }

    static boolean protectsSavedStack(CompoundTag stack, HolderLookup.Provider registries) {
        return protects(ItemStack.parseOptional(registries, stack));
    }

    /** Historical stacks are excluded and live protected slots take precedence over the recorded contents. */
    static void prepareEntityState(CompoundTag data, CompoundTag current, HolderLookup.Provider registries) {
        for (String field : SINGLE_STACKS) {
            CompoundTag live = current.getCompound(field);
            if (protectsSavedStack(live, registries)) {
                data.put(field, live.copy());
            } else if (protectsSavedStack(data.getCompound(field), registries)) {
                data.remove(field);
            }
        }
        for (String field : EQUIPMENT) {
            ListTag recorded = data.getList(field, Tag.TAG_COMPOUND);
            ListTag live = current.getList(field, Tag.TAG_COMPOUND);
            int slots = Math.max(recorded.size(), live.size());
            for (int slot = 0; slot < slots; slot++) {
                CompoundTag present = live.getCompound(slot);
                if (protectsSavedStack(present, registries)) {
                    while (recorded.size() <= slot) {
                        recorded.add(new CompoundTag());
                    }
                    recorded.set(slot, present.copy());
                } else if (protectsSavedStack(recorded.getCompound(slot), registries)) {
                    recorded.set(slot, new CompoundTag());
                }
            }
            if (!recorded.isEmpty()) {
                data.put(field, recorded);
            }
        }

        // InventoryCarrier saves its slots as a packed list. Its loader leaves them alone when Inventory is absent.
        if (current.getList("Inventory", Tag.TAG_COMPOUND).stream()
                .anyMatch(tag -> protectsSavedStack((CompoundTag) tag, registries))) {
            data.remove("Inventory");
        } else {
            mergeStoredSlots(data, new CompoundTag(), "Inventory", registries);
        }
        if (mergeStoredSlots(data, current, "Items", registries)) {
            data.remove("LootTable");
            data.remove("LootTableSeed");
            if (current.getBoolean("ChestedHorse")) {
                data.putBoolean("ChestedHorse", true);
                if (current.contains("Strength")) {
                    data.putInt("Strength", Math.max(data.getInt("Strength"), current.getInt("Strength")));
                }
            }
        }

        CompoundTag backpack = data.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound(BACKPACK);
        mergeStoredSlots(backpack, new CompoundTag(), "Items", registries);
        filterOffers(data.getCompound("Offers"), registries);
    }

    /** Returns whether a currently occupied protected slot had to be carried forward. */
    private static boolean mergeStoredSlots(CompoundTag data, CompoundTag current, String field,
            HolderLookup.Provider registries) {
        ListTag recorded = data.getList(field, Tag.TAG_COMPOUND);
        recorded.removeIf(tag -> protectsSavedStack((CompoundTag) tag, registries));
        boolean hasLive = false;
        for (Tag entry : current.getList(field, Tag.TAG_COMPOUND)) {
            CompoundTag stack = (CompoundTag) entry;
            if (protectsSavedStack(stack, registries)) {
                byte slot = stack.getByte("Slot");
                recorded.removeIf(tag -> ((CompoundTag) tag).getByte("Slot") == slot);
                recorded.add(stack.copy());
                hasLive = true;
            }
        }
        if (data.contains(field) || hasLive) {
            data.put(field, recorded);
        }
        return hasLive;
    }

    private static void filterOffers(CompoundTag offers, HolderLookup.Provider registries) {
        if (offers.contains("Recipes", Tag.TAG_LIST)) {
            var ops = registries.createSerializationContext(NbtOps.INSTANCE);
            offers.getList("Recipes", Tag.TAG_COMPOUND).removeIf(tag -> MerchantOffer.CODEC.parse(ops, tag).result()
                    .map(offer -> protects(offer.getItemCostA().itemStack())
                            || protects(offer.getCostB()) || protects(offer.getResult()))
                    .orElse(false));
        }
    }
}
