package rotp.core.subsystems.history.image;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import rotp.core.subsystems.history.pending.ChunkPatch;

/**
 * One level at a mark, apart from its entities.
 */
public final class LevelImage {
	/** Chunks whose block entities and attachments were sampled: loaded at the mark, or sampled when they loaded. */
	public final LongOpenHashSet seen = new LongOpenHashSet();
	/** Seen chunks that differed from the mark when they unloaded and have not loaded again. */
	public final LongOpenHashSet unloadedChanged = new LongOpenHashSet();
	/** The first queue displaced since this mark, until the chunk loads. A present null means the disk alone. */
	public final Long2ObjectOpenHashMap<ChunkPatch> beforePatch = new Long2ObjectOpenHashMap<>(0);
	/** Only for changed chunks of a square, until they load again. No inventories are retained here. */
	public final Long2ObjectOpenHashMap<long[]> storedContainers = new Long2ObjectOpenHashMap<>(0);
	/** Only for seen chunks that hold a block entity or an attachment. */
	public final Long2ObjectOpenHashMap<ChunkImage> chunks = new Long2ObjectOpenHashMap<>();
	/**
	 * Chunks a player has had in his view since the mark. Filled only by a session whose rewind reaches chunks near
	 * players alone; a chunk never leaves it while the session is open. For a session of a square these are its chunks.
	 */
	public final LongOpenHashSet nearPlayers = new LongOpenHashSet();
	public final Map<String, SavedImage> savedData = new HashMap<>();
	@Nullable public TagBytes attachments;

	public long gameTime;
	public long dayTime;
	/** Only a level that owns its weather has one. */
	@Nullable public Weather weather;

	public record Weather(int clearTime, int rainTime, int thunderTime, boolean raining, boolean thundering) {}
}
