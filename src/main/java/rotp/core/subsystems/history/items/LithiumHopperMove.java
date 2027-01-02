package rotp.core.subsystems.history.items;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.Hopper;
import rotp.core.api.history.ItemWatch.HopperLinks;

/** Both hopper paths see the source slot before removal. Only Lithium's helper knows its accepting slot. */
public final class LithiumHopperMove implements AutoCloseable {
	private static LithiumHopperMove current;

	private final LithiumHopperMove outer = current;
	private final Hopper hopper;
	private final boolean watch;
	private final HopperLinks links;
	private Container from;
	private Container to;

	private LithiumHopperMove(Hopper hopper, boolean watch, HopperLinks links) {
		this.hopper = hopper;
		this.watch = watch;
		this.links = links;
		current = this;
	}

	@Nullable
	public static LithiumHopperMove open(Level level, Hopper hopper) {
		boolean watch = ItemWatcher.surviving;
		HopperLinks links = level instanceof HopperLinks listener && listener.jojo_ripples$watchHoppers() ? listener : null;
		if ((!watch && links == null) || !(level instanceof ServerLevel server) || !server.getServer().isSameThread()) return null;
		return new LithiumHopperMove(hopper, watch, links);
	}

	public static void between(Hopper hopper, Container from, Container to) {
		if (current != null && current.hopper == hopper) {
			current.from = from;
			current.to = to;
		}
	}

	/** Vanilla passes the combined chest on to addItem even when it took from the second half. */
	static Object source(Object from, Object to) {
		return current != null && current.to == to && from instanceof CompoundContainer pair && pair.contains(current.from)
				? current.from : from;
	}

	public static void accepted(Container to, int slot) {
		LithiumHopperMove move = current;
		if (move == null || move.to != to || move.from == null) return;
		Container from = move.from;
		move.from = null;
		if (move.watch) ItemWatcher.hopper(from, 0, to, slot, to.getItem(slot), 1);
		if (move.links != null) move.links.jojo_ripples$hopperMoved(from, to, slot);
	}

	@Override
	public void close() {
		current = outer;
	}
}
