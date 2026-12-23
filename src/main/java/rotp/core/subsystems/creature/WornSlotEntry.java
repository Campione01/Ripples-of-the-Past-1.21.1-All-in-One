package rotp.core.subsystems.creature;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import com.mojang.datafixers.util.Pair;

import rotp.core.api.creature.CreatureWornSlots.WornSlot;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** One worn slot of a follower's open panel. The client guesses by the item alone; the server asks the add-on each time. */
@ApiStatus.Internal
public final class WornSlotEntry extends Slot {
	@Nullable private final WornSlot kind;
	@Nullable private final Mob creature;

	/** {@code kind}: null for one this client does not know, which then stays shut; {@code creature}: null on the client. */
	WornSlotEntry(Container worn, int index, @Nullable WornSlot kind, @Nullable Mob creature) {
		super(worn, index, 0, 0);
		this.kind = kind;
		this.creature = creature;
	}

	public Component name() {
		return kind != null ? kind.name() : CommonComponents.EMPTY;
	}

	@Override
	public boolean mayPlace(ItemStack stack) {
		return kind != null && kind.fits(stack) && (creature == null
				|| container instanceof WornView worn && kind.has(creature) && kind.mayPut(worn.player(), creature));
	}

	@Override
	public boolean mayPickup(Player player) {
		return kind != null && (creature == null
				|| player instanceof ServerPlayer owner && kind.has(creature) && kind.mayTake(owner, creature));
	}

	@Override
	public int getMaxStackSize() {
		return 1;
	}

	@Override
	@Nullable
	public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
		return kind != null ? Pair.of(InventoryMenu.BLOCK_ATLAS, kind.icon()) : null;
	}
}
