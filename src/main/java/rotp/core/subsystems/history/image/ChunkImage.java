package rotp.core.subsystems.history.image;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/**
 * What a chunk held at a mark besides its blocks: the saved data of each block entity, by packed block position, and
 * the chunk's data attachments.
 */
public final class ChunkImage {
	public final Long2ObjectOpenHashMap<TagBytes> blockEntities = new Long2ObjectOpenHashMap<>(4);
	@Nullable public TagBytes attachments;

	public long size() {
		long size = attachments != null ? attachments.size() : 0L;
		for (TagBytes blockEntity : blockEntities.values()) {
			size += blockEntity.size() + 16L;
		}
		return size;
	}

	public boolean isEmpty() {
		return attachments == null && blockEntities.isEmpty();
	}
}
