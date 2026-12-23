package rotp.core.subsystems.history.journal;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One chunk's block journal of one session: for each block that changed since the mark, the state it had at the mark.
 * A block is recorded once, the first time it changes.
 */
public final class ChunkPage {
	/** What one record is counted as against a session's memory cap. */
	public static final int BYTES_PER_RECORD = 16;

	private final Int2ObjectOpenHashMap<BlockState> records = new Int2ObjectOpenHashMap<>();

	public static int pack(BlockPos pos, int minBuildHeight) {
		return ((pos.getY() - minBuildHeight) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
	}

	public static BlockPos unpack(int packed, ChunkPos chunk, int minBuildHeight) {
		return new BlockPos(chunk.getMinBlockX() + (packed & 15), (packed >> 8) + minBuildHeight,
				chunk.getMinBlockZ() + ((packed >> 4) & 15));
	}

	/** @return whether the block was not yet in the journal */
	public boolean recordIfAbsent(int packed, BlockState stateAtMark) {
		return records.putIfAbsent(packed, stateAtMark) == null;
	}

	public BlockState get(int packed) {
		return records.get(packed);
	}

	public BlockState remove(int packed) {
		return records.remove(packed);
	}

	public void put(int packed, BlockState stateAtMark) {
		records.put(packed, stateAtMark);
	}

	public boolean contains(int packed) {
		return records.containsKey(packed);
	}

	/** Empty again, for a journal that starts anew; the room a large change took is given back. */
	public void clear() {
		records.clear();
		records.trim(Hash.DEFAULT_INITIAL_SIZE);
	}

	public int size() {
		return records.size();
	}

	public boolean isEmpty() {
		return records.isEmpty();
	}

	public Iterable<Int2ObjectMap.Entry<BlockState>> entries() {
		return records.int2ObjectEntrySet();
	}

	/** The packed positions as they are now, safe to walk while records are removed. */
	public int[] positions() {
		return records.keySet().toIntArray();
	}
}
