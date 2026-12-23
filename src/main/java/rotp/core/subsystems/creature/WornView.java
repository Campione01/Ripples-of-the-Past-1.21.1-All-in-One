package rotp.core.subsystems.creature;

import java.util.List;

import rotp.core.api.creature.CreatureWornSlots.WornSlot;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** What a follower wears as its open panel sees it: always the add-ons' own storage of now, nothing kept here. */
final class WornView implements Container {
	private final ServerPlayer player;
	private final Mob creature;
	private final List<WornSlot> slots;

	WornView(ServerPlayer player, Mob creature, List<WornSlot> slots) {
		this.player = player;
		this.creature = creature;
		this.slots = slots;
	}

	ServerPlayer player() {
		return player;
	}

	/** Whether the creature still has every slot the panel was opened with. */
	boolean matches() {
		return slots.stream().allMatch(slot -> slot.has(creature));
	}

	@Override
	public int getContainerSize() {
		return slots.size();
	}

	@Override
	public boolean isEmpty() {
		return slots.stream().allMatch(slot -> slot.get(creature).isEmpty());
	}

	@Override
	public ItemStack getItem(int slot) {
		return slots.get(slot).get(creature);
	}

	// the stack worn stays whole until the add-on has taken it off: it may look at it once more
	@Override
	public ItemStack removeItem(int slot, int amount) {
		ItemStack worn = getItem(slot);
		if (worn.isEmpty() || amount <= 0) {
			return ItemStack.EMPTY;
		}
		ItemStack taken = worn.copy();
		slots.get(slot).set(player, creature, ItemStack.EMPTY);
		return taken;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		return removeItem(slot, 1);
	}

	// vanilla writes an emptied slot a second time, and the stack already worn again after a click that changed nothing
	@Override
	public void setItem(int slot, ItemStack stack) {
		ItemStack worn = getItem(slot);
		if (stack != worn && !(stack.isEmpty() && worn.isEmpty())) {
			slots.get(slot).set(player, creature, stack);
		}
	}

	@Override
	public int getMaxStackSize() {
		return 1;
	}

	@Override
	public void setChanged() {}

	@Override
	public boolean stillValid(Player player) {
		return true;
	}

	@Override
	public void clearContent() {
		for (int i = 0; i < slots.size(); i++) {
			setItem(i, ItemStack.EMPTY);
		}
	}
}
