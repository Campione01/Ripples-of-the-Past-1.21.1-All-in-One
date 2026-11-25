package rotp.core.api.creature;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.subsystems.creature.FollowerMenus;
import rotp.core.subsystems.creature.FollowerRosters;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * The follower panels (the owner: 獨立的生物面板, 總的指令面板), on the server. A follower's own panel shows its owner who
 * it is, its orders (those its profile lists for it: {@link CommanderProfile.Builder#orderList}), its standing settings
 * and its backpack ({@link CreatureBackpacks}); his overall panel lists all his followers ({@link #rowsOf}) and sets
 * their settings at once. Only the owner opens and sets them, and only under a profile that takes him and the creature.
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

	private CreaturePanels() {}

	/**
	 * In the mod constructor: its owner's right-click with an empty hand opens the panel of the creatures this opener
	 * takes, with sneak only when {@code sneakNeeded}. A creature no opener takes opens it on sneak + right-click with an
	 * empty hand. The first opener that takes a creature decides. An add-on that wants another click calls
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
		return sneaking;
	}

	/**
	 * Opens the creature's panel for the player when he is its owner under a profile, from near or afar (its backpack only
	 * within {@link #BACKPACK_REACH}); false otherwise.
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

	public static Collection<Function<ServerPlayer, List<FollowerRow>>> rosterSources() {
		return SOURCES.values();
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
