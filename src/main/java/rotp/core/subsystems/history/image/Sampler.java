package rotp.core.subsystems.history.image;

import java.util.function.Predicate;
import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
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

	public static ChunkImage chunk(LevelChunk chunk, HolderLookup.Provider registries) {
		ChunkImage image = new ChunkImage();
		for (BlockPos pos : chunk.getBlockEntitiesPos()) {
			if (chunk.getBlockState(pos).is(EXEMPT_BLOCKS)) {
				continue;
			}
			CompoundTag saved = chunk.getBlockEntityNbtForSaving(pos, registries);
			if (saved != null) {
				image.blockEntities.put(pos.asLong(), TagBytes.of(saved));
			}
		}
		CompoundTag attachments = chunkAttachments(chunk, registries);
		if (attachments != null) {
			image.attachments = TagBytes.of(attachments);
		}
		return image;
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

	/** Whether the chunk's block entities or attachments differ from its image (null: it had none). */
	public static boolean differs(LevelChunk chunk, @Nullable ChunkImage image, HolderLookup.Provider registries) {
		CompoundTag attachments = chunkAttachments(chunk, registries);
		if (image == null) {
			return attachments != null;
		}
		if (attachments == null ? image.attachments != null
				: image.attachments == null || !image.attachments.sameData(attachments)) {
			return true;
		}
		for (Long2ObjectMap.Entry<TagBytes> entry : image.blockEntities.long2ObjectEntrySet()) {
			CompoundTag saved = chunk.getBlockEntityNbtForSaving(BlockPos.of(entry.getLongKey()), registries);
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
