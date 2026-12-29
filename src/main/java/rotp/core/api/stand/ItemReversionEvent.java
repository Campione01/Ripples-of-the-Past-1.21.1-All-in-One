package rotp.core.api.stand;

import java.util.Objects;

import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Posted on the game bus before Crazy Diamond turns an item back into what it was made of, on both sides: the client asks
 * for the slot under the mouse, every tick. A listener that cancels it keeps the item as it is, and the skill does not
 * offer itself for it. Repairing the item is another matter and is not asked about. For items that no Stand power may
 * touch there is {@link StandProofItems}.
 */
public final class ItemReversionEvent extends Event implements ICancellableEvent {
	private final ItemStack stack;

	private ItemReversionEvent(ItemStack stack) {
		this.stack = Objects.requireNonNull(stack, "stack");
	}

	/** Whether a listener keeps this item, neither null nor empty, from being turned back. */
	public static boolean isRefused(ItemStack stack) {
		return NeoForge.EVENT_BUS.post(new ItemReversionEvent(stack)).isCanceled();
	}

	/** The item itself, not a copy: to be read only. Never null, never empty. */
	public ItemStack getStack() {
		return stack;
	}
}
