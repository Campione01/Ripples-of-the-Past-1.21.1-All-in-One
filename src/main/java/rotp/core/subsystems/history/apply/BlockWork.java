package rotp.core.subsystems.history.apply;

import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.api.stand.StandProofItems;
import rotp.core.subsystems.history.area.AreaRuntime;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.journal.HistoryChunk;
import rotp.core.subsystems.history.journal.SilentWriteListeners;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;

/**
 * Puts blocks and block entities back without the blocks' own reactions: nothing drops, nothing reacts while the
 * write runs. The reactions that have to follow are asked for afterwards, in {@link #wake}.
 */
public final class BlockWork {
	/** Above this many restored blocks only fluids are woken: a neighbour update each would cost more than it gives. */
	public static final int WAKE_LIMIT = 32_768;

	private BlockWork() {}

	/** One block as it was before a write, for the inverse. */
	public record Undo(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState previous,
			@Nullable CompoundTag previousBlockEntity) {}

	/** One block entity as it was before it was replaced (null: there was none), for the inverse. */
	public record BlockEntityUndo(ServerLevel level, LevelChunk chunk, BlockPos pos, @Nullable CompoundTag previous) {}

	/**
	 * Writes one block.
	 *
	 * @param writer   the journal that asks for the write and does not record it; every other journal does
	 * @param undo     gets the block as it was, if given
	 * @param toClient whether the level's clients and path finders are told; not while the chunk is loading
	 * @return whether the block changed
	 */
	public static boolean write(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState target,
			@Nullable BlockJournal.Source writer, @Nullable List<Undo> undo, boolean toClient) {
		BlockState old = chunk.getBlockState(pos);
		if (old == target || old.is(Sampler.EXEMPT_BLOCKS) || target.is(Sampler.EXEMPT_BLOCKS)
				|| StandProofItems.isProtected(new ItemStack(old.getBlock().asItem()))
				|| StandProofItems.isProtected(new ItemStack(target.getBlock().asItem()))) {
			return false;
		}
		CompoundTag oldBlockEntity = old.hasBlockEntity()
				? chunk.getBlockEntityNbtForSaving(pos, level.registryAccess()) : null;
		if (oldBlockEntity != null && !StandProofHistory.protectedStacks(oldBlockEntity, level.registryAccess()).isEmpty()) {
			return false;
		}
		if (undo != null) {
			undo.add(new Undo(level, chunk, pos, old, oldBlockEntity));
		}
		BlockJournal.recordSilentWrite(chunk, level, pos, old, writer);
		if (toClient) {
			SilentWriteListeners.beforeWrite(level, pos);
		}
		if (((HistoryChunk) chunk).jojo_ripples$setBlockStateSilently(pos, target) == null
				|| chunk.getBlockState(pos) != target) {
			if (undo != null || !toClient) {
				throw new IllegalStateException("History block write failed at " + pos);
			}
			return false;
		}
		level.onBlockStateChange(pos, old, target);
		if (toClient) {
			level.getChunkSource().blockChanged(pos);
			level.getPathTypeCache().invalidate(pos);
		}
		return true;
	}

	/**
	 * Writes every record of a page into its chunk.
	 *
	 * @param restored gets each position written, if given
	 * @return how many blocks changed
	 */
	public static int restore(ServerLevel level, LevelChunk chunk, ChunkPage page, @Nullable BlockJournal.Source writer,
			@Nullable List<Undo> undo, @Nullable List<BlockPos> restored, boolean toClient) {
		int minY = level.getMinBuildHeight();
		int written = 0;
		for (Int2ObjectMap.Entry<BlockState> record : page.entries()) {
			BlockPos pos = ChunkPage.unpack(record.getIntKey(), chunk.getPos(), minY);
			if (write(level, chunk, pos, record.getValue(), writer, undo, toClient)) {
				written++;
				if (restored != null) {
					restored.add(pos);
				}
			}
		}
		return written;
	}

	/** Takes block writes back, last first. */
	public static void undo(List<Undo> undo, @Nullable BlockJournal.Source writer) {
		Recovery recovery = new Recovery();
		for (int index = undo.size() - 1; index >= 0; index--) {
			Undo step = undo.get(index);
			recovery.attempt(() -> {
				write(step.level(), step.chunk(), step.pos(), step.previous(), writer, null, true);
				if (step.chunk().getBlockState(step.pos()) != step.previous()) {
					throw new IllegalStateException("History block inverse failed at " + step.pos());
				}
				if (step.previousBlockEntity() != null) {
					requireReplacement(step.chunk(), step.pos(), step.previousBlockEntity(), step.level().registryAccess());
					step.level().getChunkSource().blockChanged(step.pos());
				}
			});
		}
		undo.clear();
		recovery.throwIfFailed();
	}

	/**
	 * Replaces the block entity at a position by one read from saved data, as a chunk load creates it.
	 *
	 * @return false if the block there takes no such block entity, or the data cannot be read
	 */
	public static boolean replaceBlockEntity(LevelChunk chunk, BlockPos pos, CompoundTag saved,
			HolderLookup.Provider registries) {
		return replaceBlockEntity(chunk, pos, saved, registries, null);
	}

	private static boolean replaceBlockEntity(LevelChunk chunk, BlockPos pos, CompoundTag saved,
			HolderLookup.Provider registries, @Nullable Runnable beforeWrite) {
		BlockState state = chunk.getBlockState(pos);
		if (!state.hasBlockEntity() || state.is(Sampler.EXEMPT_BLOCKS)) {
			return false;
		}
		BlockEntity fresh = BlockEntity.loadStatic(pos, state, saved, registries);
		if (fresh == null || !fresh.getType().isValid(state)) {
			return false;
		}
		if (beforeWrite != null) {
			beforeWrite.run();
		}
		chunk.removeBlockEntity(pos);
		chunk.addAndRegisterBlockEntity(fresh);
		chunk.setUnsaved(true);
		AreaRuntime.contentsChanged(chunk.getLevel(), pos);
		return chunk.getBlockEntity(pos) == fresh && !fresh.isRemoved();
	}

	public static void requireReplacement(LevelChunk chunk, BlockPos pos, CompoundTag saved,
			HolderLookup.Provider registries) {
		if (!replaceBlockEntity(chunk, pos, saved, registries)) {
			throw new IllegalStateException("History block entity replacement failed at " + pos);
		}
	}

	/**
	 * Puts back every block entity of a loaded chunk whose saved data differs from the image.
	 *
	 * @param counts  adds to [0] the block entities replaced and to [1] those whose marked data could not be used
	 * @param loading whether the chunk is still being loaded: nobody outside may look at it then
	 */
	public static void restoreBlockEntities(ServerLevel level, LevelChunk chunk, ChunkImage image,
			List<BlockEntityUndo> undo, int[] counts, boolean loading) {
		HolderLookup.Provider registries = level.registryAccess();
		for (Long2ObjectMap.Entry<TagBytes> entry : image.blockEntities.long2ObjectEntrySet()) {
			BlockPos pos = BlockPos.of(entry.getLongKey());
			CompoundTag marked = entry.getValue().decode();
			CompoundTag now = chunk.getBlockEntityNbtForSaving(pos, registries);
			StandProofHistory.restoreSlots(marked, now != null ? now : new CompoundTag(), registries);
			if (marked.equals(now)) {
				continue;
			}
			if (!replaceBlockEntity(chunk, pos, marked, registries, () -> {
				undo.add(new BlockEntityUndo(level, chunk, pos, now));
				if (!loading) {
					SilentWriteListeners.beforeWrite(level, pos);
				}
			})) {
				counts[1]++;
				throw new IllegalStateException("History block entity replacement failed at " + pos);
			}
			level.getChunkSource().blockChanged(pos);
			counts[0]++;
		}
	}

	public static void undoBlockEntities(List<BlockEntityUndo> undo) {
		Recovery recovery = new Recovery();
		for (int index = undo.size() - 1; index >= 0; index--) {
			BlockEntityUndo step = undo.get(index);
			recovery.attempt(() -> {
				if (step.previous() != null) {
					requireReplacement(step.chunk(), step.pos(), step.previous(), step.level().registryAccess());
				}
				else {
					step.chunk().removeBlockEntity(step.pos());
				}
				step.level().getChunkSource().blockChanged(step.pos());
			});
		}
		undo.clear();
		recovery.throwIfFailed();
	}

	/**
	 * What a restored block's surroundings need after silent writes: a restored fluid ticks again, and each loaded
	 * neighbour hears that the block beside it changed. No chunk is loaded for it.
	 */
	public static void wake(ServerLevel level, List<BlockPos> restored) {
		boolean neighbours = restored.size() <= WAKE_LIMIT;
		BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
		for (BlockPos pos : restored) {
			if (!isLoaded(level, pos)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			FluidState fluid = state.getFluidState();
			if (!fluid.isEmpty()) {
				level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
			}
			if (!neighbours) {
				continue;
			}
			for (Direction direction : Direction.values()) {
				neighbour.setWithOffset(pos, direction);
				if (!level.isOutsideBuildHeight(neighbour) && isLoaded(level, neighbour)) {
					// the updater may queue the position it is given
					level.neighborChanged(neighbour.immutable(), state.getBlock(), pos);
				}
			}
		}
	}

	/** In a chunk that is being loaded: only what stays inside the chunk. */
	public static void wakeInChunk(ServerLevel level, List<BlockPos> restored, LevelChunk chunk) {
		for (BlockPos pos : restored) {
			FluidState fluid = chunk.getFluidState(pos);
			if (!fluid.isEmpty()) {
				level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
			}
		}
	}

	private static boolean isLoaded(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
				SectionPos.blockToSectionCoord(pos.getZ())) != null;
	}
}
