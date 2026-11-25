package rotp.core.subsystems.creature;

import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.init.ModContainers;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A follower's own panel, as a menu: its backpack's slots (when it has one and its owner stands within
 * CreaturePanels#BACKPACK_REACH) above his inventory, the way a chest's are, so the server keeps every item move. Valid
 * while the creature lives, is his, and is in his level (and near him while its slots are shown).
 */
@ApiStatus.Internal
public final class FollowerMenu extends AbstractContainerMenu {
	public static final int ROW = 9;
	public static final int MAX_SLOTS = 54;
	private final Container backpack;
	@Nullable private final Mob creature;
	private final int creatureId;
	private final UUID creatureUuid;
	private final int backpackSlots;

	/** The client's copy: the creature by its network id and UUID (it may be too far for the client to have it). */
	public FollowerMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf buf) {
		this(containerId, inventory, buf.readVarInt(), buf.readUUID(),
				Math.max(0, Math.min(MAX_SLOTS, buf.readVarInt())) / ROW * ROW, null, null);
	}

	FollowerMenu(int containerId, Inventory inventory, int creatureId, UUID creatureUuid, int backpackSlots,
			@Nullable Mob creature, @Nullable Container backpack) {
		super(ModContainers.FOLLOWER.get(), containerId);
		this.creatureId = creatureId;
		this.creatureUuid = creatureUuid;
		this.creature = creature;
		this.backpackSlots = backpackSlots;
		this.backpack = backpack != null ? backpack : new SimpleContainer(backpackSlots);
		int rows = backpackSlots / ROW;
		for (int row = 0; row < rows; row++) {
			for (int column = 0; column < ROW; column++) {
				addSlot(new Slot(this.backpack, column + row * ROW, 8 + column * 18, 18 + row * 18));
			}
		}
		int playerTop = 18 + rows * 18 + 14;
		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < ROW; column++) {
				addSlot(new Slot(inventory, column + row * ROW + ROW, 8 + column * 18, playerTop + row * 18));
			}
		}
		for (int column = 0; column < ROW; column++) {
			addSlot(new Slot(inventory, column, 8 + column * 18, playerTop + 58));
		}
	}

	public int creatureId() {
		return creatureId;
	}

	public UUID creatureUuid() {
		return creatureUuid;
	}

	public int backpackSlots() {
		return backpackSlots;
	}

	@Nullable
	public Entity creature(Player player) {
		return creature != null ? creature : player.level().getEntity(creatureId);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = slots.get(index);
		if (!slot.hasItem()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack copy = stack.copy();
		if (index < backpackSlots) {
			if (!moveItemStackTo(stack, backpackSlots, slots.size(), true)) {
				return ItemStack.EMPTY;
			}
		}
		else if (backpackSlots == 0 || !moveItemStackTo(stack, 0, backpackSlots, false)) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		}
		else {
			slot.setChanged();
		}
		return copy;
	}

	@Override
	public boolean stillValid(Player player) {
		if (creature == null) {
			return true;
		}
		double reach = CreaturePanels.BACKPACK_REACH + 2.0D;
		return creature.isAlive() && !creature.isRemoved() && creature.level() == player.level()
				&& CreatureBonds.isBondedTo(creature, player.getUUID())
				&& (backpackSlots == 0 || backpack instanceof BackpackView view && view.matches()
						&& creature.distanceToSqr(player) <= reach * reach);
	}
}
