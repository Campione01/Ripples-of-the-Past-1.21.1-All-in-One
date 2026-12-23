package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import rotp.core.subsystems.history.area.Things.Kind;
import rotp.core.subsystems.history.area.Things.Thing;

/**
 * What a player has parted with around a place since a moment, and what they have come by there. The trail has looked into
 * their bag every second; what changed between two looks changed there if they were near at one of them. What they have made
 * or traded in between is no loss and no gain.
 */
final class PlayerLosses {
	/**
	 * What somebody had at the end of a tick, in the trail's own count.
	 *
	 * @param isNear whether they could reach into the place from where they stood
	 */
	record Look(long tick, boolean isNear, Supplier<Map<Thing, Long>> bag) {}

	/** @param fewer so many fewer of a kind they had after that time than before it; below zero for more */
	record Change(Trail.Span span, Kind kind, long fewer) {}

	private final UUID player;
	private final Things things;
	/** How many fewer they have of exactly this; below zero if they have more. */
	private final Map<Thing, Long> fewer = new LinkedHashMap<>();
	private final Map<Kind, Long> lost = new HashMap<>();
	private final Map<Kind, Long> gained = new HashMap<>();
	/** Of the forms of a kind, those that were lost and not only changed by use. */
	private final Map<Thing, Long> lostForms = new HashMap<>();
	/** In the order of time. */
	private final List<Change> changes = new ArrayList<>();
	/** How many they have put into the place, going by the time; only of kinds somebody else has parted with too. */
	private final Map<Kind, Long> putIn = new HashMap<>();
	/** How many of what they have lost is theirs again, by the kind they lost. */
	private final Map<Kind, Long> back = new HashMap<>();
	/** The same in one round of claims, by what was there for it. */
	private final Map<Kind, Long> had = new HashMap<>();
	private final Map<Thing, Long> hadAsItIs = new HashMap<>();

	/**
	 * @param looks     since the moment, in the order of time
	 * @param exchanges what they made or traded since then, wherever that was
	 */
	PlayerLosses(UUID player, List<Look> looks, List<ComingsAndGoings.Exchange> exchanges, Things things) {
		this.player = player;
		this.things = things;
		for (int index = 1; index < looks.size(); index++) {
			Look before = looks.get(index - 1);
			Look after = looks.get(index);
			if (before.isNear() || after.isNear()) {
				compare(new Trail.Span(before.tick(), after.tick()), before.bag().get(), after.bag().get(), exchanges);
			}
		}
	}

	private void compare(Trail.Span span, Map<Thing, Long> before, Map<Thing, Long> after,
			List<ComingsAndGoings.Exchange> exchanges) {
		Map<Thing, Long> less = new LinkedHashMap<>(before);
		after.forEach((thing, count) -> less.merge(thing, -count, Long::sum));
		for (ComingsAndGoings.Exchange exchange : exchanges) {
			if (span.after() < exchange.tick() && exchange.tick() <= span.until()) {
				exchange.got().forEach(stack -> things.add(less, stack, 1));
				exchange.given().forEach(stack -> things.add(less, stack, -1));
			}
		}
		less.values().removeIf(count -> count == 0L);
		less.forEach((thing, count) -> fewer.merge(thing, count, Long::sum));
		Map<Kind, Long> ofKind = sum(less);
		ofKind.forEach((kind, count) -> {
			(count > 0L ? lost : gained).merge(kind, Math.abs(count), Long::sum);
			changes.add(new Change(span, kind, count));
		});
		// a tool used in the same second is gone in its old form too: the lost one is rather that which the place has now
		List<Thing> gone = new ArrayList<>(less.keySet());
		gone.sort(Comparator.comparing(thing -> thing.gained() == 0L));
		for (Thing thing : gone) {
			long count = Math.min(less.get(thing), ofKind.get(thing.kind));
			if (count > 0L) {
				lostForms.merge(thing, count, Long::sum);
				ofKind.merge(thing.kind, -count, Long::sum);
			}
		}
	}

	private static Map<Kind, Long> sum(Map<Thing, Long> counts) {
		Map<Kind, Long> ofKind = new HashMap<>();
		counts.forEach((thing, count) -> ofKind.merge(thing.kind, count, Long::sum));
		return ofKind;
	}

	UUID player() {
		return player;
	}

	/** Everything they have parted with or come by. */
	List<Thing> things() {
		return List.copyOf(fewer.keySet());
	}

	List<Change> changes() {
		return changes;
	}

	/** How many of exactly this they are short of. */
	long owedAsItIs(Thing thing) {
		return fewer.get(thing);
	}

	/** How many of this form they are short of, others of its kind counted against it. */
	long owed(Thing thing) {
		return Math.min(lostForms.getOrDefault(thing, 0L), -carriedOut(thing.kind));
	}

	/** How many of this form they have parted with, whatever they have come by. */
	long lost(Thing thing) {
		return Math.min(lostForms.getOrDefault(thing, 0L), lost.getOrDefault(thing.kind, 0L));
	}

	/** How many of a kind they have come by and not parted with again; below zero if they are short of it. */
	long carriedOut(Kind kind) {
		return gained.getOrDefault(kind, 0L) - lost.getOrDefault(kind, 0L);
	}

	/** For how many of a box they are short of everything that was in it, and the place has it. */
	long shortOfAllIn(Thing box) {
		return sum(box.inside).entrySet().stream().mapToLong(inner -> Math.min(inner.getKey().gained(),
				Math.min(-carriedOut(inner.getKey()), putIn(inner.getKey()))) / inner.getValue()).min().orElse(0L);
	}

	/** Tells how many of a kind they have put into the place, going by the time. */
	void putIn(Kind kind, long count) {
		putIn.put(kind, count);
	}

	/** How many of a kind they have put into the place and not had back; without limit where nobody else claims any. */
	long putIn(Kind kind) {
		return putIn.containsKey(kind) ? putIn.get(kind) - back.getOrDefault(kind, 0L) : Long.MAX_VALUE;
	}

	/** Another round of claims begins. */
	void claimAnew() {
		had.clear();
		hadAsItIs.clear();
	}

	/** How many they were handed in this round for which this kind was there. */
	long had(Kind here) {
		return had.getOrDefault(here, 0L);
	}

	/** How many of exactly this they were handed in this round. */
	long had(Thing thing) {
		return hadAsItIs.getOrDefault(thing, 0L);
	}

	/**
	 * So many come back to them, with all that is in them.
	 *
	 * @param was   what they had parted with
	 * @param comes the same, or the box it was without its contents
	 * @param here  the kind it was here as
	 */
	void comesBack(Thing was, Thing comes, long count, Kind here) {
		noLonger(was, count);
		had.merge(here, count, Long::sum);
		hadAsItIs.merge(comes, count, Long::sum);
		comes.inside.forEach((inner, each) -> {
			noLonger(inner, count * each);
			had.merge(inner.kind, count * each, Long::sum);
			hadAsItIs.merge(inner, count * each, Long::sum);
		});
	}

	private void noLonger(Thing thing, long count) {
		lost.merge(thing.kind, -count, Long::sum);
		fewer.merge(thing, -count, Long::sum);
		lostForms.merge(thing, -count, Long::sum);
		back.merge(thing.kind, count, Long::sum);
	}

	/** @param more what they have more of now than in their bag of the moment; what they have less of comes back with that */
	void goesBack(Map<Thing, Long> more) {
		sum(more).forEach((kind, count) -> {
			lost.merge(kind, Math.min(0L, count), Long::sum);
			back.merge(kind, Math.max(0L, -count), Long::sum);
		});
	}
}
