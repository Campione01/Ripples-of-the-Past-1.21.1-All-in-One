package rotp.core.subsystems.history.image;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * What a chunk held at a mark besides its blocks: the saved data of each block entity, by packed block position, and
 * the chunk's data attachments.
 */
public final class ChunkImage {
	public final Long2ObjectOpenHashMap<TagBytes> blockEntities = new Long2ObjectOpenHashMap<>(4);
	@Nullable public TagBytes attachments;
	/** The block entities themselves where their data alone may not bring them back. In memory only. */
	@Nullable private Long2ObjectOpenHashMap<BlockEntity> living;

	/** @param object null to keep none */
	public void keep(BlockPos pos, @Nullable BlockEntity object) {
		if (object != null) {
			if (living == null) {
				living = new Long2ObjectOpenHashMap<>(2);
			}
			living.put(pos.asLong(), object);
		}
		else if (living != null && living.remove(pos.asLong()) != null && living.isEmpty()) {
			living = null;
		}
	}

	@Nullable
	public BlockEntity living(BlockPos pos) {
		return living != null ? living.get(pos.asLong()) : null;
	}

	public boolean keepsObjects() {
		return living != null;
	}

	/** The positions with an object, safe to walk while objects are put in or taken out. */
	public long[] objectPositions() {
		return living != null ? living.keySet().toLongArray() : new long[0];
	}

	/**
	 * The chunk leaves memory and its block entities with it: they come back as other objects. One that was taken out of
	 * the world before stays here, nothing else has it any more.
	 */
	public void chunkUnloaded() {
		if (living != null) {
			living.values().removeIf(object -> !object.isRemoved());
			if (living.isEmpty()) {
				living = null;
			}
		}
	}

	public ChunkImage copy() {
		ChunkImage copy = new ChunkImage();
		copy.attachments = attachments;
		copy.blockEntities.putAll(blockEntities);
		copy.living = living != null ? living.clone() : null;
		return copy;
	}

	/** Forgets the block entity of one position. */
	public void remove(BlockPos pos) {
		blockEntities.remove(pos.asLong());
		keep(pos, null);
	}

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
