package rotp.core.subsystems.history.image;

import java.util.List;
import java.util.function.BinaryOperator;
import java.util.function.Predicate;
import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.copy.BlockCopies;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Reads the saved form of what a mark keeps besides blocks and entities.
 */
public final class Sampler {
	private static final Logger LOGGER = LogUtils.getLogger();

	/** Blocks the service never writes back, and whose block entities it does not sample. */
	public static final TagKey<Block> EXEMPT_BLOCKS = TagKey.create(Registries.BLOCK, JojoMod.resLoc("history_exempt"));

	/** The id of the chunk attachment that numbers the last pending patch applied; never part of an image. */
	public static final String PATCH_STAMP_ID = JojoMod.MOD_ID + ":history_patch_seq";

	/** The id of the chunk attachment with the number of the last area write; never part of an image. */
	public static final String AREA_STAMP_ID = JojoMod.MOD_ID + ":history_area_seq";

	/** Whether a chunk attachment is one of the service's own stamps, which no rewind changes. */
	public static boolean isOwnStamp(String attachmentId) {
		return attachmentId.equals(PATCH_STAMP_ID) || attachmentId.equals(AREA_STAMP_ID);
	}

	private Sampler() {}

	/** @param alone while the chunk is being loaded; {@link #complete} asks later for what may not be asked then */
	public static ChunkImage chunk(LevelChunk chunk, HolderLookup.Provider registries, boolean alone) {
		ChunkImage image = new ChunkImage();
		for (BlockPos pos : List.copyOf(chunk.getBlockEntitiesPos())) {
			if (chunk.getBlockState(pos).is(EXEMPT_BLOCKS)) {
				continue;
			}
			CompoundTag saved = BlockCopies.take(chunk, pos, alone);
			if (saved != null) {
				image.blockEntities.put(pos.asLong(), TagBytes.of(saved));
				image.keep(pos, BlockCopies.living(chunk, pos, saved));
			}
		}
		CompoundTag attachments = chunkAttachments(chunk, registries);
		if (attachments != null) {
			image.attachments = TagBytes.of(attachments);
		}
		return image;
	}

	/**
	 * Completes an image that was taken alone, at the end of that tick.
	 *
	 * @param exchange gets each old and new copy and answers with what the image shall hold
	 */
	public static void complete(LevelChunk chunk, ChunkImage image, HolderLookup.Provider registries,
			BinaryOperator<TagBytes> exchange) {
		for (long packed : image.objectPositions()) {
			BlockPos pos = BlockPos.of(packed);
			BlockEntity block = image.living(pos);
			TagBytes taken = image.blockEntities.get(packed);
			if (taken == null || block == null || block != BlockCopies.at(chunk, pos)) {
				continue;
			}
			CompoundTag complete = BlockCopies.complete(taken.decode(), block, registries);
			image.blockEntities.put(packed, exchange.apply(taken, TagBytes.of(complete)));
			image.keep(pos, BlockCopies.inParts(complete) ? block : null);
		}
	}

	/** The chunk's saved attachments without the service's own stamps; null if there is none. */
	@Nullable
	public static CompoundTag chunkAttachments(LevelChunk chunk, HolderLookup.Provider registries) {
		if (!chunk.hasAttachments()) {
			return null;
		}
		CompoundTag saved = chunk.writeAttachmentsToNBT(registries);
		if (saved == null) {
			return null;
		}
		saved.remove(PATCH_STAMP_ID);
		saved.remove(AREA_STAMP_ID);
		return saved.isEmpty() ? null : saved;
	}

	/**
	 * Whether the chunk's block entities or attachments differ from its image (null: it had none), asked while the chunk
	 * leaves memory. A block entity whose data is not enough counts as different: its contents may not be asked for now.
	 */
	public static boolean differs(LevelChunk chunk, @Nullable ChunkImage image, HolderLookup.Provider registries) {
		CompoundTag attachments = chunkAttachments(chunk, registries);
		if (image == null) {
			return attachments != null;
		}
		if (attachments == null ? image.attachments != null
				: image.attachments == null || !image.attachments.sameData(attachments)) {
			return true;
		}
		if (image.keepsObjects()) {
			return true;
		}
		for (Long2ObjectMap.Entry<TagBytes> entry : image.blockEntities.long2ObjectEntrySet()) {
			CompoundTag saved = BlockCopies.take(chunk, BlockPos.of(entry.getLongKey()), true);
			if (saved == null || !entry.getValue().sameData(saved)) {
				return true;
			}
		}
		return false;
	}

	/** The level's saved attachments; null if there is none. */
	@Nullable
	public static CompoundTag levelAttachments(ServerLevel level, Predicate<String> keep) {
		return AttachmentHistory.sample(level, level.registryAccess(), keep);
	}

	/** A world saved data's saved form; null if it cannot be written. */
	@Nullable
	public static CompoundTag savedData(String name, SavedData data, HolderLookup.Provider registries) {
		try {
			return data.save(new CompoundTag(), registries);
		}
		catch (RuntimeException exception) {
			LOGGER.warn("World history: saved data {} could not be written and is left out", name, exception);
			return null;
		}
	}
}
