package rotp.core.api.history;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

/**
 * What a ranged mark session is opened with: a square of chunks around a centre, in one level.
 *
 * @param maxBlocks            how many different blocks the journal may hold; one more closes the session
 * @param sampleBlockEntities  whether the block entities of the loaded chunks of the square are sampled at the mark,
 *                             so that their contents go back with the blocks
 */
public record RangedMarkRequest(
		ResourceLocation source,
		@Nullable UUID owner,
		ChunkPos center,
		int chunkRadius,
		int maxBlocks,
		boolean sampleBlockEntities) {

	public static final int MAX_CHUNK_RADIUS = 32;

	public RangedMarkRequest {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(center, "center");
		if (chunkRadius < 0 || chunkRadius > MAX_CHUNK_RADIUS) {
			throw new IllegalArgumentException("chunkRadius must be in [0, " + MAX_CHUNK_RADIUS + "]");
		}
		if (maxBlocks <= 0) {
			throw new IllegalArgumentException("maxBlocks must be positive");
		}
	}
}
