package rotp.core.subsystems.history.area;

import java.util.concurrent.CompletableFuture;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.image.Sampler;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.attachment.AttachmentHolder;

/**
 * The number of the last area write in a chunk. It is saved with the chunk's blocks, so a chunk read back from the disk
 * tells which writes it was saved with. No rewind touches it.
 */
final class AreaStamps {
	private AreaStamps() {}

	/** Zero for a chunk no area write has touched. */
	static long of(LevelChunk chunk) {
		Long stamp = chunk.getExistingDataOrNull(ModDataAttachmentTypes.HISTORY_AREA_SEQ.get());
		return stamp != null ? stamp : 0L;
	}

	static void set(LevelChunk chunk, long number) {
		chunk.setData(ModDataAttachmentTypes.HISTORY_AREA_SEQ.get(), number);
		chunk.setUnsaved(true);
	}

	/** The stamp a chunk was last saved with; zero for one that was never saved or cannot be read. */
	static CompletableFuture<Long> saved(ServerLevel level, ChunkPos chunk) {
		CollectFields fields = new CollectFields(
				new FieldSelector(AttachmentHolder.ATTACHMENTS_NBT_KEY, LongTag.TYPE, Sampler.AREA_STAMP_ID));
		return level.getChunkSource().chunkScanner().scanChunk(chunk, fields).handle((done, failure) ->
				failure == null && fields.getResult() instanceof CompoundTag saved
						? saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getLong(Sampler.AREA_STAMP_ID) : 0L);
	}
}
