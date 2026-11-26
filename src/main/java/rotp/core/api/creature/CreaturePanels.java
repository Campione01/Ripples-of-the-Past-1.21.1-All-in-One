package rotp.core.api.creature;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceFollowerRows;
import rotp.core.subsystems.creature.FollowerMenus;
import rotp.core.subsystems.creature.FollowerRosters;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * The follower panels (the owner: 獨立的生物面板, 總的指令面板), on the server. His overall panel lists all his followers
 * ({@link #rowsOf}) and gives the ones he picks their settings and orders. A follower whose profile gives it its own
 * page ({@link CommanderProfile.Builder#creaturePage}, the owner: 只有恐龍化有單獨可打開的揹包) also has a panel of its
 * own: who it is, its orders (those its profile lists for it: {@link CommanderProfile.Builder#orderList}), its settings
 * and its backpack ({@link CreatureBackpacks}). Only the owner opens and sets them, and only under a profile that takes
 * him and the creature.
 */
public final class CreaturePanels {
	/** How far from its owner a loaded follower is listed on his overall panel (one box query when his panel asks). */
	public static final double ROSTER_RADIUS = 128.0D;
	/** How near its owner a follower's backpack opens on its panel (a panel opened from afar shows no slots). */
	public static final double BACKPACK_REACH = 8.0D;
	public static final String REFUSED_NO_BACKPACK = "no_backpack";

	private record Opener(ResourceLocation id, Predicate<Mob> kinds, boolean sneakNeeded) {}

	private static final List<Opener> OPENERS = new CopyOnWriteArrayList<>();
	private static final Map<ResourceLocation, Function<ServerPlayer, List<FollowerRow>>> SOURCES = new ConcurrentHashMap<>();
	private static final Map<ResourceLocation, BiPredicate<ServerPlayer, UUID>> FORGETTERS = new ConcurrentHashMap<>();
	private static final Set<ResourceLocation> COMMANDING_STANDS = ConcurrentHashMap.newKeySet();

	static {
		registerCommandingStand(JojoMod.resLoc("gold_experience"));
		// Gold Experience's records: those away from him, and the permanent ones (view only, taken off by forget)
		registerRosterSource(JojoMod.resLoc("gold_experience"), GoldExperienceFollowerRows::rows,
				GoldExperienceFollowerRows::forget);
	}

	private CreaturePanels() {}

	/**
	 * On both sides, in the mod constructor: the users of this Stand (by its type id) find the overall follower panel
	 * among their Stand's pages in the JoJo menu.
	 */
	public static void registerCommandingStand(ResourceLocation standTypeId) {
		COMMANDING_STANDS.add(Objects.requireNonNull(standTypeId, "standTypeId"));
	}

	public static boolean isCommandingStand(@Nullable ResourceLocation standTypeId) {
		return standTypeId != null && COMMANDING_STANDS.contains(standTypeId);
	}

	/**
	 * In the mod constructor: its owner's right-click with an empty hand opens the panel of the creatures this opener
	 * takes (those of a profile with its own page), with sneak only when {@code sneakNeeded}. A click opens no other
	 * creature's panel. The first opener that takes a creature decides. An add-on that wants another click calls
	 * {@link #open} from its own interaction.
	 */
	public static synchronized void registerOpener(ResourceLocation id, Predicate<Mob> kinds, boolean sneakNeeded) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(kinds, "kinds");
		for (Opener opener : OPENERS) {
			if (opener.id().equals(id)) {
				throw new IllegalStateException("Duplicate creature panel opener: " + id);
			}
		}
		OPENERS.add(new Opener(id, kinds, sneakNeeded));
	}

	/** Whether this right-click of the creature's owner opens its panel. */
	public static boolean opensOnClick(Mob creature, boolean sneaking, boolean emptyHand) {
		if (!emptyHand) {
			return false;
		}
		for (Opener opener : OPENERS) {
			if (opener.kinds().test(creature)) {
				return sneaking || !opener.sneakNeeded();
			}
		}
		return false;
	}

	/**
	 * Opens the creature's panel for the player when he is its owner under a profile that gives it its own page, from
	 * near or afar (its backpack only within {@link #BACKPACK_REACH}); false otherwise.
	 */
	public static boolean open(ServerPlayer player, Mob creature) {
		return FollowerMenus.open(player, creature);
	}

	/** The profile under which the player may open and set this creature's panel, or null when he may not. */
	@Nullable
	public static CommanderProfile profileFor(ServerPlayer player, Mob creature) {
		if (!(creature.level() instanceof ServerLevel) || !creature.isAlive()
				|| !CreatureBonds.isBondedTo(creature, player.getUUID())) {
			return null;
		}
		return CreatureOrders.profileFor(player, creature);
	}

	/**
	 * Why the owner may not give the creature these settings (a reason: CreatureOrders.REFUSED_NOT_OWNER, _NOT_IN_PROFILE,
	 * {@link #REFUSED_NO_BACKPACK}), or null when he may. Switching off is always allowed.
	 */
	@Nullable
	public static String settingsRefusal(ServerPlayer owner, Mob creature, boolean follow, FollowerMode mode) {
		CommanderProfile profile = profileFor(owner, creature);
		if (profile == null) {
			return CreatureOrders.REFUSED_NOT_OWNER;
		}
		FollowerRules rules = profile.followerRules();
		if (follow && !rules.follow() || !rules.allows(mode)) {
			return CreatureOrders.REFUSED_NOT_IN_PROFILE;
		}
		if (mode == FollowerMode.PICKUP && !CreatureBackpacks.has(creature)) {
			return REFUSED_NO_BACKPACK;
		}
		return null;
	}

	/**
	 * Sets follow and/or mode (null leaves one as it is) on these creatures of the owner, each checked
	 * ({@link #settingsRefusal}); they then act under every order, by the numbers of the profile they were set under.
	 *
	 * @return how many were set, or the first refusal when none was
	 */
	public static OrderResult setSettings(ServerPlayer owner, Collection<? extends Mob> creatures, @Nullable Boolean follow,
			@Nullable FollowerMode mode) {
		return FollowerRosters.set(owner, creatures, follow, mode);
	}

	/** In the mod constructor: rows of the owner's followers the core cannot see loaded near him (an add-on's stored ones). */
	public static void registerRosterSource(ResourceLocation id, Function<ServerPlayer, List<FollowerRow>> rows) {
		if (SOURCES.putIfAbsent(Objects.requireNonNull(id, "id"), Objects.requireNonNull(rows, "rows")) != null) {
			throw new IllegalStateException("Duplicate follower roster source: " + id);
		}
	}

	/**
	 * As {@link #registerRosterSource(ResourceLocation, Function)}, with a way to take one of its rows off the owner's
	 * panel ({@link FollowerRow#permanent}): true when it was his and is gone from the panel, the creature left as it is.
	 */
	public static void registerRosterSource(ResourceLocation id, Function<ServerPlayer, List<FollowerRow>> rows,
			BiPredicate<ServerPlayer, UUID> forget) {
		registerRosterSource(id, rows);
		FORGETTERS.put(id, Objects.requireNonNull(forget, "forget"));
	}

	public static Collection<Function<ServerPlayer, List<FollowerRow>>> rosterSources() {
		return SOURCES.values();
	}

	/** Takes the row with this id off the owner's panel, by the source that lists it; false when none would. */
	public static boolean forget(ServerPlayer owner, UUID id) {
		for (BiPredicate<ServerPlayer, UUID> forget : FORGETTERS.values()) {
			if (forget.test(owner, id)) {
				return true;
			}
		}
		return false;
	}

	/** The owner's followers as his overall panel lists them, nearest first (built on request, never pushed). */
	public static List<FollowerRow> rowsOf(ServerPlayer owner) {
		return FollowerRosters.rowsOf(owner);
	}

	/** One loaded creature's row for its owner. */
	public static FollowerRow rowOf(ServerPlayer owner, Mob creature) {
		return FollowerRosters.row(owner, creature);
	}
}
