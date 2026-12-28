package rotp.core.subsystems.history.area;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaShape;
import rotp.core.subsystems.history.area.ComingsAndGoings.What;
import rotp.core.subsystems.history.area.Things.Counted;
import rotp.core.subsystems.history.area.Things.Kind;
import rotp.core.subsystems.history.area.Things.Thing;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

/**
 * Tells by the time what each player has put into a place since a moment, and what they have taken out of it. At some ticks
 * every chunk of the place was looked at, and between two of these it is known what its blocks, its creatures and its floor
 * have come by and parted with. What merely went from one of them to another is neither, and what fell out of a broken block
 * or a dead creature was put there by nobody. Who has set a block by hand is known without all this. What a write has undone
 * since is left out: what it brought back is not gone.
 *
 * <p>If several have parted with the same at the same time, each is told as if there were nobody else, and as taken for sure
 * counts only what nothing else accounts for. So where it cannot be known, something may be there twice, but is not lost.</p>
 */
final class Turnover {
	/** How many of something the place has come by and parted with, by its times. */
	private final class Flow {
		/** What is in blocks and creatures and what lies loose. */
		private final long[] came = new long[times.length];
		private final long[] went = new long[times.length];
		/** What stands there itself: blocks nobody is known to have set by hand, and things that were set down. */
		private final long[] built = new long[times.length];
		private final long[] gone = new long[times.length];
		/** What players have come by, wherever that was. */
		private final long[] toHands = new long[times.length];

		private long builtMore(int time) {
			return Math.max(0L, built[time] - gone[time]);
		}

		/** How many players may have put in: of what was gone at the same time they may have taken as many as they came by. */
		private long mayBePutIn(int time) {
			return builtMore(time) + Math.max(0L, came[time] - Math.max(0L, went[time] - toHands[time]));
		}

		private long mustBeTaken(int time) {
			return Math.max(0L, gone[time] - built[time]) + Math.max(0L, went[time] - came[time]);
		}

		private long mayBeTaken(int time) {
			return gone[time] + went[time];
		}
	}

	/** A cell, by packed position, in one of the times. */
	private record Spot(long pos, int time) {}

	/** To look for more names than this in the data of a chest takes longer than to read it. */
	private static final int MOST_NAMES = 8;

	private final Set<Kind> kinds;
	/** The ids of their items, as saved data has them. */
	private final List<byte[]> names;
	private final Things things;
	private final ServerLevel level;
	private final AreaShape shape;
	private final AreaDelta delta;
	private final List<Trail.Past> place;
	private final Trail trail;
	/** The tick of the moment, in the trail's own count. */
	private final long start;
	/** The last tick of each time, in order; the last one is that in progress. */
	private final long[] times;
	private final Map<Counted, Flow> flows = new HashMap<>();
	/** What was in the images that were asked about; most of them are the end of one time and the beginning of the next. */
	private final Map<TagBytes, Map<Thing, Long>> held = new IdentityHashMap<>();
	private final Set<Spot> setByHand = new HashSet<>();
	/** Where something fell out of a block, and where the block is gone as well. */
	private final Set<Spot> fellOut = new HashSet<>();
	private final Set<Spot> broken = new HashSet<>();

	/**
	 * @param kinds nothing else is looked at
	 * @param delta what goes and what comes with the write
	 * @param place its chunks, all at the moment of the same tick
	 * @param trail where that is remembered
	 */
	Turnover(Set<Kind> kinds, Things things, AreaShape shape, AreaDelta delta, List<Trail.Past> place, Trail trail) {
		this.kinds = kinds;
		this.names = kinds.stream().map(kind -> BuiltInRegistries.ITEM.getKey(kind.item).toString()).distinct()
				.map(name -> name.getBytes(StandardCharsets.UTF_8)).toList();
		this.things = things;
		this.level = (ServerLevel) place.getFirst().chunk().chunk.getLevel();
		this.shape = shape;
		this.delta = delta;
		this.place = place;
		this.trail = trail;
		this.start = place.getFirst().moment().tick;
		TrailChunk any = place.getFirst().chunk();
		long[] looks = IntStream.range(place.getFirst().number() + 1, any.momentCount()).mapToLong(number -> any.moment(number).tick)
				.filter(tick -> place.stream().allMatch(part -> part.chunk().numberOf(tick) >= 0)).toArray();
		this.times = Arrays.copyOf(looks, looks.length + 1);
		this.times[looks.length] = trail.tickInProgress();
	}

	private int timeOf(long tick) {
		int found = Arrays.binarySearch(times, tick);
		return Math.min(found >= 0 ? found : -found - 1, times.length - 1);
	}

	private boolean isInside(long pos) {
		return shape.contains(BlockPos.of(pos));
	}

	private boolean isUndone(long pos, long tick) {
		return trail.comings().isUndone(level.dimension(), pos, tick);
	}

	/** Where a thing is counted: with its kind, and by itself if there are others of the kind. */
	private List<Flow> flows(Thing thing) {
		if (!kinds.contains(thing.kind)) {
			return List.of();
		}
		Flow ofKind = flows.computeIfAbsent(thing.kind, key -> new Flow());
		return thing.kind.isOfOneForm ? List.of(ofKind) : List.of(ofKind, flows.computeIfAbsent(thing, key -> new Flow()));
	}

	/** Something holds other things at the end of a time than at its beginning. */
	private void compare(int time, Map<Thing, Long> before, Map<Thing, Long> after) {
		if (before == after) {
			return;
		}
		Map<Counted, Long> more = new HashMap<>();
		after.forEach((thing, count) -> countUp(more, thing, count));
		before.forEach((thing, count) -> countUp(more, thing, -count));
		more.forEach((which, count) -> {
			if (count != 0L) {
				Flow flow = flows.computeIfAbsent(which, key -> new Flow());
				(count > 0L ? flow.came : flow.went)[time] += Math.abs(count);
			}
		});
	}

	private void countUp(Map<Counted, Long> counts, Thing thing, long count) {
		if (kinds.contains(thing.kind)) {
			counts.merge(thing.kind, count, Long::sum);
			if (!thing.kind.isOfOneForm) {
				counts.merge(thing, count, Long::sum);
			}
		}
	}

	private boolean isNamedIn(TagBytes saved) {
		return names.stream().anyMatch(saved::contains);
	}

	private Map<Thing, Long> inBlock(@Nullable TagBytes saved) {
		return saved == null ? Map.of() : held.computeIfAbsent(saved,
				image -> names.size() > MOST_NAMES || isNamedIn(image) ? things.in(image.decode()) : Map.of());
	}

	private Map<Thing, Long> onBeing(TagBytes saved) {
		return held.computeIfAbsent(saved, image -> isNamedIn(image) ? things.on(image.decode()) : Map.of());
	}

	// ---- where it looks

	/**
	 * Looks at everything that goes, goes back or is gone.
	 *
	 * @param since what happened to creatures and things after the moment
	 */
	void look(Map<UUID, ComingsAndGoings.Since> since) {
		ComingsAndGoings comings = trail.comings();
		comings.placedAfter(level.dimension(), start).forEach(block -> setByHand.add(new Spot(block.at(), timeOf(block.tick()))));
		List<ComingsAndGoings.Event> made = comings.madeAfter(level.dimension(), start).stream()
				.filter(event -> isInside(event.at()) && !isUndone(event.at(), event.tick())).toList();
		made.stream().filter(event -> event.from() == null)
				.forEach(event -> fellOut.add(new Spot(event.at(), timeOf(event.tick()))));
		for (Trail.Past part : place) {
			blocks(part);
			contents(part);
		}
		beings(since, made);
	}

	private void blocks(Trail.Past part) {
		part.chunk().cellsSince(part.number(), trail.tickInProgress(), (span, pos, before, after) -> {
			if (!isInside(pos) || isUndone(pos, span.until())) {
				return;
			}
			Spot spot = new Spot(pos, timeOf(span.until()));
			things.compare(after, before, (thing, more) -> {
				if (more < 0L && fellOut.contains(spot)) {
					broken.add(spot);
				}
				else if (more < 0L || !setByHand.contains(spot)) {
					flows(thing).forEach(flow -> (more > 0L ? flow.built : flow.gone)[spot.time()] += Math.abs(more));
				}
			});
		});
	}

	private void contents(Trail.Past part) {
		TrailChunk chunk = part.chunk();
		Long2ObjectMap<TagBytes> then = chunk.dataAt(part.number());
		Long2ObjectMap<TagBytes> newest = chunk.contentsSince(part.number(), (span, pos, before, after) -> {
			if (isInside(pos) && !isUndone(pos, span.until())) {
				compare(timeOf(span.until()), inBlock(before), inBlock(after));
			}
		});
		LongSet all = new LongOpenHashSet(newest.keySet());
		all.addAll(then.keySet());
		LongSet changing = new LongOpenHashSet(delta.dataBefore().keySet());
		changing.addAll(delta.dataAfter().keySet());
		for (long pos : changing) {
			if (ChunkPos.asLong(BlockPos.of(pos)) == chunk.chunk.getPos().toLong()) {
				all.add(pos);
			}
		}
		for (long pos : all) {
			// what is again as it was then is no part of the write, but it may have been otherwise a moment ago
			if (isInside(pos) && !isUndone(pos, trail.tickInProgress())
					&& (changing.contains(pos) || newest.get(pos) != then.get(pos))) {
				CompoundTag present = changing.contains(pos) ? delta.dataBefore().get(pos)
						: AreaCopies.take(chunk.chunk, BlockPos.of(pos));
				compare(times.length - 1, inBlock(newest.get(pos)), things.in(present));
			}
		}
	}

	private void beings(Map<UUID, ComingsAndGoings.Since> since, List<ComingsAndGoings.Event> made) {
		Map<UUID, List<Trail.Sighting>> seen = trail.seenSince(level, start, false);
		Map<UUID, ItemStack> fallen = new LinkedHashMap<>();
		made.forEach(event -> fallen.putIfAbsent(event.uuid(), event.made()));
		Set<UUID> others = new LinkedHashSet<>(seen.keySet());
		others.addAll(delta.beingsBefore().keySet());
		others.removeAll(fallen.keySet());
		others.forEach(uuid -> follow(uuid, seen.getOrDefault(uuid, List.of()), since.get(uuid), ItemStack.EMPTY));
		made.forEach(this::cameOut);
		fallen.forEach((uuid, stack) -> follow(uuid, seen.getOrDefault(uuid, List.of()), since.get(uuid), stack));
	}

	/** What came out of a container, a creature or something that was set down has not left the place by that. */
	private void cameOut(ComingsAndGoings.Event event) {
		Thing thing = things.of(event.made());
		if (thing == null) {
			return;
		}
		int time = timeOf(event.tick());
		long count = event.made().getCount();
		if (!broken.contains(new Spot(event.at(), time))) {
			isStillHere(thing, time, count);
		}
		thing.inside.forEach((inner, each) -> isStillHere(inner, time, count * each));
	}

	private void isStillHere(Thing thing, int time, long count) {
		for (Flow flow : flows(thing)) {
			long asItself = Math.min(count, flow.gone[time]);
			flow.gone[time] -= asItself;
			flow.went[time] -= Math.min(count - asItself, flow.went[time]);
		}
	}

	/**
	 * Follows a creature or a thing through the times. What it held was here at the end of each at which it was seen here: it
	 * may be gone and back again, for a write brings back what has ended.
	 *
	 * @param looks how it was seen at the moment and since
	 * @param known what happened to it after the moment
	 * @param made  what it was when it fell out of something here; empty for all others
	 */
	private void follow(UUID uuid, List<Trail.Sighting> looks, @Nullable ComingsAndGoings.Since known, ItemStack made) {
		Entity entity = level.getEntity(uuid);
		EntityImage going = delta.beingsBefore().get(uuid);
		if (entity != null && going == null && !isAsThen(entity, looks)) {
			// it stays with all that is in it
			return;
		}
		boolean wasThere = !looks.isEmpty() && looks.getFirst().tick() == start;
		boolean isNew = !wasThere && known != null && known.first().what() == What.BEGAN;
		if (known != null && made.isEmpty()) {
			setDown(entity, looks, known, isNew);
		}
		Map<Thing, Long> had = new LinkedHashMap<>();
		things.add(had, made, 1);
		boolean isAsked = had.keySet().stream().anyMatch(thing -> kinds.contains(thing.kind))
				|| going != null && isNamedIn(going.data())
				|| !looks.isEmpty() && (isNamedIn(imageOf(looks.getFirst())) || isNamedIn(imageOf(looks.getLast())));
		if (!isAsked || looks.isEmpty() && !isNew) {
			return;
		}
		if (!isNew) {
			// whatever it had with it when it came is nobody's here
			had = heldHere(looks.getFirst());
		}
		Map<Long, Trail.Sighting> seen = new HashMap<>();
		looks.forEach(look -> seen.put(look.tick(), look));
		// where it was before each time
		long at = isNew ? known.first().at() : looks.getFirst().being().at();
		int last = times.length - 1;
		for (int time = timeOf(isNew ? known.first().tick() : looks.getFirst().tick()); time <= last; time++) {
			Trail.Sighting look = seen.get(times[time]);
			Map<Thing, Long> has = time < last ? heldHere(look) : heldNow(entity, going, had);
			if (!isUndone(at, times[time])) {
				compare(time, had, has);
			}
			had = has;
			at = look != null ? look.being().at() : at;
		}
	}

	/** @param look null for nobody who was seen: they were not here */
	private Map<Thing, Long> heldHere(@Nullable Trail.Sighting look) {
		return look != null && isInside(look.being().at()) ? onBeing(imageOf(look)) : Map.of();
	}

	/** @param had what it held before; that goes for one that cannot be read */
	private Map<Thing, Long> heldNow(@Nullable Entity entity, @Nullable EntityImage going, Map<Thing, Long> had) {
		if (entity == null) {
			return Map.of();
		}
		CompoundTag present = going != null ? going.data().decode() : AreaCopies.takeData(entity);
		return present != null ? things.on(AttachmentHistory.entitySnapshot(present)) : had;
	}

	private static TagBytes imageOf(Trail.Sighting look) {
		return look.being().image().data();
	}

	/** Whether somebody who is there and no part of the write was there at the moment as well: then they are as they were. */
	private boolean isAsThen(Entity entity, List<Trail.Sighting> looks) {
		return !looks.isEmpty() && looks.getFirst().tick() == start && isInside(looks.getFirst().being().at())
				&& shape.contains(TrailMoment.standsAt(entity));
	}

	/** What is set down, as a boat is, or what falls, as sand does, was an item itself and may be one again. */
	private void setDown(@Nullable Entity entity, List<Trail.Sighting> looks, ComingsAndGoings.Since known, boolean isNew) {
		// its last event does not tell when it ended: a write that failed may have brought it back and taken it away again
		long endedBy = looks.isEmpty() ? known.first().tick() : looks.getLast().tick() + 1L;
		boolean hasBegun = isNew && isInside(known.first().at()) && !isUndone(known.first().at(), known.first().tick());
		boolean hasEnded = entity == null && known.last().what() == What.ENDED && isInside(known.last().at())
				&& !isUndone(known.last().at(), endedBy);
		if (!hasBegun && !hasEnded) {
			return;
		}
		ItemStack item = entity != null ? AreaCopies.asItem(entity) : looks.isEmpty() ? ItemStack.EMPTY
				: wasSetDown(imageOf(looks.getLast()).decode());
		Thing thing = things.of(item);
		if (thing == null) {
			return;
		}
		for (Flow flow : flows(thing)) {
			if (hasBegun) {
				flow.built[timeOf(known.first().tick())] += item.getCount();
			}
			if (hasEnded) {
				flow.gone[timeOf(endedBy)] += item.getCount();
			}
		}
	}

	/** Of the many creatures that die not one is made again for this. */
	private ItemStack wasSetDown(CompoundTag saved) {
		boolean mayBe = EntityType.by(saved).filter(type -> type.getCategory() == MobCategory.MISC && type != EntityType.ITEM
				&& type != EntityType.EXPERIENCE_ORB).isPresent();
		return mayBe ? AreaCopies.asItem(level, saved) : ItemStack.EMPTY;
	}

	/** Takes note of what the place has come by in this very tick. */
	void now(Map<Thing, Long> more) {
		compare(times.length - 1, Map.of(), more);
	}

	/** Takes note of what somebody has come by. Everybody comes before the first is told anything. */
	void toHands(PlayerLosses player) {
		player.changes().forEach((which, changes) -> {
			Flow flow = flows.get(which);
			if (flow != null) {
				addToHands(changes, flow.toHands);
			}
		});
	}

	private void addToHands(List<PlayerLosses.Change> changes, long[] rows) {
		for (PlayerLosses.Change change : changes) {
			for (int time : timesOf(change.span())) {
				rows[time] += change.more();
			}
		}
	}

	/** The times in which somebody may have been here: whoever was not seen for a while was here before it or after it. */
	private int[] timesOf(Trail.Span span) {
		int first = timeOf(span.after() + 1L);
		int last = timeOf(span.until());
		return first == last ? new int[] {first} : new int[] {first, last};
	}

	// ---- what it tells

	/** Tells somebody of everything they have parted with or come by how much went into the place and how much out of it. */
	void tell(PlayerLosses player) {
		for (Thing thing : player.things()) {
			Thing block = things.plain(thing);
			tell(player, thing.kind, block != null && block.kind != thing.kind ? flows.get(block.kind) : null);
			if (!thing.kind.isOfOneForm) {
				tell(player, thing, null);
			}
		}
	}

	/** @param asBlock what a block has of it that keeps no name its item had; null if there is no such name */
	private void tell(PlayerLosses player, Counted which, @Nullable Flow asBlock) {
		Flow flow = flows.get(which);
		List<PlayerLosses.Change> changes = player.changes(which);
		long[] own = new long[times.length];
		addToHands(changes, own);
		long[] in = new long[times.length];
		long[] out = new long[times.length];
		long[] outAtMost = new long[times.length];
		for (int time = 0; time < times.length; time++) {
			in[time] = (flow != null ? flow.mayBePutIn(time) : 0L) + (asBlock != null ? asBlock.builtMore(time) : 0L);
			out[time] = flow != null ? Math.max(0L, flow.mustBeTaken(time) - (flow.toHands[time] - own[time])) : 0L;
			outAtMost[time] = flow != null ? flow.mayBeTaken(time) : 0L;
		}
		long putIn = 0L;
		long taken = 0L;
		long takenAtMost = 0L;
		for (PlayerLosses.Change change : changes) {
			if (change.isUndone()) {
				continue;
			}
			int[] when = timesOf(change.span());
			putIn += change.set() + take(in, when, change.gone() - change.set());
			taken += take(out, when, change.more());
			takenAtMost += take(outAtMost, when, change.more());
		}
		player.tell(which, new PlayerLosses.Share(putIn, taken, takenAtMost));
	}

	/** How many of a kind are gone from the place that nobody has come by: they are burnt or used up, or went through a pipe. */
	long goneOtherwise(Kind kind) {
		Flow flow = flows.get(kind);
		return flow == null ? 0L : IntStream.range(0, times.length)
				.mapToLong(time -> Math.max(0L, flow.mustBeTaken(time) - flow.toHands[time])).sum();
	}

	private static long take(long[] rows, int[] when, long most) {
		long taken = 0L;
		for (int time : when) {
			long some = Math.min(most - taken, rows[time]);
			rows[time] -= some;
			taken += some;
		}
		return taken;
	}
}
