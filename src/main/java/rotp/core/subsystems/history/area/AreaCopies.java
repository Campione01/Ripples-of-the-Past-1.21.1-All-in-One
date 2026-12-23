package rotp.core.subsystems.history.area;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.apply.BlockWork;
import rotp.core.subsystems.history.apply.EntityWork;
import rotp.core.subsystems.history.apply.PlayerWork;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.item.ItemStack;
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

	private AreaCopies() {}

	/** @param kind the kind of block or creature: one line for each says enough */
	static void reportOnce(Object kind, String what, @Nullable RuntimeException exception) {
		LogOnce.warn(LOGGER, List.of(kind, what), "Area history: {} {}; this is logged once for its kind", kind, what,
				exception);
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

	/** {@link #take}, without the stacks there is only one of: a note may be written back any number of times. */
	@Nullable
	static CompoundTag takeForNote(LevelChunk chunk, BlockPos pos) {
		CompoundTag copy = take(chunk, pos);
		if (copy != null) {
			SingleStacks.takeOut(copy);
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

	/** {@link #take(Entity)}, without the stacks there is only one of. */
	@Nullable
	static EntityImage takeForNote(Entity entity) {
		CompoundTag copy = EntityImages.save(entity);
		if (copy == null) {
			return null;
		}
		SingleStacks.takeOut(copy);
		return EntityImages.image(entity, copy);
	}

	/**
	 * The copy as somebody who is gone can come back now: without a Stand that a disc or a player has by now. Null if
	 * nothing can be made of it any more, or if something else hangs where it hung; the game would let one of the two
	 * fall.
	 */
	@Nullable
	static EntityImage returning(ServerLevel level, EntityImage copy) {
		try {
			CompoundTag saved = copy.data().decode();
			EntityImage comes = StandUniqueness.takeOutStandsHeldElsewhere(level.getServer(), saved)
					? new EntityImage(TagBytes.of(saved), copy.dimension(), copy.vehicle(), copy.chunk()) : copy;
			Entity made = EntityImages.create(comes, level.getServer(), -1L, null, null);
			return made != null && !(made instanceof HangingEntity && isHungOver(level, made)) ? comes : null;
		}
		catch (RuntimeException exception) {
			reportOnce(kindOf(copy), "cannot be made from its copy and is left out", exception);
			return null;
		}
	}

	private static boolean isHungOver(ServerLevel level, Entity hanging) {
		return !level.getEntities(hanging, hanging.getBoundingBox(), other -> other instanceof HangingEntity).isEmpty();
	}

	private static String kindOf(EntityImage copy) {
		return copy.data().decode().getString("id");
	}

	/** Who comes keeps of the copy also what a rewind leaves as it is now: nobody else has it any more. */
	static EntityWork.Creation creation(UUID uuid, EntityImage copy) {
		return new EntityWork.Creation(uuid, copy, AttachmentHistory.keptEntityData(copy.data().decode()));
	}

	/**
	 * Takes out who goes and puts in who comes. Throws if somebody cannot, and names in the plan all who were not taken;
	 * {@link #undoExchange} then takes it back.
	 */
	static void exchange(HistoryRuntime runtime, EntityWork.Plan plan, long epoch) {
		plan.stopsAtFirst = false;
		try {
			EntityWork.apply(runtime, plan, epoch);
		}
		finally {
			for (EntityWork.Creation creation : plan.creations) {
				reportRefusal(creation, plan.notTaken.get(creation.uuid()),
						"was not taken by the game or by another mod and is left out");
				reportRefusal(creation, plan.notSeated.get(creation.uuid()),
						"was not let back on what it rode and stays beside it");
			}
		}
	}

	private static void reportRefusal(EntityWork.Creation creation, @Nullable RuntimeException why, String what) {
		if (why != null) {
			reportOnce(kindOf(creation.image()), what, why);
		}
	}

	static void undoExchange(HistoryRuntime runtime, EntityWork.Plan plan) {
		EntityWork.undo(runtime, plan);
	}

	// ---- players

	/**
	 * The player gets a new body with everything the copy says; the old object is no longer theirs.
	 *
	 * @param over gets what they have no room for
	 */
	static void putBack(HistoryRuntime runtime, ServerPlayer player, EntityImage copy, List<ItemStack> over) {
		PlayerWork.reload(runtime, player, copy, null, null, over);
	}
}
