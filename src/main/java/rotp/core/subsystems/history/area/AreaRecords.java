package rotp.core.subsystems.history.area;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaShape;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.IOUtilities;

/**
 * The writes of this world, a file for each with everything it changed: for its undo, and for finishing it if the game
 * stops before the changed chunks are saved.
 *
 * <p>A file is there from the tick of its write on, as {@code <id>.done}. It becomes {@code <id>.dat} once the world is
 * known to have been saved with the write: when the server stops in order, or at the next start, which looks it up
 * ({@link AreaCompletion}). One the add-on forgets before that is kept as {@code <id>.gone} until then. One a start could
 * not finish is {@code <id>.late.done} or {@code <id>.late.gone} from there on. A file that should be gone and cannot be
 * deleted has an empty {@code <id>.void} beside it: nothing comes of it any more. An empty {@code <id>.kept} beside a file
 * says {@link #keepBlocks}. Nothing in a file ever changes, but a write that is made once more after a rewind of others,
 * or of which others have taken a part back, gets a new one ({@link #prepareAgain}, {@link #takenBack}); that a write was
 * undone is known by the file of its undo. Server thread only.</p>
 */
final class AreaRecords {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final String FRESH = ".done";
	private static final String SAVED = ".dat";
	private static final String FORGOTTEN = ".gone";
	private static final String LATE = ".late";
	private static final String VOID = ".void";
	private static final String KEPT = ".kept";
	private static final int BODIES_KEPT = 4;

	/**
	 * What making a write once more takes and no file has. A mark to go back to lives in this run of the server only, and so
	 * does this.
	 *
	 * @param players who went back with the place
	 * @param images  those of them as the write left them; empty once no rewind can go back to before the write
	 * @param kept    see {@link AreaChange.Rewind#kept}; empty from then on as well
	 */
	record Memory(Set<UUID> players, Map<UUID, EntityImage> images, Map<UUID, TagBytes> kept) {
		static final Memory NOTHING = new Memory(Set.of(), Map.of(), Map.of());
	}

	static final class Stored {
		final AreaHeader header;
		private Path file;
		/** Whether the running world holds the whole write. Of one from an earlier run that is not known at first. */
		private boolean inWorld;
		/** The number of the apply that made it; zero for a write of an earlier run of the server. */
		private int applySerial;
		private Memory memory = Memory.NOTHING;
		private Long2ObjectMap<BlockState> refilled = Long2ObjectMaps.emptyMap();
		private boolean keepsBlocks;

		private Stored(AreaHeader header, Path file) {
			this.header = header;
			this.file = file;
		}

		/** The same write with another record in its file. */
		private Stored with(AreaHeader header) {
			Stored same = new Stored(header, file);
			same.inWorld = inWorld;
			same.applySerial = applySerial;
			same.memory = memory;
			same.refilled = refilled;
			same.keepsBlocks = keepsBlocks;
			return same;
		}

		private boolean is(String suffix) {
			return file.getFileName().toString().endsWith(suffix);
		}

		/** Whether the world is known to have been saved with the write. */
		boolean saved() {
			return is(SAVED);
		}

		/** Whether an earlier start could not finish it, so that people have been there since. */
		boolean late() {
			return is(LATE + FRESH) || is(LATE + FORGOTTEN);
		}

		int applySerial() {
			return applySerial;
		}

		Memory memory() {
			return memory;
		}

		/** By packed position, the blocks it has left standing and only filled anew, as it left them; none after a restart. */
		Long2ObjectMap<BlockState> refilled() {
			return refilled;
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
	private final Set<Path> toDelete = new LinkedHashSet<>();
	private long highestNumber;
	private int changes;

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
			List<Path> all = files.toList();
			Set<String> dead = idsWith(VOID, all);
			Set<String> kept = idsWith(KEPT, all);
			for (Path file : all) {
				String name = file.getFileName().toString();
				if (Stream.of(FRESH, SAVED, FORGOTTEN).noneMatch(name::endsWith)) {
					continue;
				}
				if (dead.contains(idOf(file))) {
					delete(file);
					continue;
				}
				try {
					Stored stored = new Stored(AreaFile.readHeader(file), file);
					stored.keepsBlocks = kept.remove(idOf(file));
					found.add(stored);
				}
				catch (IOException exception) {
					LOGGER.error("The area write in {} is left out: its file cannot be read", file, exception);
				}
			}
			for (String id : kept) {
				Files.deleteIfExists(folder.resolve(id + KEPT));
			}
			for (String id : dead) {
				if (toDelete.stream().noneMatch(file -> idOf(file).equals(id))) {
					Files.deleteIfExists(folder.resolve(id + VOID));
				}
			}
		}
		catch (IOException | UncheckedIOException exception) {
			LOGGER.error("The area writes in {} cannot be listed", folder, exception);
		}
		found.sort(Comparator.comparingLong(stored -> stored.header.number()));
		found.forEach(this::list);
	}

	private static Set<String> idsWith(String suffix, List<Path> files) {
		return files.stream().filter(file -> file.toString().endsWith(suffix)).map(AreaRecords::idOf)
				.collect(Collectors.toCollection(HashSet::new));
	}

	private void list(Stored stored) {
		changes++;
		byId.put(stored.header.id(), stored);
		highestNumber = Math.max(highestNumber, stored.header.number());
		if (stored.header.undoes() != null) {
			undos.put(stored.header.undoes(), stored);
		}
	}

	private void unlist(Stored stored) {
		changes++;
		byId.remove(stored.header.id(), stored);
		if (stored.header.undoes() != null) {
			undos.remove(stored.header.undoes(), stored);
		}
	}

	/** Another number than before says that the list is no longer the same. */
	int changes() {
		return changes;
	}

	// ---- a write

	boolean any() {
		return !byId.isEmpty();
	}

	/** Whether a listed write reached the place around this block. */
	boolean covers(ResourceKey<Level> dimension, BlockPos pos) {
		return byId.values().stream().map(stored -> stored.header.entry())
				.anyMatch(entry -> entry.dimension().equals(dimension) && entry.shape().contains(pos));
	}

	boolean knows(UUID id) {
		return byId.containsKey(id);
	}

	/** @param undoes the write that is undone by this one, or null */
	Prepared prepare(AreaLabel label, AreaShape shape, AreaChange change, @Nullable UUID undoes) {
		ServerLevel level = change.chunks().level;
		AreaDelta delta = change.delta();
		List<ChunkPos> chunks = List.copyOf(delta.chunks());
		AreaHeader header = new AreaHeader(new AreaEntry(label, level.dimension(), shape, level.getGameTime(),
				System.currentTimeMillis()), nextNumber(change.chunks(), chunks), undoes, change.rewind() != null, chunks,
				Set.of(), AreaHeader.currentDataVersion());
		Path file = folder.resolve(label.id() + FRESH);
		return new Prepared(new Stored(header, file), delta, AtomicRollbackJournal.entry("area.record", () -> {
			try {
				AreaFile.write(file, header, delta.save());
				toDelete.remove(file);
				// an earlier try with this id may have left one that says it is void
				for (Path dead : toDelete.stream().filter(path -> idOf(path).equals(idOf(file))).toList()) {
					Files.deleteIfExists(dead);
					toDelete.remove(dead);
				}
				Files.deleteIfExists(folder.resolve(idOf(file) + VOID));
			}
			catch (IOException exception) {
				throw new UncheckedIOException("Could not write " + file, exception);
			}
		}, () -> delete(file)));
	}

	private long nextNumber(AreaChunks area, List<ChunkPos> written) {
		long number = Math.max(System.currentTimeMillis(), highestNumber + 1);
		for (ChunkPos chunk : written) {
			// a world whose files were deleted still has its stamps
			number = Math.max(number, AreaStamps.of(area.at(chunk)) + 1);
		}
		return number;
	}

	/**
	 * For a write that is made once more: whose it is and when it was made stay, and its file gets a new record. Its step
	 * has to be the last one, for nothing brings the old record back.
	 *
	 * @param record what the write has changed from here on, more than what is written now
	 */
	Prepared prepareAgain(Stored known, AreaChunks area, AreaDelta record) {
		List<ChunkPos> chunks = List.copyOf(record.chunks());
		AreaHeader old = known.header;
		AreaHeader header = new AreaHeader(old.entry(), nextNumber(area, chunks), old.undoes(), old.whole(), chunks, Set.of(),
				AreaHeader.currentDataVersion());
		return new Prepared(known.with(header), record, AtomicRollbackJournal.entry("area.record_again", () -> {
			try {
				AreaFile.write(known.file, header, record.save());
			}
			catch (IOException exception) {
				throw new UncheckedIOException("Could not write " + known.file, exception);
			}
		}, () -> {}));
	}

	/** The write stands. */
	void add(Prepared prepared, int applySerial) {
		prepared.stored().applySerial = applySerial;
		prepared.stored().inWorld = true;
		list(prepared.stored());
		bodies.put(prepared.stored().header.id(), prepared.delta());
	}

	/**
	 * Notes how the blocks stand that the write has only filled anew, for its record does not say. To be called right after the
	 * write. One that is gone already, where a second writing has not reached, stays known from the first.
	 */
	void noteRefilled(Prepared prepared, AreaChunks chunks) {
		Long2ObjectMap<ChunkDelta> cells = prepared.delta().byChunk();
		Long2ObjectMap<BlockState> refilled = new Long2ObjectOpenHashMap<>();
		for (long packed : prepared.delta().dataAfter().keySet()) {
			BlockPos pos = BlockPos.of(packed);
			ChunkDelta written = cells.get(ChunkPos.asLong(pos));
			if (written != null && written.indexOf(pos) >= 0) {
				continue;
			}
			BlockState now = chunks.state(pos);
			BlockState block = now.hasBlockEntity() ? now : prepared.stored().refilled.get(packed);
			if (block != null) {
				refilled.put(packed, block);
			}
		}
		prepared.stored().refilled = refilled;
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
		// one that is still to be finished at the next start would be finished then although it was undone
		boolean isWaiting = stored.late() && !stored.inWorld;
		return stored.header.undoes() == null && !isWaiting && !stored.is(FORGOTTEN)
				&& !undos.containsKey(stored.header.id());
	}

	/** Null if there is no such write, or if it was undone or forgotten. */
	@Nullable
	AreaHeader undoable(UUID id) {
		Stored stored = byId.get(id);
		return stored != null && isUndoable(stored) ? stored.header : null;
	}

	/** {@link #body(Stored)} of a listed write. */
	@Nullable
	AreaDelta body(UUID id) {
		return body(Objects.requireNonNull(byId.get(id), "stored"));
	}

	/** What a write changed; null if its file cannot be used, which is logged. */
	@Nullable
	AreaDelta body(Stored stored) {
		UUID id = stored.header.id();
		AreaDelta known = bodies.getIfPresent(id);
		if (known != null) {
			return known;
		}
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
		return rename(stored, stored.late() ? LATE + FORGOTTEN : FORGOTTEN);
	}

	/** The write has not happened: nothing of it stays, listed or set aside. A write whose undo it was stands again. */
	void drop(Stored stored) {
		unlist(stored);
		bodies.invalidate(stored.header.id());
		delete(stored.file);
		stopKeeping(stored);
	}

	// ---- when others rewind

	/** The writes that were made after the apply with this number, the oldest first. */
	List<Stored> madeAfter(int applySerial) {
		return byId.values().stream().filter(stored -> stored.applySerial > applySerial).toList();
	}

	/** The writes in a dimension that were made at this game time or later, the oldest first. */
	List<Stored> since(ResourceKey<Level> dimension, long gameTime) {
		return byId.values().stream().filter(stored -> stored.header.entry().dimension().equals(dimension)
				&& stored.header.entry().gameTime() >= gameTime).toList();
	}

	/** Whether the write is an undo or was undone, and its counterpart is one of these as well. */
	static boolean isUndoneAmong(Collection<Stored> writes, Stored write) {
		return writes.stream().anyMatch(other -> other.header.id().equals(write.header.undoes())
				|| write.header.id().equals(other.header.undoes()));
	}

	/** Takes a write off the list that may be made once more. Its file stays until it is {@link #drop dropped}. */
	void setAside(Stored stored) {
		unlist(stored);
	}

	/** One that was set aside stands after all. */
	void listAgain(Stored stored) {
		list(stored);
		List<Stored> all = new ArrayList<>(byId.values());
		all.sort(Comparator.comparingLong(one -> one.header.number()));
		byId.clear();
		all.forEach(one -> byId.put(one.header.id(), one));
	}

	void remember(Stored stored, Memory memory) {
		changes++;
		stored.memory = memory;
	}

	/** The listed writes that hold images of players. */
	List<Stored> withImages() {
		return byId.values().stream().filter(stored -> !stored.memory.images().isEmpty()).toList();
	}

	/**
	 * Others have gone back to before the write and left what it holds as it is. What somebody had carried off before the
	 * write is then no longer with them, so its undo takes no block away that it had brought: nobody has that any more.
	 */
	void keepBlocks(Stored stored) {
		if (stored.keepsBlocks) {
			return;
		}
		stored.keepsBlocks = true;
		try {
			Files.write(folder.resolve(stored.header.id() + KEPT), new byte[0]);
		}
		catch (IOException exception) {
			LOGGER.warn("Could not mark area write {}: undone after the next start, it takes blocks away that nobody has"
					+ " any more", stored.header.id(), exception);
		}
	}

	/** See {@link #keepBlocks}. */
	boolean keepsBlocks(UUID id) {
		Stored stored = byId.get(id);
		return stored != null && stored.keepsBlocks;
	}

	/**
	 * Others have taken back what the write had changed in a region. From here on it is the write of what lies outside, and
	 * one that lay in there as a whole is over. An undo that did not know this would take away what has just come back.
	 */
	void takenBack(Stored known, ServerLevel level, AABB region) {
		AreaHeader old = known.header;
		boolean isWhole = old.chunks().stream().allMatch(chunk -> covers(region, level, chunk));
		if (!isWhole && old.undoes() != null) {
			// what this one had undone cannot stand again in a part
			return;
		}
		AreaDelta written = isWhole ? null : body(known);
		AreaDelta rest = written != null ? written.outside(region) : null;
		if (rest == null || rest.isEmpty()) {
			drop(known);
			return;
		}
		AreaHeader header = new AreaHeader(old.entry(), old.number(), old.undoes(), old.whole(), List.copyOf(rest.chunks()),
				old.beings(), old.dataVersion());
		try {
			AreaFile.write(known.file, header, rest.save());
		}
		catch (IOException exception) {
			LOGGER.error("What others have left of area write {} cannot be written down, so it can no longer be undone",
					header.id(), exception);
			drop(known);
			return;
		}
		list(known.with(header));
		bodies.put(header.id(), rest);
	}

	private static boolean covers(AABB region, ServerLevel level, ChunkPos chunk) {
		return region.minX <= chunk.getMinBlockX() && region.maxX >= chunk.getMaxBlockX() + 1
				&& region.minZ <= chunk.getMinBlockZ() && region.maxZ >= chunk.getMaxBlockZ() + 1
				&& region.minY <= level.getMinBuildHeight() && region.maxY >= level.getMaxBuildHeight();
	}

	/** The write is made again, and its record says itself what its undo leads to. */
	void stopKeeping(Stored stored) {
		if (!stored.keepsBlocks) {
			return;
		}
		stored.keepsBlocks = false;
		try {
			Files.deleteIfExists(folder.resolve(stored.header.id() + KEPT));
		}
		catch (IOException exception) {
			LOGGER.warn("Could not take the mark off area write {}: undone after the next start, it leaves the blocks it had"
					+ " brought", stored.header.id(), exception);
		}
	}

	// ---- after a start, and at the end

	/** The writes of which it is not known that they were saved with the world, the oldest first. */
	List<Stored> unsaved() {
		return byId.values().stream().filter(stored -> !stored.saved()).toList();
	}

	/** An interrupted write is whole in the world from here on. */
	void finished(Stored stored) {
		stored.inWorld = true;
	}

	/** It could not be finished in this run, and people will go on there. */
	void leaveForNextStart(Stored stored) {
		if (!stored.late()) {
			rename(stored, LATE + (stored.is(FORGOTTEN) ? FORGOTTEN : FRESH));
		}
	}

	/**
	 * The world was saved for the last time: nobody has to look for the writes it holds at the next start.
	 *
	 * @param unsaved whether a chunk has not been saved since a write in it
	 */
	void worldSaved(BiPredicate<ResourceKey<Level>, ChunkPos> unsaved) {
		for (Stored stored : unsaved()) {
			ResourceKey<Level> dimension = stored.header.entry().dimension();
			if (stored.inWorld && stored.header.chunks().stream().noneMatch(chunk -> unsaved.test(dimension, chunk))) {
				foundSaved(stored);
			}
		}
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

	/** What stands before the first dot: every file of a write begins with its id. */
	private static String idOf(Path file) {
		String name = file.getFileName().toString();
		return name.substring(0, name.indexOf('.'));
	}

	// a file that stayed would be taken for a write to finish at the next start
	private void delete(Path file) {
		try {
			Files.deleteIfExists(file);
		}
		catch (IOException exception) {
			LOGGER.warn("Could not delete {}; it is tried again every tick", file, exception);
			toDelete.add(file);
			Path mark = folder.resolve(idOf(file) + VOID);
			try {
				Files.write(mark, new byte[0]);
			}
			catch (IOException failure) {
				LOGGER.error("Could not mark {} as void either: if the server stops before it is deleted, the write in it is"
						+ " carried out at the next start", file, failure);
			}
		}
	}

	void retryDeletes() {
		toDelete.removeIf(file -> {
			try {
				if (Files.deleteIfExists(file)) {
					LOGGER.info("Deleted {}", file);
				}
				Files.deleteIfExists(folder.resolve(idOf(file) + VOID));
				return true;
			}
			catch (IOException exception) {
				// logged when it failed first
				return false;
			}
		});
	}
}
