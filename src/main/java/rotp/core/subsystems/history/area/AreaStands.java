package rotp.core.subsystems.history.area;

import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.google.common.base.Suppliers;

import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * What there is only one of, when a place goes back to a moment: somebody's Stand, in themselves or on a disc. It goes
 * back with whoever has it now. Somebody who does not go back keeps it, and it does not come back with the place.
 */
final class AreaStands {
	private final MinecraftServer server;
	private final Supplier<Set<UUID>> leaving;

	/**
	 * @param leaving the players and creatures who go back or go, and every disc that is in or with something that does; asked
	 *                for once, and only if a disc or a Stand is met that somebody could have by now
	 */
	AreaStands(MinecraftServer server, Supplier<Set<UUID>> leaving) {
		this.server = server;
		this.leaving = Suppliers.memoize(leaving::get);
	}

	/**
	 * Takes out of a creature's or a player's data from the moment what somebody who does not go back has by now.
	 *
	 * @param present the same one's data now; null if they are gone
	 * @return whether something was taken out
	 */
	boolean takeOut(CompoundTag then, @Nullable CompoundTag present) {
		boolean stands = StandUniqueness.takeStandsOut(then, present, this::isHeldElsewhere);
		return takeDiscsOut(then) || stands;
	}

	/** {@link #takeOut} for what a block held. */
	boolean takeDiscsOut(CompoundTag then) {
		return SingleStacks.takeOutDiscs(then, server.registryAccess(), (disc, stand) -> !leaving.get().contains(disc)
				&& (StandHolders.get(server).isOnRecord(disc) || isHeldElsewhere(stand)));
	}

	private boolean isHeldElsewhere(ResourceLocation stand) {
		return StandUniqueness.isHeldElsewhere(server, stand, leaving.get());
	}
}
