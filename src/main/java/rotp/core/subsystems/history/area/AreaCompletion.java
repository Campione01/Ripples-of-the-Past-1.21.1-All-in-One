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

import rotp.core.api.history.AreaRefusal;
import rotp.core.subsystems.history.HistoryRuntime;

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

	private record Place(ResourceKey<Level> dimension, ChunkPos chunk) {}

	private final HistoryRuntime runtime;
	private final AreaRuntime areas;
	private final AreaRecords records;
	/** The writes still to be looked at, the oldest first. */
	private final ArrayDeque<AreaRecords.Stored> open;
	private final Map<Place, CompletableFuture<Long>> stamps = new HashMap<>();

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
					.filter(chunk -> stamps.get(new Place(level.dimension(), chunk)).join() < stored.header.number())
					.collect(Collectors.toCollection(LinkedHashSet::new));
			if (behind.isEmpty()) {
				records.foundSaved(stored);
				open.poll();
				continue;
			}
			AreaChunks chunks = areas.request(level, withBeside(behind));
			if (chunks != null) {
				open.poll();
				finish(stored, chunks, behind);
			}
			return false;
		}
		records.tidy();
		return true;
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
		AreaDelta written = records.body(header.id());
		AreaRefusal result = AreaRefusal.UNREADABLE;
		if (written != null) {
			areas.closeMenus(chunks.level, header.entry().shape());
			try {
				AreaWrite write = new AreaWrite(runtime, RecordPlans.completion(chunks, written, behind::contains), null);
				result = write.apply();
				if (result == AreaRefusal.NONE) {
					areas.stamp(chunks, behind, header.number());
					write.keep();
				}
			}
			catch (RuntimeException exception) {
				LOGGER.error("Area write {}: finishing it failed", header.id(), exception);
				result = AreaRefusal.FAILED;
			}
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
		LOGGER.info("Area write {} was interrupted by a crash and is finished now: {} of its {} chunks around {} in {}",
				header.id(), behind.size(), header.chunks().size(), header.entry().shape().centre(),
				header.entry().dimension().location());
	}
}
