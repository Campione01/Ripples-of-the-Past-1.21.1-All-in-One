package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import rotp.core.subsystems.history.area.Things.Counted;
import rotp.core.subsystems.history.area.Things.Kind;
import rotp.core.subsystems.history.area.Things.Thing;

/**
 * What a player has parted with around a place since a moment, and what they have come by there. The trail has looked into
 * their bag every second; what changed between two looks changed there if they were near at one of them. What they have made
 * or traded in between is no loss and no gain. How much of it went into the place, and how much came out of it, is told by
 * {@link Turnover}.
 */
final class PlayerLosses {
	/**
	 * What somebody had at the end of a tick, in the trail's own count.
	 *
	 * @param isNear   whether they could reach into the place from where they stood
	 * @param isUndone whether a write has given them back since what they had before, though not from before the moment
	 */
	record Look(long tick, boolean isNear, boolean isUndone, Supplier<Map<Thing, Long>> bag) {}

	/**
	 * What became of one of their things between two looks.
	 *
	 * @param gone     how many they have parted with, as far as that can be seen
	 * @param set      how many of these they have set in the place as blocks, with their own hands
	 * @param more     how many they have come by
	 * @param isUndone whether a write has undone it, or was it: they have a claim to nothing by it and owe nothing for it
	 */
	record Change(Trail.Span span, long gone, long set, long more, boolean isUndone) {}

	/**
	 * What went between them and the place, going by the time.
	 *
	 * @param putIn       how many they may have put into it
	 * @param taken       how many they have taken out of it for sure
	 * @param takenAtMost how many it may have been
	 */
	record Share(long putIn, long taken, long takenAtMost) {
		private static final Share NOTHING = new Share(0L, 0L, 0L);
	}

	private final UUID player;
	private final Things things;
	/** Everything that changed. */
	private final Set<Thing> changed = new LinkedHashSet<>();
	/** In the order of time. */
	private final Map<Counted, List<Change>> changes = new HashMap<>();
	private final Map<Kind, Long> lost = new HashMap<>();
	/** Of the forms of a kind, those that were lost and not only changed by use. */
	private final Map<Thing, Long> lostForms = new LinkedHashMap<>();
	private final Map<Counted, Share> shares = new HashMap<>();
	/** Of somebody who goes back, how many more they have now than in their bag of the moment. */
	private final Map<Kind, Long> gained = new HashMap<>();
	/** How many of what they have lost is theirs again. */
	private final Map<Counted, Long> back = new HashMap<>();
	/** The same, by what was there for it. */
	private final Map<Kind, Long> had = new HashMap<>();
	private final Map<Thing, Long> hadAsItIs = new HashMap<>();
	private boolean goesBack;

	/**
	 * @param looks     since the moment, in the order of time
	 * @param exchanges what they made or traded since then, wherever that was
	 * @param blocks    what they have set in the place by hand since then
	 */
	PlayerLosses(UUID player, List<Look> looks, List<ComingsAndGoings.Exchange> exchanges,
			List<ComingsAndGoings.Placed> blocks, Things things) {
		this.player = player;
		this.things = things;
		for (int index = 1; index < looks.size(); index++) {
			Look before = looks.get(index - 1);
			Look after = looks.get(index);
			if (before.isNear() || after.isNear()) {
				Trail.Span span = new Trail.Span(before.tick(), after.tick());
				compare(span, after.isUndone(), before.bag().get(), after.bag().get(),
						exchanges.stream().filter(exchange -> span.contains(exchange.tick())).toList(),
						blocks.stream().filter(block -> span.contains(block.tick())).toList());
			}
		}
	}

	private void compare(Trail.Span span, boolean isUndone, Map<Thing, Long> before, Map<Thing, Long> after,
			List<ComingsAndGoings.Exchange> exchanges, List<ComingsAndGoings.Placed> blocks) {
		Map<Thing, Long> less = new LinkedHashMap<>(before);
		after.forEach((thing, count) -> less.merge(thing, -count, Long::sum));
		for (ComingsAndGoings.Exchange exchange : exchanges) {
			exchange.got().forEach(stack -> things.add(less, stack, 1));
			exchange.given().forEach(stack -> things.add(less, stack, -1));
		}
		less.values().removeIf(count -> count == 0L);
		Map<Thing, Long> set = new HashMap<>();
		for (ComingsAndGoings.Placed block : blocks) {
			Thing used = things.of(block.used());
			if (used != null) {
				set.merge(used, 1L, Long::sum);
				less.putIfAbsent(used, 0L);
			}
		}
		Map<Kind, Long> setOfKind = sum(set);
		Map<Kind, Long> gone = new HashMap<>();
		sum(less).forEach((kind, count) -> {
			Change change = change(span, count, setOfKind.getOrDefault(kind, 0L), isUndone);
			note(kind, change);
			gone.put(kind, change.gone());
		});
		less.forEach((thing, count) -> {
			if (!thing.kind.isOfOneForm) {
				note(thing, change(span, count, set.getOrDefault(thing, 0L), isUndone));
			}
		});
		if (isUndone) {
			return;
		}
		changed.addAll(less.keySet());
		gone.forEach((kind, count) -> lost.merge(kind, count, Long::sum));
		// a tool used in the same second is gone in its old form too: the lost one is rather that which the place has now
		List<Thing> forms = new ArrayList<>(less.keySet());
		forms.sort(Comparator.comparing((Thing thing) -> !set.containsKey(thing)).thenComparing(thing -> thing.gained() == 0L));
		for (Thing thing : forms) {
			long count = Math.min(Math.max(less.get(thing), set.getOrDefault(thing, 0L)), gone.get(thing.kind));
			if (count > 0L) {
				lostForms.merge(thing, count, Long::sum);
				gone.merge(thing.kind, -count, Long::sum);
			}
		}
	}

	/**
	 * @param less so many fewer they had at the end; below zero for more
	 * @param set  so many are gone for sure, whatever else they have come by at the same time
	 */
	private static Change change(Trail.Span span, long less, long set, boolean isUndone) {
		long gone = Math.max(less, set);
		return new Change(span, gone, set, gone - less, isUndone);
	}

	private void note(Counted which, Change change) {
		if (change.gone() != 0L || change.more() != 0L) {
			changes.computeIfAbsent(which, key -> new ArrayList<>()).add(change);
		}
	}

	private static Map<Kind, Long> sum(Map<Thing, Long> counts) {
		Map<Kind, Long> ofKind = new LinkedHashMap<>();
		counts.forEach((thing, count) -> ofKind.merge(thing.kind, count, Long::sum));
		return ofKind;
	}

	UUID player() {
		return player;
	}

	/** Everything they have parted with or come by, but for what is undone. */
	Set<Thing> things() {
		return changed;
	}

	/** Their changes, by what changed; each in the order of time, and with those that are undone. */
	Map<Counted, List<Change>> changes() {
		return changes;
	}

	List<Change> changes(Counted which) {
		return changes.getOrDefault(which, List.of());
	}

	/** What they have parted with between two looks. */
	Map<Kind, Long> goneIn(Trail.Span span) {
		Map<Kind, Long> gone = new HashMap<>();
		changes.forEach((which, all) -> {
			if (which instanceof Kind kind) {
				all.stream().filter(change -> change.span().equals(span) && change.gone() > 0L)
						.forEach(change -> gone.put(kind, change.gone()));
			}
		});
		return gone;
	}

	void tell(Counted which, Share share) {
		shares.put(which, share);
	}

	private Share share(Counted which) {
		return shares.getOrDefault(which, Share.NOTHING);
	}

	/** How many more of these they have taken out of the place than put into it; below zero for fewer. */
	long takenOut(Counted which) {
		return share(which).taken() - share(which).putIn();
	}

	/** How many of a kind they may have carried out of the place that nobody who goes back with it has. */
	long carriedOut(Kind kind) {
		return Math.max(0L, share(kind).takenAtMost() - share(kind).putIn() - gained.getOrDefault(kind, 0L));
	}

	// ---- what they claim

	/** How many of this form they have put into the place and not had back, others of its kind they took counted against it. */
	long due(Thing thing) {
		return Math.min(dueAtMost(thing), -takenOut(thing.kind) - back.getOrDefault(thing.kind, 0L));
	}

	/** {@link #due}, whatever they have taken. */
	long dueAtMost(Thing thing) {
		return Math.min(Math.min(lostForms.getOrDefault(thing, 0L), lost.getOrDefault(thing.kind, 0L)),
				share(thing.kind).putIn() - back.getOrDefault(thing.kind, 0L));
	}

	/**
	 * How many of exactly this they have put into the place and not had back: they may have taken a better one for it. None
	 * for who goes back, for it may be the same that comes back to them with their bag.
	 */
	long dueAsItIs(Thing thing) {
		return goesBack || thing.kind.isOfOneForm ? 0L : -takenOut(thing) - back.getOrDefault(thing, 0L);
	}

	/** For how many of a box they are short of everything that was in it, and the place has it. */
	long shortOfAllIn(Thing box) {
		return sum(box.inside).entrySet().stream().mapToLong(inner -> {
			Kind kind = inner.getKey();
			long due = Math.min(lost.getOrDefault(kind, 0L), -takenOut(kind) - back.getOrDefault(kind, 0L));
			return Math.min(kind.gained(), due) / inner.getValue();
		}).min().orElse(0L);
	}

	/** How many they were handed for which this kind was there. */
	long had(Kind here) {
		return had.getOrDefault(here, 0L);
	}

	/** How many of exactly this they were handed. */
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
		lostForms.merge(thing, -count, Long::sum);
		back.merge(thing.kind, count, Long::sum);
		back.merge(thing, count, Long::sum);
	}

	/** @param more what they have more of now than in their bag of the moment; what they have less of comes back with that */
	void goesBack(Map<Thing, Long> more) {
		goesBack = true;
		sum(more).forEach((kind, count) -> {
			lost.merge(kind, Math.min(0L, count), Long::sum);
			back.merge(kind, Math.max(0L, -count), Long::sum);
			gained.put(kind, Math.max(0L, count));
		});
	}
}
