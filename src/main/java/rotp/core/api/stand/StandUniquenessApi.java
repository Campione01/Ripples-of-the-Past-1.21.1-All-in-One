package rotp.core.api.stand;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import rotp.core.JojoModConfig;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.subsystems.uniqueness.StandFamilies;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * The Stand uniqueness rules for add-ons (RotpAddonApi.FEATURE_STAND_UNIQUENESS_V1): no two users of one Stand at the same
 * time, by any means, be they players or creatures. Between two players that holds on a dedicated server or in a world open
 * to LAN. The core enforces it at every Stand change (the mutation veto {@code jojo_ripples:stand_uniqueness}, then a last
 * check inside the power) and when a creature comes into the world with a Stand; an add-on asks first so that it spends
 * nothing and says why.
 *
 * <p>One Stand is one family: data/&lt;namespace&gt;/stand_families/&lt;name&gt;.json, {"members": [Stand ids]}, merged
 * across packs like a tag ("replace": true starts over, "unique": false exempts the members). Players count online and
 * offline; fake players never count. A Stand a player has given up for a time stays his while it is reserved. Creatures
 * count in unloaded chunks too, copies, likenesses ({@link ShowsAnothersStand}) and simulations never; one that nobody has
 * met yet ({@link AppearedStands#isUnmet}) loses its Stand to whoever gets it.</p>
 */
public final class StandUniquenessApi {
	public enum MultiplayerMode {
		/** A dedicated server, or an integrated one while it is open to LAN. */
		AUTO,
		ALWAYS,
		NEVER
	}

	public enum Identity {
		/** One Stand per family (forms, acts, evolutions). */
		FAMILY,
		/** Every Stand id on its own. */
		STAND_ID
	}

	/** Where rule 1 applies. Arrows and spawns always; random mob commands and Stand abilities by the setting. */
	public enum MobRuleScope {
		ARROW_AND_SPAWN,
		WITH_RANDOM_COMMANDS,
		ALL_RANDOM
	}

	/** A mob whose Stand is fixed (Boy II Man's kid, Coco Jumbo's Mr. President) when a player holds that Stand. */
	public enum FixedStandMobPolicy {
		/** No conversion into such a mob and no grant. */
		SKIP,
		/** The mob comes, without its Stand. */
		NO_STAND,
		/** Rule 1 does not apply to it. */
		EXEMPT
	}

	/** For an entity's class: its Stand is somebody else's, shown on it (a decoy). It is no second user and keeps it from nobody. */
	public interface ShowsAnothersStand {}

	/** What gives a mob its Stand. */
	public enum MobStandSource {
		ARROW,
		SPAWN,
		RANDOM_COMMAND,
		STAND_ABILITY,
		LIFEFORM_COPY
	}

	public static boolean isLifeformCopy(LivingEntity entity) {
		return rotp.core.api.creature.LifeformCopies.isCopy(entity);
	}

	private StandUniquenessApi() {}

	public static boolean isMultiplayer(MinecraftServer server) {
		return StandUniqueness.isMultiplayer(server);
	}

	/** The identity uniqueness compares: the Stand's family, or the id itself with standIdentity STAND_ID. */
	public static ResourceLocation identityOf(ResourceLocation standId) {
		return StandFamilies.identityOf(standId);
	}

	public static boolean isSameStand(ResourceLocation first, ResourceLocation second) {
		return identityOf(first).equals(identityOf(second));
	}

	/** Random awakenings skip this exact Stand while a disc holds it. Installing the disc remains possible. */
	public static boolean isOnExcludedDisc(MinecraftServer server, ResourceLocation standId) {
		return server != null && JojoModConfig.getCommonConfigInstance(false).excludeDiscStands.get()
				&& ServerDuplicateCounter.StandHolders.get(server).getOnDisc(standId) > 0;
	}

	/** Whether this player may get this Stand now. True for a Stand of his own family, an evolution or a form. */
	public static boolean canPlayerGain(ServerPlayer player, ResourceLocation standId) {
		return StandUniqueness.canPlayerGain(player, standId);
	}

	/**
	 * Whether this player or creature, whatever Stand it has now, may get this one: nobody else has it, or it is of its own
	 * family. Server thread. True for whoever the rules do not count (a fake player, a copy).
	 */
	public static boolean canGain(LivingEntity user, ResourceLocation standId) {
		return StandUniqueness.blockingHolder(user, standId) == null;
	}

	/**
	 * For a Stand that can be in the world without being in anybody's power (on somebody's back, loose): while it is, nobody
	 * else gets it, whatever the settings say. Called once a Stand while the mod is made.
	 *
	 * @param holder asked on the server thread: the UUID of whoever has the Stand, or of the Stand's own body while it is with
	 *               nobody; null while it is not in the world
	 * @throws IllegalStateException if somebody has told that of this Stand already
	 */
	public static void registerOutsideHolder(ResourceLocation standId, Function<MinecraftServer, UUID> holder) {
		StandUniqueness.registerOutsideHolder(standId, holder);
	}

	/** Whether a creature's Stand is kept from others, and theirs from it: the server's setting. */
	public static boolean creaturesCount() {
		return CreatureStands.count();
	}

	/** The refusal to show the player when somebody else has the Stand; empty when he may get it. */
	public static Optional<Component> refusal(ServerPlayer player, ResourceLocation standId) {
		return StandUniqueness.refusal(player, standId);
	}

	/** Rule 2 for an exact destination form, even when the player already holds its family. */
	public static Optional<Component> exactStandRefusal(ServerPlayer player, ResourceLocation standId) {
		return StandUniqueness.exactStandRefusal(player, standId);
	}

	public static <T> List<T> filterForPlayer(ServerPlayer player, List<T> pool, Function<T, ResourceLocation> standId) {
		return StandUniqueness.filterForPlayer(player, pool, standId);
	}

	public static List<StandType> filterForPlayer(ServerPlayer player, List<StandType> pool) {
		return filterForPlayer(player, pool, StandType::getId);
	}

	/** Whether a mob that has no Stand may get this one from this source; for one that has, see {@link #canGain}. */
	public static boolean canMobGain(MinecraftServer server, ResourceLocation standId, MobStandSource source) {
		return StandUniqueness.canMobGain(server, standId, source);
	}

	/** Rule 1 for a mob whose Stand is fixed, after fixedStandMobsWhenBlocked. */
	public static boolean canFixedStandMobGain(MinecraftServer server, ResourceLocation standId, MobStandSource source) {
		return StandUniqueness.canFixedStandMobGain(server, standId, source);
	}

	public static FixedStandMobPolicy fixedStandMobPolicy() {
		return StandUniqueness.fixedStandMobPolicy();
	}

	public static <T> List<T> filterForMob(MinecraftServer server, List<T> pool, Function<T, ResourceLocation> standId,
			MobStandSource source) {
		return StandUniqueness.filterForMob(server, pool, standId, source);
	}

	public static List<StandType> filterForMob(MinecraftServer server, List<StandType> pool, MobStandSource source) {
		return filterForMob(server, pool, StandType::getId, source);
	}

	/**
	 * Keeps a Stand the player was made to give up as his, under a key of the caller's (its namespace first), until
	 * {@link #release} or until he gets a Stand of another family: a custody, an erasure that can be undone. Call it after
	 * the Stand left him. Fake players are ignored.
	 */
	public static void reserve(ServerPlayer owner, ResourceLocation standId, String key) {
		StandUniqueness.reserve(owner, standId, key);
	}

	/** Ends a reservation; call it after the Stand came back to him, or once it is gone for good. */
	public static boolean release(MinecraftServer server, UUID owner, String key) {
		return StandUniqueness.release(server, owner, key);
	}

	/**
	 * Rebuilds the registry of held Stands from the players' own data (online players' powers, offline players' saved
	 * files). Call it on the server thread after anything restored or edited the players' files behind the registry's
	 * back. The core's whole-world rewind (WorldHistory) needs no call: it settles the registry itself, player by player.
	 * Returns the number of players whose entry changed.
	 */
	public static int resyncFromPlayerData(MinecraftServer server) {
		return StandUniqueness.resyncFromPlayerData(server);
	}

	/** Whether another player holds the Stand: a counted holder rule 1 keeps mobs from. */
	public static boolean isHeldByAPlayer(MinecraftServer server, ResourceLocation standId) {
		return StandUniqueness.otherHolder(server, standId, null) != null;
	}

	/** Whether the entity is a player the rules count: a server player on the server's list, not a fake player. */
	public static boolean isCountedPlayer(LivingEntity entity) {
		return StandUniqueness.isCounted(entity);
	}
}
