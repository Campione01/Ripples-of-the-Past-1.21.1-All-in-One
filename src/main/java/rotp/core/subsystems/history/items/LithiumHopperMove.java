package rotp.core.subsystems.history.items;

import java.lang.invoke.MethodHandle;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import rotp.core.api.history.ItemWatch.HopperLinks;

/** The hopper knows the source slot. Only the helper knows which destination slot accepted the item. */
public final class LithiumHopperMove {
	// Confined to the server thread, like the item watcher. A nested transfer has its own call.
	private static LithiumHopperMove current;

	private final Container destination;
	private final ItemStack offered;
	private int slot = -1;

	private LithiumHopperMove(Container destination, ItemStack offered) {
		this.destination = destination;
		this.offered = offered;
	}

	/** Called in place of the three-argument helper by the two hopper callbacks only. */
	public static boolean transfer(Container to, ItemStack stack, Direction face, Container from, int sourceSlot,
			MethodHandle original) throws Throwable {
		boolean watch = ItemWatcher.surviving;
		var level = from instanceof HopperBlockEntity source ? source.getLevel()
				: to instanceof HopperBlockEntity destination ? destination.getLevel() : null;
		HopperLinks links = level instanceof HopperLinks listener && listener.jojo_ripples$watchHoppers() ? listener : null;
		if ((!watch && links == null) || !(level instanceof ServerLevel server) || !server.getServer().isSameThread()) {
			return (boolean) original.invokeExact(to, stack, face);
		}

		ItemStack one = watch ? stack.copyWithCount(1) : ItemStack.EMPTY;
		LithiumHopperMove outer = current;
		var move = new LithiumHopperMove(to, stack);
		current = move;
		boolean moved;
		try {
			moved = (boolean) original.invokeExact(to, stack, face);
		}
		finally {
			current = outer;
		}
		if (moved && move.slot >= 0) {
			if (watch) ItemWatcher.hopper(from, sourceSlot, to, move.slot, one, 1);
			if (links != null) links.jojo_ripples$hopperMoved(from, sourceSlot, to, move.slot);
		}
		return moved;
	}

	/** The helper can also be called on its own. Only its offer, never the one-item test copy, identifies a call. */
	public static void accepted(Container to, ItemStack stack, int slot) {
		LithiumHopperMove move = current;
		if (move != null && move.destination == to && move.offered == stack) move.slot = slot;
	}
}
