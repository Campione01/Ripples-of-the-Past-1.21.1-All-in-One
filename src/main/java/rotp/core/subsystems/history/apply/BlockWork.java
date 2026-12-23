package rotp.core.subsystems.history.apply;

import java.util.List;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.stand.StandProofItems;
import rotp.core.subsystems.history.area.AreaRuntime;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.HistoryChunk;
import rotp.core.subsystems.history.journal.SilentWriteListeners;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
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

	private static final Logger LOGGER = LogUtils.getLogger();

	private BlockWork() {}

	/**
	 * One block as it was before a write, for the inverse.
	 *
	 * @param object the block entity itself, if its data is not enough to bring it back
	 */
	public record Undo(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState previous,
			@Nullable CompoundTag previousBlockEntity, @Nullable BlockEntity object) {}

	/**
	 * One block entity as it was before it was replaced, for the inverse.
	 *
	 * @param previous its data; null to take away what is there now: there was none, or the block's own inverse brings it
	 * @param object   the block entity itself, if its data is not enough to bring it back
	 */
	public record BlockEntityUndo(ServerLevel level, LevelChunk chunk, BlockPos pos, @Nullable CompoundTag previous,
			@Nullable BlockEntity object) {}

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
		return write(level, chunk, pos, target, writer, undo, toClient, true);
	}

	/** @param proofItemsStay whether a block that holds an item proof against Stands is not to be taken away */
	static boolean write(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState target,
			@Nullable BlockJournal.Source writer, @Nullable List<Undo> undo, boolean toClient, boolean proofItemsStay) {
		BlockState old = chunk.getBlockState(pos);
		if (old == target) {
			return false;
		}
		CompoundTag oldBlockEntity = old.hasBlockEntity() ? BlockCopies.take(chunk, pos, !toClient) : null;
		if (!mayWrite(old, target, proofItemsStay ? oldBlockEntity : null, level.registryAccess())) {
			return false;
		}
		if (undo != null) {
			undo.add(new Undo(level, chunk, pos, old, oldBlockEntity, BlockCopies.living(chunk, pos, oldBlockEntity)));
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
	 * Whether the history may put one block in place of another: not where either is exempt or proof against Stands, and
	 * not where the one that stands there holds something that is.
	 *
	 * @param held what stands there holds; null if that does not matter
	 */
	static boolean mayWrite(BlockState now, BlockState target, @Nullable CompoundTag held, HolderLookup.Provider registries) {
		return !now.is(Sampler.EXEMPT_BLOCKS) && !target.is(Sampler.EXEMPT_BLOCKS)
				&& !StandProofItems.isProtected(new ItemStack(now.getBlock().asItem()))
				&& !StandProofItems.isProtected(new ItemStack(target.getBlock().asItem()))
				&& (held == null || StandProofHistory.protectedStacks(held, registries).isEmpty());
	}

	/** Takes block writes back, last first. */
	public static void undo(List<Undo> undo, @Nullable BlockJournal.Source writer) {
		Recovery recovery = new Recovery();
		for (int index = undo.size() - 1; index >= 0; index--) {
			Undo step = undo.get(index);
			recovery.attempt(() -> {
				// what the step itself put in may be such an item, and goes back where it was with the other steps
				write(step.level(), step.chunk(), step.pos(), step.previous(), writer, null, true, false);
				if (step.chunk().getBlockState(step.pos()) != step.previous()) {
					throw new IllegalStateException("History block inverse failed at " + step.pos());
				}
				if (step.previousBlockEntity() != null) {
					putBack(step.level(), step.chunk(), step.pos(), step.previousBlockEntity(), step.object());
				}
			});
		}
		undo.clear();
		recovery.throwIfFailed();
	}

	/**
	 * Replaces the block entity at a position by one read from saved data, as a chunk load creates it. Data that is not
	 * enough for its type goes back in parts, and what does not fit lies beside the block.
	 *
	 * @return false if the block there takes no such block entity
	 */
	public static boolean replaceBlockEntity(LevelChunk chunk, BlockPos pos, CompoundTag saved,
			HolderLookup.Provider registries) {
		BlockState state = chunk.getBlockState(pos);
		if (!state.hasBlockEntity() || state.is(Sampler.EXEMPT_BLOCKS) || !(chunk.getLevel() instanceof ServerLevel level)) {
			return false;
		}
		BlockCopies.Made made = BlockCopies.make(new BlockCopies.Place(pos, state, level, false, false), saved, null,
				BlockCopies.at(chunk, pos));
		if (made == null) {
			return false;
		}
		if (BlockCopies.inParts(saved)) {
			putBack(level, chunk, pos, saved, made.object());
		}
		else {
			put(chunk, pos, made.object());
		}
		Leftovers.lay(level, pos, made.over());
		return true;
	}

	/** Gives a block an object of its own type, one that was in the world before included. */
	public static void put(LevelChunk chunk, BlockPos pos, BlockEntity object) {
		chunk.removeBlockEntity(pos);
		chunk.addAndRegisterBlockEntity(object);
		chunk.setUnsaved(true);
		AreaRuntime.contentsChanged(chunk.getLevel(), pos);
		if (chunk.getBlockEntity(pos) != object || object.isRemoved()) {
			throw new IllegalStateException("History block entity replacement failed at " + pos);
		}
	}

	/**
	 * Exactly as it was, with items proof against Stands.
	 *
	 * @param object the block entity the copy belongs to; null to read a new one from it
	 */
	public static void putBack(ServerLevel level, LevelChunk chunk, BlockPos pos, CompoundTag copy,
			@Nullable BlockEntity object) {
		if (object == null) {
			requireReplacement(chunk, pos, copy, level.registryAccess());
		}
		else {
			if (BlockCopies.at(chunk, pos) != object) {
				put(chunk, pos, object);
			}
			Leftovers.lay(level, pos, BlockCopies.settle(object, copy, level.registryAccess(), false));
		}
		level.getChunkSource().blockChanged(pos);
	}

	public static void requireReplacement(LevelChunk chunk, BlockPos pos, CompoundTag saved,
			HolderLookup.Provider registries) {
		if (!replaceBlockEntity(chunk, pos, saved, registries)) {
			throw new IllegalStateException("History block entity replacement failed at " + pos);
		}
	}

	public static void undoBlockEntities(List<BlockEntityUndo> undo) {
		Recovery recovery = new Recovery();
		for (int index = undo.size() - 1; index >= 0; index--) {
			BlockEntityUndo step = undo.get(index);
			recovery.attempt(() -> {
				if (step.previous() != null) {
					putBack(step.level(), step.chunk(), step.pos(), step.previous(), step.object());
				}
				else {
					step.chunk().removeBlockEntity(step.pos());
					step.level().getChunkSource().blockChanged(step.pos());
				}
			});
		}
		undo.clear();
		recovery.throwIfFailed();
	}

	/**
	 * What a restored block's surroundings need after silent writes: a restored fluid ticks again, each loaded neighbour
	 * hears that the block beside it changed, and so does a comparator that reads it. No chunk is loaded for it. A block that
	 * fails as it hears of it is named once in the log, and the others hear of it all the same.
	 */
	public static void wake(ServerLevel level, List<BlockPos> restored) {
		boolean neighbours = restored.size() <= WAKE_LIMIT;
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
				BlockPos neighbour = pos.relative(direction);
				if (!level.isOutsideBuildHeight(neighbour) && isLoaded(level, neighbour)) {
					tell(level, neighbour, () -> level.neighborChanged(neighbour, state.getBlock(), pos));
				}
			}
			tellComparators(level, pos, state);
		}
	}

	/** Whatever reads the contents of a block hears that they changed. */
	static void tellComparators(ServerLevel level, BlockPos pos, BlockState state) {
		tell(level, pos, () -> {
			if (state.hasAnalogOutputSignal() && isLoadedAround(level, pos)) {
				level.updateNeighbourForOutputSignal(pos, state.getBlock());
			}
		});
	}

	private static void tell(ServerLevel level, BlockPos pos, Runnable step) {
		ForeignCode.run(step, failure -> LogOnce.warn(LOGGER, level.getBlockState(pos).getBlock(),
				"World history: {} at {} in {} failed as it heard of a restored block",
				BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()), pos.toShortString(),
				level.dimension().location(), failure));
	}

	// a comparator can stand behind the next block
	private static boolean isLoadedAround(ServerLevel level, BlockPos pos) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			if (!isLoaded(level, pos.relative(direction, 2))) {
				return false;
			}
		}
		return true;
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

	static boolean isLoaded(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
				SectionPos.blockToSectionCoord(pos.getZ())) != null;
	}
}
