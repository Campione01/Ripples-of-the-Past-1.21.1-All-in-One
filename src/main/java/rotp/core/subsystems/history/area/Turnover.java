package rotp.core.subsystems.history.area;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaShape;
import rotp.core.subsystems.history.area.Things.Kind;
import rotp.core.subsystems.history.area.Things.Thing;
import rotp.core.subsystems.history.area.Trail.Span;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

/**
 * When a place came by things of some kinds since a moment, and when it had fewer of them again: it tells what somebody has
 * put into the place from what they have used up or given away elsewhere. Each block, creature and thing counts for itself,
 * and so does the bag of a player who goes back. The times are as exact as the moments of the trail lie close together.
 */
final class Turnover {
	private final Set<Kind> kinds;
	/** The ids of their items, as saved data has them. */
	private final List<byte[]> names;
	private final Things things;
	private final AreaShape shape;
	private final AreaDelta delta;
	/** The tick in progress, in the trail's own count. */
	private final long now;
	private final Map<Kind, SortedMap<Span, Long>> came = new HashMap<>();
	private final Map<Kind, SortedMap<Span, Long>> went = new HashMap<>();

	/** @param kinds nothing else is looked at */
	Turnover(Set<Kind> kinds, Things things, AreaShape shape, AreaDelta delta, long now) {
		this.kinds = kinds;
		this.names = kinds.stream().map(kind -> BuiltInRegistries.ITEM.getKey(kind.item).toString()).distinct()
				.map(name -> name.getBytes(StandardCharsets.UTF_8)).toList();
		this.things = things;
		this.shape = shape;
		this.delta = delta;
		this.now = now;
	}

	private void add(Span span, Kind kind, long more) {
		if (more != 0L && kinds.contains(kind)) {
			(more > 0L ? came : went).computeIfAbsent(kind, key -> new TreeMap<>()).merge(span, Math.abs(more), Long::sum);
		}
	}

	private void compare(Span span, Map<Thing, Long> before, Map<Thing, Long> after) {
		Map<Kind, Long> more = new HashMap<>();
		after.forEach((thing, count) -> more.merge(thing.kind, count, Long::sum));
		before.forEach((thing, count) -> more.merge(thing.kind, -count, Long::sum));
		more.forEach((kind, count) -> add(span, kind, count));
	}

	private boolean isNamedIn(TagBytes saved) {
		return names.stream().anyMatch(saved::contains);
	}

	// ---- where it looks

	/** Looks at the blocks of a chunk and at what they held. */
	void blocks(Trail.Past part) {
		TrailChunk chunk = part.chunk();
		chunk.cellsSince(part.number(), now, (span, pos, before, after) -> {
			if (shape.contains(BlockPos.of(pos))) {
				things.compare(after, before, (thing, more) -> add(span, thing.kind, more));
			}
		});
		Long2ObjectMap<TagBytes> newest = chunk.contentsSince(part.number(), (span, pos, before, after) -> {
			if (shape.contains(BlockPos.of(pos))) {
				compare(span, in(before), in(after));
			}
		});
		Span sinceNewest = new Span(chunk.newestTick(), now);
		LongSet holders = new LongOpenHashSet(delta.dataBefore().keySet());
		holders.addAll(delta.dataAfter().keySet());
		for (long pos : holders) {
			if (ChunkPos.asLong(BlockPos.of(pos)) == chunk.chunk.getPos().toLong()) {
				compare(sinceNewest, in(newest.get(pos)), things.in(delta.dataBefore().get(pos)));
			}
		}
	}

	private Map<Thing, Long> in(@Nullable TagBytes saved) {
		return saved != null && isNamedIn(saved) ? things.in(saved.decode()) : Map.of();
	}

	/**
	 * Looks at the creatures and things that go, go back or are gone.
	 *
	 * @param seen  how they were seen at the moment and since
	 * @param since what happened to them after it
	 */
	void beings(ServerLevel level, Map<UUID, List<Trail.Sighting>> seen, Map<UUID, ComingsAndGoings.Since> since) {
		Set<UUID> all = new LinkedHashSet<>(seen.keySet());
		all.addAll(delta.beingsBefore().keySet());
		for (UUID uuid : all) {
			Entity entity = level.getEntity(uuid);
			EntityImage present = delta.beingsBefore().get(uuid);
			if (entity != null && present == null) {
				// they stay with all they have
				continue;
			}
			ComingsAndGoings.Since known = since.get(uuid);
			ComingsAndGoings.Event began = known != null && known.first().what() == ComingsAndGoings.What.BEGAN ? known.first()
					: null;
			if (began != null && entity != null && !delta.beingsAfter().containsKey(uuid)) {
				ItemStack item = AreaCopies.asItem(entity);
				Thing thing = things.of(item);
				if (thing != null) {
					add(new Span(began.tick() - 1L, began.tick()), thing.kind, item.getCount());
				}
			}
			being(seen.getOrDefault(uuid, List.of()), present, began, known);
		}
	}

	private void being(List<Trail.Sighting> looks, @Nullable EntityImage present, @Nullable ComingsAndGoings.Event began,
			@Nullable ComingsAndGoings.Since known) {
		if (!(present != null && isNamedIn(present.data()) || !looks.isEmpty()
				&& (isNamedIn(imageOf(looks.getFirst())) || isNamedIn(imageOf(looks.getLast()))))) {
			return;
		}
		// what came out of the place itself was put there by nobody
		boolean isBroughtIn = began != null && (began.made() == null || began.from() != null);
		if (looks.isEmpty() && !isBroughtIn) {
			return;
		}
		Map<Thing, Long> had = Map.of();
		long after = isBroughtIn ? began.tick() - 1L : 0L;
		for (Trail.Sighting look : looks) {
			boolean isInside = shape.contains(BlockPos.of(look.being().at()));
			Map<Thing, Long> has = isInside && isNamedIn(imageOf(look)) ? things.on(imageOf(look).decode()) : Map.of();
			if (isBroughtIn || look != looks.getFirst()) {
				compare(new Span(after, look.tick()), had, has);
			}
			had = has;
			after = look.tick();
		}
		if (present != null) {
			compare(new Span(after, now), had, things.on(AttachmentHistory.entitySnapshot(present.data().decode())));
		}
		else {
			compare(new Span(after, Math.max(after + 1L, known != null ? known.last().tick() : 0L)), had, Map.of());
		}
	}

	private static TagBytes imageOf(Trail.Sighting look) {
		return look.being().image().data();
	}

	/** Takes note of what the place has come by in this very tick. */
	void now(Map<Thing, Long> more) {
		compare(new Span(now - 1L, now), Map.of(), more);
	}

	/** Looks into the bag of a player who goes back. */
	void bag(PlayerLosses goer) {
		goer.changes().forEach(change -> add(change.span(), change.kind(), -change.fewer()));
	}

	// ---- what it tells

	/**
	 * How many of their losses somebody has put into the place: those the place came by in the same time, less what they
	 * came by while the place lost it.
	 *
	 * @param changes what they had fewer or more of, in the order of time
	 * @param kind    of which kind
	 * @param placed  the kind it is here once it was placed as a block; may be the same
	 */
	long putIn(List<PlayerLosses.Change> changes, Kind kind, Kind placed) {
		SortedMap<Span, Long> in = new TreeMap<>(came.getOrDefault(kind, new TreeMap<>()));
		if (placed != kind) {
			came.getOrDefault(placed, new TreeMap<>()).forEach((span, count) -> in.merge(span, count, Long::sum));
		}
		SortedMap<Span, Long> out = new TreeMap<>(went.getOrDefault(kind, new TreeMap<>()));
		long putIn = 0L;
		for (PlayerLosses.Change change : changes) {
			if (change.kind() == kind) {
				putIn += change.fewer() > 0L ? take(in, change.span(), change.fewer())
						: -take(out, change.span(), -change.fewer());
			}
		}
		return Math.max(0L, putIn);
	}

	private static long take(SortedMap<Span, Long> rows, Span span, long most) {
		long taken = 0L;
		for (Map.Entry<Span, Long> row : rows.entrySet()) {
			if (row.getKey().meets(span)) {
				long some = Math.min(most - taken, row.getValue());
				row.setValue(row.getValue() - some);
				taken += some;
			}
		}
		return taken;
	}
}
