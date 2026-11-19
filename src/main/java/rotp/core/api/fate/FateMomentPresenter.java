package rotp.core.api.fate;

import net.minecraft.server.level.ServerPlayer;

/**
 * Shows the one who remembers the phantom of a fated moment. The ledger calls it {@code leadTicks} before a death or
 * a large injury comes due, once per node and viewer; the core's phantom pipeline is its implementation. With none
 * set, nodes come due unannounced.
 */
@FunctionalInterface
public interface FateMomentPresenter {
	/**
	 * @param viewer    the player who remembers
	 * @param node      the node that will come due; its {@link FateNode#clip()} is the moment
	 * @param leadTicks how many ticks from now the node comes due
	 */
	void show(ServerPlayer viewer, FateNode node, int leadTicks);
}
