package rotp.addons.bnrwk;

import javax.annotation.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** The donor's "BnrwkPins" list on an item, kept under the stack's custom data. */
public final class ArmedItems {
    private ArmedItems() {}

    public static boolean isArmed(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.getUnsafe().contains(BombUtil.STORED_TAG, Tag.TAG_LIST);
    }

    /** A copy of the stored pin records, or null for an unarmed stack. */
    @Nullable
    public static ListTag getPins(ItemStack stack) {
        if (!isArmed(stack)) {
            return null;
        }
        return stack.get(DataComponents.CUSTOM_DATA).copyTag().getList(BombUtil.STORED_TAG, Tag.TAG_COMPOUND);
    }

    /** Whether a pin on the stack still runs: neither held by its carrier nor put off by an overwrite. */
    public static boolean isTicking(ItemStack stack) {
        ListTag pins = getPins(stack);
        if (pins == null) {
            return false;
        }
        for (int i = 0; i < pins.size(); i++) {
            if (!pins.getCompound(i).contains(BombUtil.HELD_FUSE_TAG) && PinPause.read(pins.getCompound(i)) == null) {
                return true;
            }
        }
        return false;
    }

    /** Writes the records, or removes them (and an emptied custom data) for a null or empty list. */
    public static void setPins(ItemStack stack, @Nullable ListTag pins) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = data != null ? data.copyTag() : new CompoundTag();
        if (pins == null || pins.isEmpty()) {
            tag.remove(BombUtil.STORED_TAG);
        }
        else {
            tag.put(BombUtil.STORED_TAG, pins);
        }
        if (tag.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
        }
        else {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
    }
}
