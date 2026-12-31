package rotp.core.api.stand;

import java.util.Set;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Mob;
import rotp.core.JojoModConfig;
import rotp.core.subsystems.uniqueness.AppearedStandsData;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.subsystems.uniqueness.StandUniqueness;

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
	/** In a creature's own data ({@code getPersistentData}): the id of the Stand nobody has met it with yet. */
	public static final String UNMET_KEY = "rotp_mwp:unmet_stand";
	private static boolean lookedAfter;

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

	/** This creature has really appeared with the Stand. Returns false when the Stand was on the list already. */
	public static boolean hasAppeared(Mob creature, ResourceLocation standId) {
		return AppearedStandsData.get(creature.getServer()).add(standId, false, creature.getUUID());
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
	 * Whether what an Arrow draws for a player or creature leaves the Stand out: it is on the list and the server's setting
	 * arrowsSkipAppearedStands is on, or it never comes again. A Stand somebody names (a disc, a command) is no draw.
	 */
	public static boolean isKeptFromArrows(MinecraftServer server, ResourceLocation standId) {
		return isNeverAgain(server, standId)
				|| JojoModConfig.getCommonConfigInstance(false).arrowsSkipAppearedStands.get() && isListed(server, standId);
	}

	/**
	 * Said while a mod is made that looks after creatures nobody has met: it writes {@link #UNMET_KEY} into their own data and
	 * says of each what becomes of it. Without such a mod one that was saved as unmet counts like every other.
	 */
	public static void looksAfterTheUnmet() {
		lookedAfter = true;
	}

	/** Whether nobody has met the creature yet. Then its Stand is kept from nobody, and it gives way to whoever gets it. */
	public static boolean isUnmet(Mob creature) {
		return lookedAfter && !creature.getPersistentData().getString(UNMET_KEY).isEmpty();
	}

	/**
	 * A creature nobody has met has this Stand while it is in the world. Not saved: whoever looks after such creatures says it
	 * again when one is loaded, and {@link #givePlaceBack} when it is gone.
	 *
	 * @param giveWay called once when somebody else gets the Stand or another form of it: the creature has to lose it at once.
	 *                The place is no longer its own then
	 * @return whether the place is this creature's, now or already; false when another one has it or the Stand
	 */
	public static boolean takePlace(Mob creature, ResourceLocation standId, Runnable giveWay) {
		if (StandUniqueness.otherHolder(creature, standId, false) != null || !AppearedStandsData.takePlace(creature.getServer(),
				standId, new AppearedStandsData.Place(creature.getUUID(), giveWay))) {
			return false;
		}
		// it was given its Stand as everybody is, before anybody could say that it is unmet
		CreatureStands.sync(creature);
		return true;
	}

	/** Nothing if the place is not this creature's. */
	public static void givePlaceBack(Mob creature, ResourceLocation standId) {
		AppearedStandsData.givePlaceBack(creature.getServer(), standId, creature.getUUID());
	}

	/** Somebody has met it: no longer unmet by its own data, it has its Stand from now on as everybody has. */
	public static void hasBeenMet(Mob creature, ResourceLocation standId) {
		givePlaceBack(creature, standId);
		CreatureStands.sync(creature);
	}

	/** Whether a creature nobody has met has this Stand, or another form of it, now. */
	public static boolean isPlaceTaken(MinecraftServer server, ResourceLocation standId) {
		return AppearedStandsData.isPlaceTaken(server, standId);
	}
}
