package rotp.addons.kingcrimson.epitaph.replay;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.image.StandProofHistory;

/** Keeps live protected items out of Epitaph's recorded item changes. */
public final class EpitaphProtectedItems {
    private EpitaphProtectedItems() {}

    static boolean protects(ItemStack stack) {
        return StandProofHistory.keepsStack(stack);
    }

    public static boolean protectsDrop(@Nullable Entity entity) {
        return entity instanceof ItemEntity item && protects(item.getItem());
    }

    /**
     * Whether the entity is a protected item itself, in whatever form it lies or flies: no prediction takes part in it. It
     * may be saved for the answer, so this is not for every tick.
     */
    public static boolean protectsItself(@Nullable Entity entity) {
        return protectsDrop(entity) || StandProofHistory.isItself(entity);
    }

    /** The same for one that is about to be made of recorded data. */
    static boolean protectsItself(Entity made, CompoundTag data) {
        if (made instanceof ItemEntity) {
            return protectsSavedStack(data.getCompound("Item"), made.registryAccess());
        }
        CompoundTag named = data.copy();
        named.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(made.getType()).toString());
        return StandProofHistory.wasItself(named, made.registryAccess());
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

    /** What it holds, wears and carries, the stacks themselves and empty ones among them. Some of it falls when it dies. */
    public static List<ItemStack> nativeDropStacks(LivingEntity living) {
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

    /**
     * Historical stacks are excluded and live protected slots take precedence over the recorded contents. What is recorded
     * in such a slot moves to where the stack lay in the record.
     *
     * @param data    what the body is about to load
     * @param current what it is now, empty for one that has just come into being
     * @return what is recorded and has no place in it any more, to be laid down where it is
     */
    static List<ItemStack> prepareEntityState(Entity body, CompoundTag data, CompoundTag current) {
        // How many slots it has shows in its saved data only together with its kind.
        data.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()).toString());
        List<ItemStack> displaced = new ArrayList<>();
        StandProofHistory.restoreSlots(data, current, body.registryAccess(), displaced);
        filterOffers(data.getCompound("Offers"), body.registryAccess());
        return displaced;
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
