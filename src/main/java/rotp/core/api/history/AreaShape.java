package rotp.core.api.history;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

/**
 * A place in a level: an upright cylinder of blocks. A block belongs to it if its column is at most
 * {@code radiusBlocks} away from the centre's column and it lies at most {@code upBlocks} above and
 * {@code downBlocks} below the centre. Whoever stands with their feet in such a block is in the place.
 * Knows no level and may be used on both sides. A place is written within one tick, so it holds at most
 * {@link #MAX_CELLS} blocks; a larger one cannot be made.
 *
 * @param centre       the middle block
 * @param radiusBlocks from 0 to {@link #MAX_RADIUS_BLOCKS}
 * @param upBlocks     from 0 to {@link #MAX_HEIGHT_BLOCKS}
 * @param downBlocks   from 0 to {@link #MAX_HEIGHT_BLOCKS}
 */
public record AreaShape(BlockPos centre, int radiusBlocks, int upBlocks, int downBlocks) {
	public static final int MAX_RADIUS_BLOCKS = 64;
	public static final int MAX_HEIGHT_BLOCKS = 384;
	/** Just enough for {@link #around} with a radius of 56 blocks, the largest place whose write was measured. */
	public static final int MAX_CELLS = 1_113_000;

	public AreaShape {
		centre = Objects.requireNonNull(centre, "centre").immutable();
		requireWithin("radiusBlocks", radiusBlocks, MAX_RADIUS_BLOCKS);
		requireWithin("upBlocks", upBlocks, MAX_HEIGHT_BLOCKS);
		requireWithin("downBlocks", downBlocks, MAX_HEIGHT_BLOCKS);
		requireWithin("The number of blocks", cells(radiusBlocks, upBlocks, downBlocks), MAX_CELLS);
	}

	/** How many blocks a place of this size holds; more than {@link #MAX_CELLS} are too many. */
	public static int cells(int radiusBlocks, int upBlocks, int downBlocks) {
		int columns = 0;
		for (int dx = -radiusBlocks; dx <= radiusBlocks; dx++) {
			columns += 2 * (int) Math.sqrt(radiusBlocks * radiusBlocks - dx * dx) + 1;
		}
		return columns * (upBlocks + 1 + downBlocks);
	}

	private static void requireWithin(String name, int blocks, int most) {
		if (blocks < 0 || blocks > most) {
			throw new IllegalArgumentException(name + " must be 0 to " + most + ": " + blocks);
		}
	}

	/** As far up and down as to the sides. */
	public static AreaShape around(BlockPos centre, int radiusBlocks) {
		return new AreaShape(centre, radiusBlocks, radiusBlocks, radiusBlocks);
	}

	/** The lowest block height that belongs to the place, whether the level reaches that far down or not. */
	public int minY() {
		return centre.getY() - downBlocks;
	}

	/** The highest block height that belongs to the place, whether the level reaches that far up or not. */
	public int maxY() {
		return centre.getY() + upBlocks;
	}

	public boolean containsColumn(int x, int z) {
		return isWithin(radiusBlocks, x, z);
	}

	private boolean isWithin(int radius, int x, int z) {
		int dx = x - centre.getX();
		int dz = z - centre.getZ();
		return Math.abs(dx) <= radius && Math.abs(dz) <= radius && dx * dx + dz * dz <= radius * radius;
	}

	public boolean contains(int x, int y, int z) {
		return y >= minY() && y <= maxY() && containsColumn(x, z);
	}

	public boolean contains(BlockPos pos) {
		return contains(pos.getX(), pos.getY(), pos.getZ());
	}

	/** The smallest box that holds every block of the place, in block coordinates. */
	public AABB bounds() {
		return new AABB(centre.getX() - radiusBlocks, minY(), centre.getZ() - radiusBlocks,
				centre.getX() + radiusBlocks + 1, maxY() + 1, centre.getZ() + radiusBlocks + 1);
	}

	/** The chunks with at least one column of the place, in a fixed order. */
	public List<ChunkPos> chunks() {
		return chunksWithin(radiusBlocks);
	}

	/** {@link #chunks} and those that a block of the place touches from outside. */
	public List<ChunkPos> chunksWithEdge() {
		return chunksWithin(radiusBlocks + 1);
	}

	private List<ChunkPos> chunksWithin(int radius) {
		List<ChunkPos> chunks = new ArrayList<>();
		int minX = SectionPos.blockToSectionCoord(centre.getX() - radius);
		int maxX = SectionPos.blockToSectionCoord(centre.getX() + radius);
		int minZ = SectionPos.blockToSectionCoord(centre.getZ() - radius);
		int maxZ = SectionPos.blockToSectionCoord(centre.getZ() + radius);
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				ChunkPos chunk = new ChunkPos(x, z);
				// the column of the chunk that is nearest to the centre decides
				if (isWithin(radius, Math.clamp(centre.getX(), chunk.getMinBlockX(), chunk.getMaxBlockX()),
						Math.clamp(centre.getZ(), chunk.getMinBlockZ(), chunk.getMaxBlockZ()))) {
					chunks.add(chunk);
				}
			}
		}
		return chunks;
	}
}
