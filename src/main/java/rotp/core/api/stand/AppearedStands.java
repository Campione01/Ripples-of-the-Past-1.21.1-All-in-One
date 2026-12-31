package rotp.core.api.stand;

import java.util.Set;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import rotp.core.subsystems.uniqueness.AppearedStandsData;

/**
 * This world's list of the Stands that have appeared by nature, and beside it the Stands of creatures nobody has met yet.
 * The core keeps both and shows the list on the settings screen, where an operator adds to it and takes off it; what is
 * done about a Stand that is on it, each asker's own rule says. Only one marked {@link #neverAgain} is kept away by every
 * rule, also by one that is switched off.
 *
 * <p>The list is saved with the world: a rewind of the whole world takes it back, a rewind of a place or of a few seconds
 * leaves it. All of this on the server thread, and no argument may be null; a Stand's id may be one that is not
 * installed.</p>
 */
public final class AppearedStands {
	private AppearedStands() {}

	/** The Stands on the list, in the order of their ids. A copy. */
	public static Set<ResourceLocation> listed(MinecraftServer server) {
		return AppearedStandsData.get(server).listed();
	}

	public static boolean isListed(MinecraftServer server, ResourceLocation standId) {
		return AppearedStandsData.get(server).isListed(standId);
	}

	/** Puts the Stand on the list by hand. Returns false when it was on it already. */
	public static boolean add(MinecraftServer server, ResourceLocation standId) {
		return AppearedStandsData.get(server).add(standId, false, null);
	}

	/** This creature, by its UUID, has really appeared with the Stand. Returns false when the Stand was on the list already. */
	public static boolean hasAppeared(MinecraftServer server, ResourceLocation standId, UUID creature) {
		return AppearedStandsData.get(server).add(standId, false, creature);
	}

	/**
	 * Whether the Stand is on the list, and not because this creature has appeared with it. For a creature that is back from
	 * before it was met, after a rewind that has left the list alone: its own Stand is no other's.
	 */
	public static boolean isListedForAnother(MinecraftServer server, ResourceLocation standId, UUID creature) {
		return AppearedStandsData.get(server).isListedForAnother(standId, creature);
	}

	/** Takes the Stand off the list, whatever has put it there: for an operator. Returns false when it was not on it. */
	public static boolean takeOff(MinecraftServer server, ResourceLocation standId) {
		return AppearedStandsData.get(server).takeOff(standId);
	}

	/**
	 * This Stand never comes again by nature in this world, whatever the rules are set to: for one that has been erased. It
	 * stands on the list like every other, and only an operator takes it off. Whoever has the Stand now keeps it. Returns
	 * false when that was so already.
	 */
	public static boolean neverAgain(MinecraftServer server, ResourceLocation standId) {
		return AppearedStandsData.get(server).add(standId, true, null);
	}

	/** Whether {@link #neverAgain} was said of this Stand, and no operator has taken it off since. */
	public static boolean isNeverAgain(MinecraftServer server, ResourceLocation standId) {
		return AppearedStandsData.get(server).isNeverAgain(standId);
	}

	/**
	 * A creature nobody has met has this Stand while it is in the world. Not saved: whoever keeps such creatures says it
	 * again when one is loaded, and {@link #givePlaceBack} when it is gone.
	 *
	 * @param creature the creature's UUID
	 * @return whether the place is this creature's, now or already; false when another one has it
	 */
	public static boolean takePlace(MinecraftServer server, ResourceLocation standId, UUID creature) {
		return AppearedStandsData.places(server).computeIfAbsent(standId, id -> creature).equals(creature);
	}

	/** Nothing if the place is not this creature's. */
	public static void givePlaceBack(MinecraftServer server, ResourceLocation standId, UUID creature) {
		AppearedStandsData.places(server).remove(standId, creature);
	}

	/** Whether a creature nobody has met has this Stand now. */
	public static boolean isPlaceTaken(MinecraftServer server, ResourceLocation standId) {
		return AppearedStandsData.places(server).containsKey(standId);
	}
}
