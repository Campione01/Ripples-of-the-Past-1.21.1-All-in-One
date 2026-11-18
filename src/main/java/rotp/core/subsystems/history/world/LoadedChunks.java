package rotp.core.subsystems.history.world;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.mixin.history.ChunkMapHistoryAccessor;
import rotp.core.subsystems.history.journal.HistoryChunk;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The chunks of a level that are loaded in the sense of the chunk events: after their load event and before their
 * unload event. That includes chunks below the full status and chunks waiting to unload, which the level's own
 * lookups do not return.
 */
public final class LoadedChunks {
	private LoadedChunks() {}

	/** A chunk waiting to unload can be met twice; callers tell by position. */
	public static void forEach(ServerLevel level, Consumer<LevelChunk> action) {
		ChunkMap chunkMap = level.getChunkSource().chunkMap;
		for (ChunkHolder holder : chunkMap.getChunks()) {
			LevelChunk chunk = of(holder);
			if (chunk != null) {
				action.accept(chunk);
			}
		}
		for (ChunkHolder holder : ((ChunkMapHistoryAccessor) chunkMap).jojo_ripples$pendingUnloads().values()) {
			LevelChunk chunk = of(holder);
			if (chunk != null) {
				action.accept(chunk);
			}
		}
	}

	@Nullable
	public static LevelChunk find(ServerLevel level, long pos) {
		ChunkMap chunkMap = level.getChunkSource().chunkMap;
		LevelChunk chunk = of(chunkMap.getVisibleChunkIfPresent(pos));
		return chunk != null ? chunk : of(((ChunkMapHistoryAccessor) chunkMap).jojo_ripples$pendingUnloads().get(pos));
	}

	@Nullable
	private static LevelChunk of(@Nullable ChunkHolder holder) {
		if (holder == null) {
			return null;
		}
		ChunkAccess latest = holder.getLatestChunk();
		LevelChunk chunk = latest instanceof LevelChunk full ? full
				: latest instanceof ImposterProtoChunk imposter ? imposter.getWrapped() : null;
		return chunk != null && ((HistoryChunk) chunk).jojo_ripples$historyLoaded() ? chunk : null;
	}
}
