package rotp.core.subsystems.history.area;

import java.util.List;

import rotp.core.api.history.AreaShape;

import net.minecraft.world.level.ChunkPos;

/**
 * The cells of a place in one fixed order: chunk by chunk as the shape lists them, and in each chunk from the bottom up
 * in the order of {@link rotp.core.subsystems.history.journal.ChunkPage#pack}. A note keeps its blocks by their number in
 * this order.
 */
final class AreaLayout {
	/** The lowest and the highest block height with cells: those of the shape that the level reached when it was noted. */
	final int minY;
	final int maxY;
	final List<ChunkPos> chunks;
	/** For each chunk its columns that belong to the place, as z in the chunk << 4 | x in the chunk, rising. */
	private final int[][] columns;
	private final int[] firstCell;
	private final int size;

	AreaLayout(AreaShape shape, int minY, int maxY) {
		this.minY = minY;
		this.maxY = maxY;
		this.chunks = shape.chunks();
		this.columns = new int[chunks.size()][];
		this.firstCell = new int[chunks.size()];
		int heights = Math.max(0, maxY - minY + 1);
		int cells = 0;
		int[] found = new int[256];
		for (int index = 0; index < columns.length; index++) {
			ChunkPos chunk = chunks.get(index);
			int count = 0;
			for (int column = 0; column < 256; column++) {
				if (shape.containsColumn(chunk.getBlockX(column & 15), chunk.getBlockZ(column >> 4))) {
					found[count++] = column;
				}
			}
			columns[index] = java.util.Arrays.copyOf(found, count);
			firstCell[index] = cells;
			cells += count * heights;
		}
		this.size = cells;
	}

	int size() {
		return size;
	}

	int[] columns(int chunk) {
		return columns[chunk];
	}

	/** The number of the chunk's lowest cell; its others follow. */
	int firstCell(int chunk) {
		return firstCell[chunk];
	}
}
