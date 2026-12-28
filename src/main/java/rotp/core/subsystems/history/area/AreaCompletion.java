package rotp.core.subsystems.history.area;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.AreaCounts;
import rotp.core.api.history.AreaRefusal;
import rotp.core.subsystems.history.HistoryRuntime;

import net.minecraft.Util;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * After a start: finds out which area writes of earlier runs the world was saved with, and finishes the others. The
 * game saves a world chunk by chunk, so after a crash some of a write's chunks can be there as it left them and others
 * as they were before it. A chunk whose stamp is lower than the write's number is such a one: it gets the write's part
 * from the write's file.
 */
final class AreaCompletion {
	private static final Logger LOGGER = LogUtils.getLogger();
	/**
	 * How long a chunk may take to come with its creatures; the game waits for ever for creatures it cannot read. Both
	 * have to pass: a server that has just started can be busy for longer.
	 */
	private static final long LONGEST_WAIT_MILLIS = 60_000L;
	private static final int LONGEST_WAIT_TICKS = 600;

	private record Place(ResourceKey<Level> dimension, ChunkPos chunk) {}

	/** Since when something is waited for, in ticks of whoever waits. */
	record Asked(long millis, int tick) {
		static Asked at(int tick) {
			return new Asked(Util.getMillis(), tick);
		}

		boolean isTooLongAgo(int nowTick) {
			return Util.getMillis() - millis >= LONGEST_WAIT_MILLIS && nowTick - tick >= LONGEST_WAIT_TICKS;
		}
	}

	private final HistoryRuntime runtime;
	private final AreaRuntime areas;
	private final AreaRecords records;
	/** The writes still to be looked at, the oldest first. */
	private final ArrayDeque<AreaRecords.Stored> open;
	private final Map<Place, CompletableFuture<Long>> stamps = new HashMap<>();
	/** Since when a chunk was asked for that has not been there yet. */
	private final Map<Place, Asked> waiting = new HashMap<>();
	private int ticks;

	AreaCompletion(HistoryRuntime runtime, AreaRuntime areas, AreaRecords records) {
		this.runtime = runtime;
		this.areas = areas;
		this.records = records;
		this.open = new ArrayDeque<>(records.unsaved());
		for (AreaRecords.Stored stored : open) {
			ServerLevel level = levelOf(stored.header);
			if (level == null) {
				continue;
			}
			for (ChunkPos chunk : stored.header.chunks()) {
				stamps.computeIfAbsent(new Place(level.dimension(), chunk), place -> stampOf(level, chunk));
			}
		}
	}

	private static CompletableFuture<Long> stampOf(ServerLevel level, ChunkPos pos) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
		return chunk != null ? CompletableFuture.completedFuture(AreaStamps.of(chunk)) : AreaStamps.saved(level, pos);
	}

	@Nullable
	private ServerLevel levelOf(AreaHeader header) {
		return runtime.server.getLevel(header.entry().dimension());
	}

	/**
	 * At a tick's end, until it answers that everything is done. At most one write is finished in a tick.
	 */
	boolean tick() {
		ticks++;
		if (!stamps.values().stream().allMatch(CompletableFuture::isDone)) {
			return false;
		}
		while (!open.isEmpty()) {
			AreaRecords.Stored stored = open.peek();
			ServerLevel level = levelOf(stored.header);
			if (level == null) {
				LOGGER.warn("Area write {}: its dimension {} is not there; it is looked at again at the next start",
						stored.header.id(), stored.header.entry().dimension().location());
				open.poll();
				continue;
			}
			Set<ChunkPos> behind = stored.header.chunks().stream()
					// its dimension may have come up only after the start
					.filter(chunk -> stamps.computeIfAbsent(new Place(level.dimension(), chunk), place -> stampOf(level, chunk))
							.join() < stored.header.number())
					.collect(Collectors.toCollection(LinkedHashSet::new));
			if (behind.isEmpty()) {
				records.foundSaved(stored);
				open.poll();
				continue;
			}
			Set<ChunkPos> wanted = withBeside(behind);
			AreaChunks chunks = areas.request(level, wanted);
			if (chunks == null) {
				if (!isOneLost(level, wanted)) {
					return false;
				}
				open.poll();
				leave(stored, "a chunk of its place, or the creatures in it, cannot be read");
				continue;
			}
			wanted.forEach(chunk -> waiting.remove(new Place(level.dimension(), chunk)));
			open.poll();
			// a stamp that could not be read on the disk looks like none
			behind.removeIf(chunk -> AreaStamps.of(chunks.at(chunk)) >= stored.header.number());
			if (behind.isEmpty()) {
				records.foundSaved(stored);
				continue;
			}
			finish(stored, chunks, behind);
			return false;
		}
		records.tidy();
		return true;
	}

	/** Whether one of these chunks has had its time and is still not there with its creatures. */
	private boolean isOneLost(ServerLevel level, Set<ChunkPos> wanted) {
		boolean lost = false;
		for (ChunkPos chunk : wanted) {
			Place place = new Place(level.dimension(), chunk);
			if (AreaChunks.of(level, Set.of(chunk)) != null) {
				waiting.remove(place);
				continue;
			}
			lost |= waiting.computeIfAbsent(place, first -> Asked.at(ticks)).isTooLongAgo(ticks);
		}
		return lost;
	}

	/** Nothing more can be done for a write in this run, and a later one may do better. */
	private void leave(AreaRecords.Stored stored, String why) {
		LOGGER.warn("Area write {} was interrupted by a crash and cannot be finished now: {}. It is tried again at the next"
				+ " start; what is changed there until then stays", stored.header.id(), why);
		records.leaveForNextStart(stored);
	}

	/** The chunks and those they touch, which hear of the change at the edge. */
	private static Set<ChunkPos> withBeside(Set<ChunkPos> chunks) {
		Set<ChunkPos> all = new LinkedHashSet<>(chunks);
		for (ChunkPos chunk : chunks) {
			for (Direction direction : Direction.Plane.HORIZONTAL) {
				all.add(new ChunkPos(chunk.x + direction.getStepX(), chunk.z + direction.getStepZ()));
			}
		}
		return all;
	}

	private void finish(AreaRecords.Stored stored, AreaChunks chunks, Set<ChunkPos> behind) {
		AreaHeader header = stored.header;
		AreaRefusal result = AreaRefusal.FAILED;
		AreaCounts counts = AreaCounts.NONE;
		try {
			AreaDelta written = records.body(header.id());
			if (written == null) {
				leave(stored, "its file cannot be used");
				return;
			}
			areas.closeMenus(chunks.level, header.entry().shape());
			NotTaken without = new NotTaken();
			AreaWrite write;
			do {
				AreaChange change = RecordPlans.completion(chunks, written, header.whole(), behind::contains, stored.late(),
						without);
				counts = change.counts();
				write = new AreaWrite(runtime, change, null);
				result = write.apply();
			} while (result == AreaRefusal.FAILED && without.add(write));
			if (result == AreaRefusal.NONE) {
				areas.stamp(chunks, behind, header.number());
				records.finished(stored);
				write.keep(header.entry());
			}
		}
		catch (RuntimeException | Error failure) {
			// an error thrown on from here would end the server at each of its starts
			LOGGER.error("Area write {}: finishing it broke", header.id(), failure);
		}
		if (result != AreaRefusal.NONE) {
			LOGGER.error("Area write {} was interrupted by a crash and cannot be finished ({}): {} of its {} chunks around {} in"
					+ " {} stay as they were before it", header.id(), result, behind.size(), header.chunks().size(),
					header.entry().shape().centre(), header.entry().dimension().location());
			records.giveUp(stored);
			return;
		}
		for (ChunkPos chunk : behind) {
			stamps.put(new Place(chunks.level.dimension(), chunk), CompletableFuture.completedFuture(header.number()));
		}
		LOGGER.info("Area write {} was interrupted by a crash and is finished now: {} of its {} chunks around {} in {}. {} blocks"
				+ " stay as the crash left them, {} of them for what is in them, and {} creatures or things are left out",
				header.id(), behind.size(), header.chunks().size(), header.entry().shape().centre(),
				header.entry().dimension().location(), counts.blocksLeft(), counts.containersLeft(), counts.creaturesLeft());
	}
}
