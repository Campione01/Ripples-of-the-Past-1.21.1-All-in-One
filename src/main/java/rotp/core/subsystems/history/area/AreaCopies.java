package rotp.core.subsystems.history.area;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.apply.BlockWork;
import rotp.core.subsystems.history.apply.EntityWork;
import rotp.core.subsystems.history.apply.PlayerWork;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.StandProofHistory;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Copies of what a block holds, and of creatures, things and players: taken, made into the real thing again, and put in
 * place. Nothing else in this package does any of it, so a better way to copy what another mod made is built in here
 * and nowhere else.
 *
 * <p>A copy is saved data and never a living object: it goes into files and outlives the server. Where none can be
 * taken the answer is null, and what it was asked of stays as it is while the rest goes on.</p>
 */
final class AreaCopies {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** Blocks and creatures whose failure was logged: one line for each kind says enough. */
	private static final Set<Object> REPORTED = ConcurrentHashMap.newKeySet();

	private AreaCopies() {}

	static void reportOnce(Object kind, String what, @Nullable RuntimeException exception) {
		if (REPORTED.add(kind)) {
			LOGGER.warn("Area history: {} {}; this is logged once for its kind", kind, what, exception);
		}
	}

	// ---- what a block holds

	/** Null if the block holds nothing of its own, or if it cannot be copied. */
	@Nullable
	static CompoundTag take(LevelChunk chunk, BlockPos pos) {
		try {
			return chunk.getBlockEntityNbtForSaving(pos, chunk.getLevel().registryAccess());
		}
		catch (RuntimeException exception) {
			reportOnce(chunk.getBlockState(pos).getBlock(), "cannot be copied and stays as it is", exception);
			return null;
		}
	}

	/** {@link #take}, without the things no rewind may bring a second time. */
	@Nullable
	static CompoundTag takeForNote(LevelChunk chunk, BlockPos pos) {
		CompoundTag copy = take(chunk, pos);
		HolderLookup.Provider registries = chunk.getLevel().registryAccess();
		if (copy != null && StandProofHistory.hasProtectedContents(copy, registries)) {
			StandProofHistory.restoreSlots(copy, new CompoundTag(), registries);
		}
		return copy;
	}

	/**
	 * What a block will hold, made and ready; the block itself has to stand there before it is put.
	 *
	 * @param copy what it was made from
	 */
	record Made(LevelChunk chunk, BlockPos pos, BlockEntity block, CompoundTag copy) {
		void put() {
			chunk.removeBlockEntity(pos);
			chunk.addAndRegisterBlockEntity(block);
			if (!isThere()) {
				throw new IllegalStateException("Could not fill the block at " + pos);
			}
		}

		boolean isThere() {
			return chunk.getBlockEntity(pos) == block && !block.isRemoved();
		}
	}

	/** Changes nothing yet. Null if nothing can be made of the copy, or if this block takes nothing of the kind. */
	@Nullable
	static Made make(LevelChunk chunk, BlockPos pos, BlockState state, CompoundTag copy) {
		BlockEntity block = BlockEntity.loadStatic(pos, state, copy, chunk.getLevel().registryAccess());
		if (block == null || !block.getType().isValid(state)) {
			reportOnce(state.getBlock(), "cannot be made again from its copy", null);
			return null;
		}
		return new Made(chunk, pos, block, copy);
	}

	/** Gives a block back what it held. Throws if it does not take it. */
	static void putBack(LevelChunk chunk, BlockPos pos, CompoundTag copy) {
		BlockWork.requireReplacement(chunk, pos, copy, chunk.getLevel().registryAccess());
	}

	/**
	 * A copy without the contents, for a block that comes back while what it held has gone elsewhere: signs and settings
	 * stay. Null if the contents cannot be told from the rest; such a block comes back new.
	 */
	@Nullable
	static CompoundTag emptied(BlockPos pos, BlockState state, CompoundTag copy, HolderLookup.Provider registries) {
		if (!AreaContents.isFilled(copy)) {
			return copy;
		}
		CompoundTag without = copy.copy();
		without.remove(RandomizableContainer.LOOT_TABLE_TAG);
		without.remove(RandomizableContainer.LOOT_TABLE_SEED_TAG);
		BlockEntity block = BlockEntity.loadStatic(pos, state, without, registries);
		if (block == null) {
			return null;
		}
		try {
			Clearable.tryClear(block);
			CompoundTag emptied = block.saveWithFullMetadata(registries);
			return AreaContents.isFilled(emptied) ? null : emptied;
		}
		catch (RuntimeException exception) {
			reportOnce(state.getBlock(), "cannot be emptied and comes back new", exception);
			return null;
		}
	}

	// ---- creatures and things

	/** Null if it cannot be copied. */
	@Nullable
	static EntityImage take(Entity entity) {
		return EntityImages.image(entity);
	}

	/** Whether the copy can still be made into a creature or thing: its mod may be gone, or may refuse it. */
	static boolean canMake(MinecraftServer server, EntityImage copy) {
		try {
			return EntityImages.create(copy, server, -1L, null, null) != null;
		}
		catch (RuntimeException exception) {
			reportOnce(copy.data().decode().getString("id"), "cannot be made from its copy and is left out", exception);
			return false;
		}
	}

	/** Takes out who goes and puts in who comes. Throws if one of them cannot; {@link #undoExchange} then takes it back. */
	static void exchange(HistoryRuntime runtime, EntityWork.Plan plan, long epoch) {
		EntityWork.apply(runtime, plan, epoch);
	}

	static void undoExchange(HistoryRuntime runtime, EntityWork.Plan plan) {
		EntityWork.undo(runtime, plan);
	}

	// ---- players

	/** The player gets a new body with everything the copy says; the old object is no longer theirs. */
	static void putBack(HistoryRuntime runtime, ServerPlayer player, EntityImage copy) {
		PlayerWork.reload(runtime, player, copy, null, null);
	}
}
