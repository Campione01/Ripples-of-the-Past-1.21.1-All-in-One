package rotp.core.subsystems.history.area;

import java.util.BitSet;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.world.level.ChunkPos;

/** The cells a delta writes, made for asking about millions of neighbours. */
final class CellSet {
	/** For each chunk one bit a cell, numbered as in {@link rotp.core.subsystems.history.journal.ChunkPage#pack}. */
	private final Long2ObjectOpenHashMap<BitSet> chunks = new Long2ObjectOpenHashMap<>();
	private final int minBuildHeight;
	private long lastChunk = ChunkPos.INVALID_CHUNK_POS;
	@Nullable private BitSet last;

	CellSet(AreaDelta delta, int minBuildHeight) {
		this.minBuildHeight = minBuildHeight;
		for (ChunkDelta part : delta.cells()) {
			BitSet cells = chunks.computeIfAbsent(part.chunk.toLong(), chunk -> new BitSet());
			for (int index = 0; index < part.size(); index++) {
				cells.set(part.cell(index));
			}
		}
	}

	boolean contains(int x, int y, int z) {
		long chunk = ChunkPos.asLong(x >> 4, z >> 4);
		if (chunk != lastChunk) {
			lastChunk = chunk;
			last = chunks.get(chunk);
		}
		return last != null && y >= minBuildHeight && last.get((y - minBuildHeight) << 8 | (z & 15) << 4 | x & 15);
	}
}
