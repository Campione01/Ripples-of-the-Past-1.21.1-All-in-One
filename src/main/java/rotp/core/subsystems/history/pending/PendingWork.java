package rotp.core.subsystems.history.pending;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.world.InMemoryEntities;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.Util;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Settles what the pending store holds, each at the moment the game itself touches that part of the world: a chunk's
 * patch when the chunk loads, an entity's stale copy when it loads, an offline player's data when the world is saved.
 */
public final class PendingWork {
	private static final Logger LOGGER = LogUtils.getLogger();
	// what a rewind leaves alone in a player's file
	private static final List<String> KEPT_PLAYER_KEYS = List.of("recipeBook", "playerGameType", "previousPlayerGameType");

	private PendingWork() {}

	/** A level came up: its store, if it has one, is read and counted. */
	public static void levelLoaded(ServerLevel level) {
		PendingStore store = PendingStore.existing(level);
		if (store != null) {
			PendingStore.refreshFlags(level.getServer());
		}
	}

	/**
	 * In the chunk's load event, before any session looks at the chunk and before a client gets it.
	 *
	 * @param writerOf finds the open session that made a patch, if any
	 * @param later    runs work at the end of the tick
	 */
	public static void chunkLoaded(ServerLevel level, LevelChunk chunk,
			java.util.function.Function<UUID, BlockJournal.Source> writerOf, Consumer<Runnable> later) {
		PendingStore store = PendingStore.existing(level);
		long pos = chunk.getPos().toLong();
		ChunkPatch patch = store != null ? store.patch(pos) : null;
		if (patch == null) {
			return;
		}
		if (stampOf(chunk) >= patch.sequence) {
			// applied and saved with the chunk already; only the store's own save was missed
			store.removePatch(pos);
			return;
		}
		try {
			patch.apply(level, chunk, patch.session != null ? writerOf.apply(patch.session) : null, later);
		}
		catch (RuntimeException exception) {
			// The chunk is in play from here on: a later load must not replay the mark over what happens in it.
			LOGGER.error("World history: the pending patch of chunk {} in {} failed; the chunk keeps what it holds",
					chunk.getPos(), level.dimension().location(), exception);
		}
		// the stamp is saved with the chunk's blocks, so the patch is never applied twice to the same saved chunk
		chunk.setData(ModDataAttachmentTypes.HISTORY_PATCH_SEQ.get(), patch.sequence);
		chunk.setUnsaved(true);
	}

	/** The chunk's data was written: a patch it already holds is done with. */
	public static void chunkSaved(ServerLevel level, ChunkAccess chunk) {
		PendingStore store = PendingStore.existing(level);
		long pos = chunk.getPos().toLong();
		ChunkPatch patch = store != null ? store.patch(pos) : null;
		if (patch != null && stampOf(chunk) >= patch.sequence) {
			store.removePatch(pos);
			if (store.patchCount() == 0) {
				PendingStore.refreshFlags(level.getServer());
			}
		}
	}

	private static long stampOf(ChunkAccess chunk) {
		Long stamp = chunk.getExistingDataOrNull(ModDataAttachmentTypes.HISTORY_PATCH_SEQ.get());
		return stamp != null ? stamp : 0L;
	}

	/**
	 * Whether an entity loading from a chunk is a copy a rewind has replaced; such a copy must not join. What it holds that
	 * is proof against Stands is no longer in it then, see {@link #handOver}.
	 */
	public static boolean isStaleCopy(MinecraftServer server, Entity entity) {
		PendingStore store = PendingStore.existingGlobal(server);
		if (store == null || !store.hasTombstone(entity.getUUID()) || StandProofHistory.isItself(entity)) {
			return false;
		}
		long stamp = EntityImages.stampOf(entity);
		boolean itemsBack = store.hasItemsBack(entity.getUUID(), stamp);
		boolean stale = store.stops(entity.getUUID(), stamp);
		if (stale) {
			if (!itemsBack) {
				handOver(server, entity);
			}
			if (store.tombstoneCount() == 0) {
				PendingStore.refreshFlags(server);
			}
		}
		return stale;
	}

	/**
	 * No rewind takes an item proof against Stands from its carrier: the entity the rewind has made of the stale copy gets
	 * them in the places where they lie in that one. If it is not in memory, or holds others by now, they lie down there.
	 */
	private static void handOver(MinecraftServer server, Entity stale) {
		HolderLookup.Provider registries = server.registryAccess();
		CompoundTag before = EntityImages.save(stale);
		if (before == null || !StandProofHistory.hasProtectedContents(before, registries)) {
			return;
		}
		Entity carrier = InMemoryEntities.find(server, stale.getUUID());
		CompoundTag copy = carrier != null ? EntityImages.save(carrier) : null;
		List<ItemStack> over = new ArrayList<>();
		if (copy == null || StandProofHistory.hasProtectedContents(copy, registries)) {
			carrier = stale;
			over.addAll(StandProofHistory.looseStacks(before, registries));
		}
		else {
			StandProofHistory.turnBack(copy, before, registries, over);
			over.addAll(EntityCopies.restore(carrier, copy, true).over());
			over.addAll(EntityCopies.handOn(carrier, StandProofHistory.withoutPlace(before, registries)));
		}
		Leftovers.lay((ServerLevel) carrier.level(), carrier.position(), over);
	}

	/** One server's request for the oldest cold patch while its level's pending store is over the cap. */
	public static final class Relief {
		private static final int RETRY_INTERVAL_TICKS = 20;
		private static final int TIMEOUT_TICKS = 100;
		private static final int FULL_RADIUS = 0;
		private static final TicketType<ChunkPos> TICKET = TicketType.create("rotp_history_pending_relief",
				Comparator.comparingLong(ChunkPos::toLong), TIMEOUT_TICKS);

		private record Request(ServerLevel level, ChunkPos chunk, int startTick) {}

		@Nullable private Request request;

		public void tick(MinecraftServer server, int tick) {
			if (request != null) {
				if (finished(request, tick)) {
					cancel();
				}
				return;
			}
			if (PendingStore.anyPatch && tick % RETRY_INTERVAL_TICKS == 0) {
				requestOldest(server, tick);
			}
		}

		private void requestOldest(MinecraftServer server, int tick) {
			long cap = HistorySettings.pendingMaxBytes();
			for (ServerLevel level : server.getAllLevels()) {
				PendingStore store = PendingStore.existing(level);
				if (store != null && store.patchBytes() > cap) {
					// A loaded patch is already applied and leaves the store with the next chunk save.
					ChunkPos oldest = store.oldestPatch(chunk -> LoadedChunks.find(level, chunk) == null);
					if (oldest != null) {
						level.getChunkSource().addRegionTicket(TICKET, oldest, FULL_RADIUS, oldest);
						request = new Request(level, oldest, tick);
						return;
					}
				}
			}
		}

		private static boolean finished(Request request, int tick) {
			ServerLevel level = request.level();
			ChunkPos pos = request.chunk();
			PendingStore store = PendingStore.existing(level);
			if (store == null || store.patchBytes() <= HistorySettings.pendingMaxBytes()
					|| tick - request.startTick() >= TIMEOUT_TICKS) {
				return true;
			}
			ChunkPatch patch = store.patch(pos.toLong());
			if (patch == null) {
				return true;
			}
			// The chunk load event applies the patch. Its replay stamp acknowledges completion.
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
			return chunk != null && stampOf(chunk) >= patch.sequence;
		}

		public void cancel(ServerLevel level) {
			if (request != null && request.level() == level) {
				cancel();
			}
		}

		public void cancel() {
			if (request != null) {
				ChunkPos chunk = request.chunk();
				request.level().getChunkSource().removeRegionTicket(TICKET, chunk, FULL_RADIUS, chunk);
				request = null;
			}
		}
	}

	/**
	 * With the world's save: the players who were offline at their rewind get its data in their files, so a player's
	 * file and the world change together.
	 */
	public static void worldSaved(MinecraftServer server) {
		PendingStore store = PendingStore.existingGlobal(server);
		if (store == null || store.players().isEmpty()) {
			return;
		}
		Path directory = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
		for (Map.Entry<UUID, EntityImage> entry : List.copyOf(store.players().entrySet())) {
			UUID uuid = entry.getKey();
			if (server.getPlayerList().getPlayer(uuid) != null) {
				// online: he is put back at the end of his login's tick
				continue;
			}
			try {
				if (writePlayerFile(directory, uuid, entry.getValue(), server.registryAccess())) {
					store.removePlayer(uuid);
				}
			}
			catch (IOException | RuntimeException exception) {
				LOGGER.error("World history: the rewound data of offline player {} could not be written", uuid, exception);
			}
		}
		PendingStore.refreshFlags(server);
	}

	/** @return false if the player has no room for all that is theirs: then they get it at their login, some of it at their feet */
	private static boolean writePlayerFile(Path directory, UUID uuid, EntityImage image, HolderLookup.Provider registries)
			throws IOException {
		Path file = directory.resolve(uuid + ".dat");
		CompoundTag current = read(file);
		List<ItemStack> over = new ArrayList<>();
		CompoundTag saved = EntityImages.playerToReturn(image, current, registries, over);
		if (!over.isEmpty()) {
			return false;
		}
		if (current != null) {
			for (String key : KEPT_PLAYER_KEYS) {
				if (current.contains(key)) {
					saved.put(key, current.get(key).copy());
				}
			}
		}
		Files.createDirectories(directory);
		Path temp = Files.createTempFile(directory, uuid + "-", ".dat");
		try {
			NbtIo.writeCompressed(saved, temp);
			if (!Util.safeReplaceOrMoveFile(file, temp, directory.resolve(uuid + ".dat_old"), false)) {
				throw new IOException("Could not publish offline history for " + uuid);
			}
			return true;
		}
		catch (IOException | RuntimeException failure) {
			// the next save writes a new one
			try {
				Files.deleteIfExists(temp);
			}
			catch (IOException cleanup) {
				failure.addSuppressed(cleanup);
			}
			throw failure;
		}
	}

	/** What a player who is away would log in with, as saved; null if there is nothing, or nothing that can be read. */
	@Nullable
	public static CompoundTag dataOfAbsentPlayer(MinecraftServer server, UUID uuid) {
		PendingStore store = PendingStore.existingGlobal(server);
		EntityImage waiting = store != null ? store.player(uuid) : null;
		if (waiting != null) {
			return waiting.data().decode();
		}
		try {
			return read(server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(uuid + ".dat"));
		}
		catch (IOException | RuntimeException exception) {
			LOGGER.error("World history: the file of offline player {} could not be read", uuid, exception);
			return null;
		}
	}

	@Nullable
	private static CompoundTag read(Path file) throws IOException {
		return Files.isRegularFile(file) ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()) : null;
	}
}
