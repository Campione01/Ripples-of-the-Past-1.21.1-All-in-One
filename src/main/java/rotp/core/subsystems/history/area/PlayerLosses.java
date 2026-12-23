package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.google.common.base.Suppliers;

import rotp.core.subsystems.history.area.Things.Kind;
import rotp.core.subsystems.history.area.Things.Thing;
import rotp.core.subsystems.history.image.AttachmentHistory;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * What a player has parted with around a place since a moment, and what they have come by there. The trail has looked into
 * their bag every second; what changed between two looks changed there if they were near at one of them.
 */
final class PlayerLosses {
	private record Look(boolean isNear, Supplier<Map<Thing, Long>> bag) {}

	private final UUID player;
	/** How many fewer they have of exactly this; below zero if they have more. */
	private final Map<Thing, Long> fewer = new LinkedHashMap<>();
	private final Map<Kind, Long> lost = new HashMap<>();
	private final Map<Kind, Long> gained = new HashMap<>();
	/** Of the forms of a kind, those that were lost and not only changed by use. */
	private final Map<Thing, Long> lostForms = new HashMap<>();

	/**
	 * @param seen   how the player was seen since the moment, in the order of time
	 * @param isNear whether somebody who stands there can reach into the place
	 */
	PlayerLosses(ServerPlayer player, List<Trail.Sighting> seen, ServerLevel level, Predicate<BlockPos> isNear,
			Things things) {
		this.player = player.getUUID();
		List<Look> looks = new ArrayList<>();
		for (Trail.Sighting look : seen) {
			looks.add(new Look(isNear.test(BlockPos.of(look.being().at())),
					Suppliers.memoize(() -> things.in(look.being().image().data().decode()))));
		}
		CompoundTag now = AreaCopies.takeData(player);
		if (now != null) {
			looks.add(new Look(player.level() == level && isNear.test(player.blockPosition()),
					() -> things.in(AttachmentHistory.playerSnapshot(now))));
		}
		for (int index = 1; index < looks.size(); index++) {
			Look before = looks.get(index - 1);
			Look after = looks.get(index);
			if (before.isNear() || after.isNear()) {
				compare(before.bag().get(), after.bag().get());
			}
		}
	}

	private void compare(Map<Thing, Long> before, Map<Thing, Long> after) {
		Map<Thing, Long> less = new LinkedHashMap<>(before);
		after.forEach((thing, count) -> less.merge(thing, -count, Long::sum));
		less.values().removeIf(count -> count == 0L);
		less.forEach((thing, count) -> fewer.merge(thing, count, Long::sum));
		Map<Kind, Long> ofKind = sum(less);
		ofKind.forEach((kind, count) -> (count > 0L ? lost : gained).merge(kind, Math.abs(count), Long::sum));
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

	/** They made or traded something: what they gave for it is in nobody's hands, and what they got came out of none. */
	void exchanged(Map<Thing, Long> got, Map<Thing, Long> given) {
		got.forEach((thing, count) -> {
			gained.merge(thing.kind, -count, Long::sum);
			fewer.merge(thing, count, Long::sum);
			lostForms.merge(thing, count, Long::sum);
		});
		given.forEach((thing, count) -> {
			lost.merge(thing.kind, -count, Long::sum);
			fewer.merge(thing, -count, Long::sum);
		});
	}

	/** So many come back to them, with all that is in them. */
	void comesBack(Thing thing, long count) {
		noLonger(thing, count);
		thing.inside.forEach((inner, each) -> noLonger(inner, count * each));
	}

	private void noLonger(Thing thing, long count) {
		lost.merge(thing.kind, -count, Long::sum);
		fewer.merge(thing, -count, Long::sum);
		lostForms.merge(thing, -count, Long::sum);
	}

	/** @param more what they have more of now than in their bag of the moment; what they have less of comes back with that */
	void goesBack(Map<Thing, Long> more) {
		sum(more).forEach((kind, count) -> lost.merge(kind, Math.min(0L, count), Long::sum));
	}
}
