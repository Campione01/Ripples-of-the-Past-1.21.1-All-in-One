package rotp.core.subsystems.history.area;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.logging.LogUtils;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaShape;
import rotp.core.api.time.TimeImmunities.Rewinder;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.IOUtilities;

/** The noted places of this world, a file for each. Server thread only. */
final class AreaNotes {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final String SUFFIX = ".dat";
	private static final int BODIES_KEPT = 4;

	private final MinecraftServer server;
	private final Path folder;
	private final Map<UUID, AreaHeader> byId = new LinkedHashMap<>();
	private final Cache<UUID, NoteBody> bodies = CacheBuilder.newBuilder().maximumSize(BODIES_KEPT).softValues().build();

	AreaNotes(MinecraftServer server, Path folder) {
		this.server = server;
		this.folder = folder;
	}

	/** Reads what earlier runs left. */
	void load() {
		byId.clear();
		bodies.invalidateAll();
		if (!Files.isDirectory(folder)) {
			return;
		}
		IOUtilities.tryCleanupTempFiles(folder, null);
		List<AreaHeader> found = new ArrayList<>();
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.filter(path -> path.getFileName().toString().endsWith(SUFFIX)).toList()) {
				try {
					found.add(AreaFile.readHeader(file));
				}
				catch (IOException exception) {
					LOGGER.error("The noted place in {} is left out: its file cannot be read", file, exception);
				}
			}
		}
		catch (IOException | UncheckedIOException exception) {
			LOGGER.error("The noted places in {} cannot be listed", folder, exception);
		}
		found.sort(Comparator.comparingLong(header -> header.entry().realTimeMillis()));
		found.forEach(header -> byId.put(header.id(), header));
		watchBeings();
	}

	/** The oldest first. */
	List<AreaEntry> list() {
		return byId.values().stream().map(AreaHeader::entry).toList();
	}

	/** Null if there is no such note. */
	@Nullable
	AreaHeader header(UUID id) {
		return byId.get(id);
	}

	/** Notes the place as it is now. Throws if it could not be saved; then there is no note. */
	void add(AreaLabel label, AreaShape shape, AreaChunks chunks) throws IOException {
		ServerLevel level = chunks.level;
		NoteBody body = NoteBody.read(chunks, shape, new Rewinder(label.source(), label.owner()));
		AreaHeader header = new AreaHeader(new AreaEntry(label, level.dimension(), shape, level.getGameTime(),
				System.currentTimeMillis()), 0L, null, false, List.of(), Set.copyOf(body.beings().keySet()),
				AreaHeader.currentDataVersion());
		AreaFile.write(file(label.id()), header, body.save());
		byId.put(label.id(), header);
		bodies.put(label.id(), body);
		watchBeings();
	}

	/** Null if its file cannot be used, which is logged. */
	@Nullable
	NoteBody body(AreaHeader header) {
		UUID id = header.id();
		NoteBody known = bodies.getIfPresent(id);
		if (known != null) {
			return known;
		}
		if (header.dataVersion() != AreaHeader.currentDataVersion()) {
			LOGGER.warn("The noted place {} was saved by another version of the game and cannot be used", id);
			return null;
		}
		try {
			NoteBody body = NoteBody.load(AreaFile.readBody(file(id)), header.entry().shape(), header.entry().dimension(),
					server.registryAccess().lookupOrThrow(Registries.BLOCK));
			bodies.put(id, body);
			return body;
		}
		catch (IOException | RuntimeException exception) {
			LOGGER.error("The file of the noted place {} cannot be read", id, exception);
			return null;
		}
	}

	/** @return false if there is no such note, or if its file could not be deleted, which is logged */
	boolean forget(UUID id) {
		if (!byId.containsKey(id)) {
			return false;
		}
		try {
			Files.deleteIfExists(file(id));
		}
		catch (IOException exception) {
			LOGGER.error("The noted place {} could not be forgotten", id, exception);
			return false;
		}
		byId.remove(id);
		bodies.invalidate(id);
		watchBeings();
		return true;
	}

	private void watchBeings() {
		Set<UUID> beings = new HashSet<>();
		byId.values().forEach(header -> beings.addAll(header.beings()));
		NotedBeings.watch(server, beings);
	}

	private Path file(UUID id) {
		return folder.resolve(id + SUFFIX);
	}
}
