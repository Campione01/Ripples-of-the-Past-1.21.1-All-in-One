package rotp.core.api.creature;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

/**
 * Who fought an owner's side lately, per owner: the beings that went for him or one of his creatures (every blow coming in,
 * before the damage pipeline settles it), those whose blows on them took health or absorption once it settled, and the
 * beings he hurt himself (his fights). Filled by the core from every hit; an add-on adds the target of its own attack
 * orders with {@link #markFight}. Kept in memory only, for {@link #WINDOW_TICKS} game ticks.
 */
public final class OwnerCombatMemory {
	public static final int WINDOW_TICKS = 200;
	private static final int MAX_HITS = 16;
	private static final int MAX_FIGHTS = 8;
	private static final Map<UUID, Memory> BY_OWNER = new ConcurrentHashMap<>();

	private OwnerCombatMemory() {}

	private record Hit(UUID attacker, UUID victim, long time) {}

	private record Fight(UUID victim, long time) {}

	private static final class Memory {
		private final ArrayDeque<Hit> hits = new ArrayDeque<>();
		private final ArrayDeque<Hit> landed = new ArrayDeque<>();
		private final ArrayDeque<Fight> fights = new ArrayDeque<>();
	}

	/**
	 * {@code attacker} went for {@code victim}, the owner himself or one of his creatures, at this game time: a blow coming
	 * in, whether or not it takes health.
	 */
	public static void recordAttack(UUID owner, UUID attacker, UUID victim, long gameTime) {
		remember(owner, attacker, victim, gameTime, false);
	}

	/**
	 * {@code attacker}'s blow on {@code victim}, the owner himself or one of his creatures, took health or absorption at
	 * this game time, once the damage pipeline settled it (hurt cooldown, blocking, armor, effects, every handler).
	 */
	public static void recordLandedAttack(UUID owner, UUID attacker, UUID victim, long gameTime) {
		remember(owner, attacker, victim, gameTime, true);
	}

	private static void remember(UUID owner, UUID attacker, UUID victim, long gameTime, boolean landed) {
		if (owner.equals(attacker)) {
			return;
		}
		Memory memory = BY_OWNER.computeIfAbsent(owner, id -> new Memory());
		synchronized (memory) {
			ArrayDeque<Hit> hits = landed ? memory.landed : memory.hits;
			hits.removeIf(hit -> hit.attacker().equals(attacker) && hit.victim().equals(victim));
			hits.addLast(new Hit(attacker, victim, gameTime));
			while (hits.size() > MAX_HITS) {
				hits.removeFirst();
			}
		}
	}

	/** The owner went for {@code victim}: he hurt it, or ordered his creatures at it. */
	public static void markFight(UUID owner, UUID victim, long gameTime) {
		if (owner.equals(victim)) {
			return;
		}
		Memory memory = BY_OWNER.computeIfAbsent(owner, id -> new Memory());
		synchronized (memory) {
			memory.fights.removeIf(fight -> fight.victim().equals(victim));
			memory.fights.addLast(new Fight(victim, gameTime));
			while (memory.fights.size() > MAX_FIGHTS) {
				memory.fights.removeFirst();
			}
		}
	}

	/** Whether {@code who} went for the owner or one of his creatures within the window. */
	public static boolean attackedRecently(UUID owner, UUID who, long now) {
		return attackedVictim(owner, who, null, now);
	}

	/** Whether a blow of {@code who} took health or absorption from the owner or one of his creatures within the window. */
	public static boolean landedAttackRecently(UUID owner, UUID who, long now) {
		Memory memory = BY_OWNER.get(owner);
		if (memory == null) {
			return false;
		}
		synchronized (memory) {
			for (Hit hit : memory.landed) {
				if (hit.attacker().equals(who) && within(hit.time(), now)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether {@code who} went for {@code victim} (any of the owner's side for null) within the window. */
	public static boolean attackedVictim(UUID owner, UUID who, @Nullable UUID victim, long now) {
		Memory memory = BY_OWNER.get(owner);
		if (memory == null) {
			return false;
		}
		synchronized (memory) {
			for (Hit hit : memory.hits) {
				if (hit.attacker().equals(who) && (victim == null || hit.victim().equals(victim)) && within(hit.time(), now)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether {@code who} is the owner's fight within the window. */
	public static boolean isFight(UUID owner, UUID who, long now) {
		Memory memory = BY_OWNER.get(owner);
		if (memory == null) {
			return false;
		}
		synchronized (memory) {
			for (Fight fight : memory.fights) {
				if (fight.victim().equals(who) && within(fight.time(), now)) {
					return true;
				}
			}
		}
		return false;
	}

	/** The beings that went for the owner's side within the window, latest first. */
	public static List<UUID> recentAttackers(UUID owner, long now) {
		List<UUID> attackers = new ArrayList<>();
		Memory memory = BY_OWNER.get(owner);
		if (memory != null) {
			synchronized (memory) {
				Iterator<Hit> latestFirst = memory.hits.descendingIterator();
				while (latestFirst.hasNext()) {
					Hit hit = latestFirst.next();
					if (within(hit.time(), now) && !attackers.contains(hit.attacker())) {
						attackers.add(hit.attacker());
					}
				}
			}
		}
		return attackers;
	}

	/** Forgets everything: the server stopped. */
	public static void clear() {
		BY_OWNER.clear();
	}

	/** Drops the owners whose memory holds nothing within the window. */
	public static void prune(long now) {
		BY_OWNER.entrySet().removeIf(entry -> {
			Memory memory = entry.getValue();
			synchronized (memory) {
				memory.hits.removeIf(hit -> !within(hit.time(), now));
				memory.landed.removeIf(hit -> !within(hit.time(), now));
				memory.fights.removeIf(fight -> !within(fight.time(), now));
				return memory.hits.isEmpty() && memory.landed.isEmpty() && memory.fights.isEmpty();
			}
		});
	}

	private static boolean within(long time, long now) {
		return now >= time && now - time < WINDOW_TICKS;
	}
}
