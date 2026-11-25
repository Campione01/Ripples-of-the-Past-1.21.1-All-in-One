package rotp.core.subsystems.creature;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A follower's backpack as its open panel sees it: always the creature's backpack of now, so that a backpack resized
 * while the panel is open loses nothing (a slot it no longer has reads empty, and what is put there falls where the
 * creature stands); the panel closes at its next check.
 */
@ApiStatus.Internal
final class BackpackView implements Container {
	private final Mob creature;
	private final int slots;

	BackpackView(Mob creature, int slots) {
		this.creature = creature;
		this.slots = slots;
	}

	private Container current() {
		CreatureBackpack backpack = creature.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_BACKPACK);
		return backpack != null ? backpack.items() : null;
	}

	/** Whether the creature's backpack still has the slots the panel was opened with. */
	boolean matches() {
		Container current = current();
		return current != null && current.getContainerSize() == slots;
	}

	private boolean has(Container current, int slot) {
		return current != null && slot >= 0 && slot < current.getContainerSize();
	}

	@Override
	public int getContainerSize() {
		return slots;
	}

	@Override
	public boolean isEmpty() {
		Container current = current();
		return current == null || current.isEmpty();
	}

	@Override
	public ItemStack getItem(int slot) {
		Container current = current();
		return has(current, slot) ? current.getItem(slot) : ItemStack.EMPTY;
	}

	@Override
	public ItemStack removeItem(int slot, int amount) {
		Container current = current();
		return has(current, slot) ? current.removeItem(slot, amount) : ItemStack.EMPTY;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		Container current = current();
		return has(current, slot) ? current.removeItemNoUpdate(slot) : ItemStack.EMPTY;
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		Container current = current();
		if (has(current, slot)) {
			current.setItem(slot, stack);
		}
		else if (!stack.isEmpty() && !creature.level().isClientSide()) {
			creature.spawnAtLocation(stack);
		}
	}

	@Override
	public void setChanged() {
		Container current = current();
		if (current != null) {
			current.setChanged();
		}
	}

	@Override
	public boolean stillValid(Player player) {
		return true;
	}

	@Override
	public void clearContent() {
		Container current = current();
		if (current != null) {
			current.clearContent();
		}
	}
}
