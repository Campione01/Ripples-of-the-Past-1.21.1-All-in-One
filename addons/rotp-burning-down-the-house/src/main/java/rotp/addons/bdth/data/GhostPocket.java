package rotp.addons.bdth.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import rotp.addons.bdth.item.GhostItem;

public class GhostPocket extends SimpleContainer {
    public static final int SIZE = 27;

    public GhostPocket() {
        super(SIZE);
    }

    public static boolean accepts(ItemStack stack) {
        return stack.getItem() instanceof GhostItem;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return accepts(stack);
    }

    @Override
    public boolean canAddItem(ItemStack stack) {
        return accepts(stack) && super.canAddItem(stack);
    }

    @Override
    public ItemStack addItem(ItemStack stack) {
        return accepts(stack) ? super.addItem(stack) : stack;
    }

    public int countStacks() {
        int count = 0;
        for (int i = 0; i < getContainerSize(); ++i) {
            if (!getItem(i).isEmpty()) {
                ++count;
            }
        }
        return count;
    }

    /** The slot of the last occupied stack, or -1. */
    public int lastOccupiedSlot() {
        for (int i = getContainerSize() - 1; i >= 0; --i) {
            if (!getItem(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    public ListTag save(HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (int i = 0; i < getContainerSize(); ++i) {
            ItemStack stack = getItem(i);
            if (stack.isEmpty()) continue;
            CompoundTag slotNbt = new CompoundTag();
            slotNbt.putByte("Slot", (byte) i);
            list.add(stack.save(provider, slotNbt));
        }
        return list;
    }

    public void load(ListTag list, HolderLookup.Provider provider) {
        clearContent();
        for (int i = 0; i < list.size(); ++i) {
            CompoundTag slotNbt = list.getCompound(i);
            int slot = slotNbt.getByte("Slot") & 0xFF;
            if (slot >= getContainerSize() || !getItem(slot).isEmpty()) continue;
            ItemStack stack = ItemStack.parseOptional(provider, slotNbt);
            // only single ghost stacks belong here; anything else in a stored pocket is dropped from it
            if (accepts(stack)) {
                stack.setCount(1);
                setItem(slot, stack);
            }
        }
    }

    public static ListTag listFrom(CompoundTag nbt, String key) {
        return nbt.getList(key, Tag.TAG_COMPOUND);
    }
}
