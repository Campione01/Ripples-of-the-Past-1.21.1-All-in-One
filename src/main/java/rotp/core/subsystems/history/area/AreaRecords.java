package rotp.core.subsystems.history.area;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.logging.LogUtils;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaShape;
import rotp.core.api.rollback.AtomicRollbackJournal;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.IOUtilities;

/**
 * The writes of this world, a file for each with everything it changed: for its undo, and for finishing it if the game
 * stops before the changed chunks are saved.
 *
 * <p>A file is there from the tick of its write on, as {@code <id>.done}. Whether the world has been saved since is
 * looked up at the next start ({@link AreaCompletion}); from then on it is {@code <id>.dat}. One the add-on forgets
 * before that is kept as {@code <id>.gone} until then. Nothing in a file ever changes; that a write was undone is known
 * by the file of its undo. Server thread only.</p>
 */
final class AreaRecords {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final String FRESH = ".done";
	private static final String SAVED = ".dat";
	private static final String FORGOTTEN = ".gone";
	private static final int BODIES_KEPT = 4;

	static final class Stored {
		final AreaHeader header;
		private Path file;
		/** The number of the apply that made it; zero for a write of an earlier run of the server. */
		private int applySerial;

		private Stored(AreaHeader header, Path file) {
			this.header = header;
			this.file = file;
		}

		private boolean is(String suffix) {
			return file.getFileName().toString().endsWith(suffix);
		}

		/** Whether a start has found the write saved with the world. */
		boolean saved() {
			return is(SAVED);
		}
	}

	/** A write that is about to happen: its file is one of the write's steps, and it is listed once it is kept. */
	record Prepared(Stored stored, AreaDelta delta, AtomicRollbackJournal.Entry step) {}

	private final MinecraftServer server;
	private final Path folder;
	private final Map<UUID, Stored> byId = new LinkedHashMap<>();
	/** By the id of the write that was undone, the undo. */
	private final Map<UUID, Stored> undos = new HashMap<>();
	private final Cache<UUID, AreaDelta> bodies = CacheBuilder.newBuilder().maximumSize(BODIES_KEPT).softValues().build();
	/** Files that should be gone and could not be deleted yet. */
	private final List<Path> toDelete = new ArrayList<>();
	private long highestNumber;

	AreaRecords(MinecraftServer server, Path folder) {
		this.server = server;
		this.folder = folder;
	}

	/** Reads what earlier runs left. */
	void load() {
		byId.clear();
		undos.clear();
		bodies.invalidateAll();
		if (!Files.isDirectory(folder)) {
			return;
		}
		IOUtilities.tryCleanupTempFiles(folder, null);
		List<Stored> found = new ArrayList<>();
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.toList()) {
				String name = file.getFileName().toString();
				if (Stream.of(FRESH, SAVED, FORGOTTEN).noneMatch(name::endsWith)) {
					continue;
				}
				try {
					found.add(new Stored(AreaFile.readHeader(file), file));
				}
				catch (IOException exception) {
					LOGGER.error("The area write in {} is left out: its file cannot be read", file, exception);
				}
			}
		}
		catch (IOException | UncheckedIOException exception) {
			LOGGER.error("The area writes in {} cannot be listed", folder, exception);
		}
		found.sort(Comparator.comparingLong(stored -> stored.header.number()));
		found.forEach(this::list);
	}

	private void list(Stored stored) {
		byId.put(stored.header.id(), stored);
		highestNumber = Math.max(highestNumber, stored.header.number());
		if (stored.header.undoes() != null) {
			undos.put(stored.header.undoes(), stored);
		}
	}

	private void unlist(Stored stored) {
		byId.remove(stored.header.id());
		bodies.invalidate(stored.header.id());
		if (stored.header.undoes() != null) {
			undos.remove(stored.header.undoes(), stored);
		}
	}

	// ---- a write

	boolean knows(UUID id) {
		return byId.containsKey(id);
	}

	/** @param undoes the write that is undone by this one, or null */
	Prepared prepare(AreaLabel label, AreaShape shape, AreaChange change, @Nullable UUID undoes) {
		ServerLevel level = change.chunks().level;
		AreaDelta delta = change.delta();
		List<ChunkPos> chunks = List.copyOf(delta.chunks());
		long number = Math.max(System.currentTimeMillis(), highestNumber + 1);
		for (ChunkPos chunk : chunks) {
			// a world whose files were deleted still has its stamps
			number = Math.max(number, AreaStamps.of(change.chunks().at(chunk)) + 1);
		}
		AreaHeader header = new AreaHeader(new AreaEntry(label, level.dimension(), shape, level.getGameTime(),
				System.currentTimeMillis()), number, undoes, chunks, Set.of(), AreaHeader.currentDataVersion());
		Path file = folder.resolve(label.id() + FRESH);
		return new Prepared(new Stored(header, file), delta, AtomicRollbackJournal.entry("area.record", () -> {
			try {
				toDelete.remove(file);
				AreaFile.write(file, header, delta.save());
			}
			catch (IOException exception) {
				throw new UncheckedIOException("Could not write " + file, exception);
			}
		}, () -> delete(file)));
	}

	/** The write stands. */
	void add(Prepared prepared, int applySerial) {
		prepared.stored().applySerial = applySerial;
		list(prepared.stored());
		bodies.put(prepared.stored().header.id(), prepared.delta());
	}

	/** The write happened, but something else has undone it before it could be listed. */
	void discard(Prepared prepared) {
		delete(prepared.stored().file);
	}

	// ---- what is there

	/** The writes that can still be undone, the oldest first. */
	List<AreaEntry> undoable() {
		return byId.values().stream().filter(this::isUndoable).map(stored -> stored.header.entry()).toList();
	}

	private boolean isUndoable(Stored stored) {
		return stored.header.undoes() == null && !stored.is(FORGOTTEN) && !undos.containsKey(stored.header.id());
	}

	/** Null if there is no such write, or if it was undone or forgotten. */
	@Nullable
	AreaHeader undoable(UUID id) {
		Stored stored = byId.get(id);
		return stored != null && isUndoable(stored) ? stored.header : null;
	}

	/** What a write changed; null if its file cannot be used, which is logged. */
	@Nullable
	AreaDelta body(UUID id) {
		AreaDelta known = bodies.getIfPresent(id);
		if (known != null) {
			return known;
		}
		Stored stored = Objects.requireNonNull(byId.get(id), "stored");
		if (stored.header.dataVersion() != AreaHeader.currentDataVersion()) {
			LOGGER.warn("Area write {} was saved by another version of the game and cannot be used", id);
			return null;
		}
		try {
			AreaDelta delta = AreaDelta.load(AreaFile.readBody(stored.file), stored.header.entry().dimension(),
					server.registryAccess().lookupOrThrow(Registries.BLOCK));
			bodies.put(id, delta);
			return delta;
		}
		catch (IOException | RuntimeException exception) {
			LOGGER.error("The file of area write {} cannot be read", id, exception);
			return null;
		}
	}

	/**
	 * What {@link RecordPlans#undo} has to know of the writes before this one, the newest first. One that had already
	 * been undone when this one was written does not matter to it; the others do only if one was undone since.
	 */
	List<RecordPlans.Older> olderThan(AreaHeader write) {
		List<Stored> older = new ArrayList<>();
		int needed = 0;
		for (Stored stored : byId.values()) {
			AreaHeader header = stored.header;
			Stored undo = undos.get(header.id());
			if (header.undoes() != null || header.number() >= write.number() || !sharesChunk(header, write)
					|| undo != null && undo.header.number() < write.number()) {
				continue;
			}
			older.addFirst(stored);
			if (undo != null && needed == 0) {
				needed = older.size();
			}
		}
		// they were met from the oldest on: nothing older than the oldest undone one matters
		List<RecordPlans.Older> result = new ArrayList<>();
		if (needed > 0) {
			for (Stored stored : older.subList(0, older.size() - needed + 1)) {
				AreaDelta body = body(stored.header.id());
				if (body != null) {
					result.add(new RecordPlans.Older(undos.containsKey(stored.header.id()), body));
				}
			}
		}
		return result;
	}

	private static boolean sharesChunk(AreaHeader one, AreaHeader other) {
		return one.entry().dimension().equals(other.entry().dimension())
				&& !Collections.disjoint(Set.copyOf(one.chunks()), other.chunks());
	}

	// ---- forgetting

	/** @return false if there is no such write to forget, or if its file could not be marked, which is logged */
	boolean forget(UUID id) {
		Stored stored = byId.get(id);
		if (stored == null || !isUndoable(stored)) {
			return false;
		}
		if (stored.saved()) {
			drop(stored);
			return true;
		}
		return rename(stored, FORGOTTEN);
	}

	private void drop(Stored stored) {
		unlist(stored);
		delete(stored.file);
	}

	/**
	 * The world is what it was after the apply with this number: these later writes have not happened. A write whose undo
	 * is among them stands again.
	 */
	void dropAfter(int applySerial, Predicate<AreaHeader> undone) {
		for (Stored stored : List.copyOf(byId.values())) {
			if (stored.applySerial > applySerial && undone.test(stored.header)) {
				drop(stored);
			}
		}
	}

	// ---- after a start

	/** The writes of which no start has yet found that they were saved with the world, the oldest first. */
	List<Stored> unsaved() {
		return byId.values().stream().filter(stored -> !stored.saved()).toList();
	}

	void foundSaved(Stored stored) {
		if (stored.is(FORGOTTEN)) {
			drop(stored);
		}
		else {
			rename(stored, SAVED);
		}
	}

	/** It could not be finished: nothing may finish it at a later start, over what was built there meanwhile. */
	void giveUp(Stored stored) {
		drop(stored);
	}

	/** Deletes what nobody can ask for any more: an undone write and its undo, unless a write between them needs both. */
	void tidy() {
		for (Stored undo : List.copyOf(undos.values())) {
			Stored undone = byId.get(undo.header.undoes());
			if (!undo.saved() || undone != null && (!undone.saved() || isBetween(undone.header, undo.header))) {
				continue;
			}
			if (undone != null) {
				drop(undone);
			}
			drop(undo);
		}
	}

	private boolean isBetween(AreaHeader undone, AreaHeader undo) {
		return byId.values().stream().anyMatch(stored -> isUndoable(stored) && stored.header.number() > undone.number()
				&& stored.header.number() < undo.number() && sharesChunk(stored.header, undone));
	}

	// ---- files

	private boolean rename(Stored stored, String suffix) {
		Path target = folder.resolve(stored.header.id() + suffix);
		try {
			Files.move(stored.file, target);
			stored.file = target;
			return true;
		}
		catch (IOException exception) {
			LOGGER.error("Could not rename {} to {}", stored.file, target, exception);
			return false;
		}
	}

	// a file that stayed would be taken for a write to finish at the next start
	private void delete(Path file) {
		try {
			Files.deleteIfExists(file);
		}
		catch (IOException exception) {
			LOGGER.warn("Could not delete {}; it is tried again every tick", file, exception);
			toDelete.add(file);
		}
	}

	void retryDeletes() {
		toDelete.removeIf(file -> {
			try {
				Files.deleteIfExists(file);
				LOGGER.info("Deleted {}", file);
				return true;
			}
			catch (IOException exception) {
				// logged when it failed first
				return false;
			}
		});
	}
}
