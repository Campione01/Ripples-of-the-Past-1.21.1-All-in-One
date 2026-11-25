package rotp.core.subsystems.creature;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.INBTSerializable;

/** A follower's backpack (attachment {@code jojo_ripples:creature_backpack}): its items, saved with it. */
@ApiStatus.Internal
public final class CreatureBackpack implements INBTSerializable<CompoundTag> {
	private SimpleContainer items = new SimpleContainer(0);

	public SimpleContainer items() {
		return items;
	}

	/** Gives it this many slots; what no longer fits falls where the creature stands. */
	public void resize(Mob mob, int slots) {
		if (slots == items.getContainerSize()) {
			return;
		}
		SimpleContainer next = new SimpleContainer(slots);
		for (int i = 0; i < items.getContainerSize(); i++) {
			ItemStack stack = items.getItem(i);
			if (!stack.isEmpty()) {
				ItemStack left = next.addItem(stack);
				if (!left.isEmpty() && !mob.level().isClientSide()) {
					mob.spawnAtLocation(left);
				}
			}
		}
		items = next;
	}

	/** Puts the stack in; what does not fit is left in the returned stack. */
	public ItemStack add(ItemStack stack) {
		return items.addItem(stack);
	}

	public boolean hasRoomFor(ItemStack stack) {
		return items.canAddItem(stack);
	}

	public void dropAll(Mob mob) {
		for (int i = 0; i < items.getContainerSize(); i++) {
			ItemStack stack = items.removeItemNoUpdate(i);
			if (!stack.isEmpty()) {
				mob.spawnAtLocation(stack);
			}
		}
	}

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag tag = new CompoundTag();
		NonNullList<ItemStack> list = NonNullList.withSize(items.getContainerSize(), ItemStack.EMPTY);
		for (int i = 0; i < list.size(); i++) {
			list.set(i, items.getItem(i));
		}
		tag.putInt("Slots", list.size());
		ContainerHelper.saveAllItems(tag, list, provider);
		return tag;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
		int slots = Math.max(0, Math.min(54, tag.getInt("Slots")));
		NonNullList<ItemStack> list = NonNullList.withSize(slots, ItemStack.EMPTY);
		ContainerHelper.loadAllItems(tag, list, provider);
		items = new SimpleContainer(slots);
		for (int i = 0; i < slots; i++) {
			items.setItem(i, list.get(i));
		}
	}
}
