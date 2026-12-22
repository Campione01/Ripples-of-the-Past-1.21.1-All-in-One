package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import rotp.core.api.history.AreaCounts;
import rotp.core.api.history.AreaRules;
import rotp.core.api.time.TimeImmunities;
import rotp.core.subsystems.history.image.EntityImage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** The two plans made from the record of a write: undoing it, and finishing it after a crash. */
final class RecordPlans {
	private RecordPlans() {}

	/** An older write of the same place, for {@link #undo}. */
	record Older(boolean undone, Long2ObjectMap<ChunkDelta> cells, Long2ObjectMap<CompoundTag> dataBefore) {
		Older(boolean undone, AreaDelta written) {
			this(undone, written.byChunk(), written.dataBefore());
		}
	}

	private record Before(BlockState state, Long2ObjectMap<CompoundTag> data) {}

	// ---- undoing

	/**
	 * Gives back what the write took and takes back only what is still the write's: a cell where somebody has built since
	 * stays as it is, and so does a container with something in it. A container that comes back is empty, for what it held
	 * has gone elsewhere with the write. Creatures the write brought stay.
	 *
	 * @param gameTime when the write was made
	 * @param older    earlier writes that share cells with it, the newest first: where one of them was undone since, the
	 *                 state before this write is no longer the one to go back to, but the one before that older write
	 */
	static AreaChange undo(AreaChunks chunks, AreaDelta written, long gameTime, List<Older> older, AreaRules rules,
			boolean forWrite) {
		ServerLevel level = chunks.level;
		HolderLookup.Provider registries = level.registryAccess();
		Long2ObjectMap<CompoundTag> data = new Long2ObjectOpenHashMap<>();
		AreaPlanner planner = new AreaPlanner(chunks, rules, gameTime, pos -> false, pos -> data.get(pos.asLong()), forWrite);
		StateTraits traits = new StateTraits();
		for (ChunkDelta cells : written.cells()) {
			LevelChunk chunk = chunks.at(cells.chunk);
			for (int index = 0; index < cells.size(); index++) {
				BlockPos pos = cells.pos(index);
				if (level.isOutsideBuildHeight(pos)) {
					continue;
				}
				Before before = before(pos, new Before(cells.before(index), written.dataBefore()), older);
				BlockState goesBack = traits.of(before.state()).atRest();
				BlockState now = chunk.getBlockState(pos);
				if (traits.of(now).atRest() == goesBack || now.isAir() && goesBack.isAir()) {
					continue;
				}
				BlockState put = cells.after(index);
				if (!now.is(put.getBlock()) && !now.canBeReplaced() && !rules.changedByItself(level, pos, put, now)) {
					planner.leave(pos);
					continue;
				}
				CompoundTag saved = forWrite ? before.data().get(pos.asLong()) : null;
				CompoundTag emptied = saved != null ? AreaCopies.emptied(pos, goesBack, saved, registries) : null;
				if (emptied != null) {
					data.put(pos.asLong(), emptied);
				}
				planner.want(chunk, pos, now, goesBack);
			}
		}
		written.beingsBefore().forEach((uuid, image) -> {
			if (!written.beingsAfter().containsKey(uuid) && level.getEntity(uuid) == null
					&& !TimeImmunities.exemptFromRewind(level, uuid, gameTime)
					&& (!forWrite || AreaCopies.canMake(level.getServer(), image))) {
				planner.bring(uuid, image);
			}
		});
		return planner.finish(written.ticksBefore());
	}

	private static Before before(BlockPos pos, Before own, List<Older> older) {
		Before before = own;
		for (Older write : older) {
			ChunkDelta cells = write.cells().get(ChunkPos.asLong(pos));
			int index = cells != null ? cells.indexOf(pos) : -1;
			if (index < 0) {
				continue;
			}
			if (!write.undone() || !cells.after(index).is(before.state().getBlock())) {
				break;
			}
			before = new Before(cells.before(index), write.dataBefore());
		}
		return before;
	}

	// ---- finishing after a crash

	/**
	 * What a crash kept from being saved: the parts of the write that lie in chunks the game read back as they were
	 * before it.
	 *
	 * @param behind whether a chunk was saved last before the write
	 */
	static AreaChange completion(AreaChunks chunks, AreaDelta written, Predicate<ChunkPos> behind) {
		ServerLevel level = chunks.level;
		List<ChunkDelta> cells = new ArrayList<>();
		List<AreaCopies.Made> fills = new ArrayList<>();
		Long2ObjectMap<CompoundTag> dataBefore = new Long2ObjectLinkedOpenHashMap<>();
		Long2ObjectMap<CompoundTag> dataAfter = new Long2ObjectLinkedOpenHashMap<>();
		for (ChunkDelta part : written.cells()) {
			if (!behind.test(part.chunk)) {
				continue;
			}
			LevelChunk chunk = chunks.at(part.chunk);
			ChunkDelta open = new ChunkDelta(part.chunk, part.minBuildHeight);
			for (int index = 0; index < part.size(); index++) {
				BlockPos pos = part.pos(index);
				if (level.isOutsideBuildHeight(pos)) {
					continue;
				}
				BlockState now = chunk.getBlockState(pos);
				BlockState becomes = part.after(index);
				boolean changes = now != becomes && !(now.isAir() && becomes.isAir());
				if (changes) {
					open.add(part.cell(index), now, becomes);
				}
				CompoundTag saved = written.dataAfter().get(pos.asLong());
				if (saved != null) {
					dataAfter.put(pos.asLong(), saved);
					AreaCopies.Made fill = AreaCopies.make(chunk, pos, becomes, saved);
					// the block itself belongs to the write and comes all the same
					if (fill != null) {
						fills.add(fill);
					}
				}
				CompoundTag present = now.hasBlockEntity() && (changes || saved != null) ? AreaCopies.take(chunk, pos) : null;
				if (present != null) {
					dataBefore.put(pos.asLong(), present);
				}
			}
			cells.add(open);
		}
		Long2ObjectMap<ChunkDelta> byChunk = written.byChunk();
		Predicate<BlockPos> settled = pos -> {
			ChunkDelta part = byChunk.get(ChunkPos.asLong(pos));
			return part != null && part.indexOf(pos) >= 0;
		};
		Predicate<BlockPos> open = pos -> behind.test(new ChunkPos(pos)) && settled.test(pos);
		Map<UUID, EntityImage> take = new LinkedHashMap<>();
		written.beingsBefore().forEach((uuid, image) -> {
			Entity present = level.getEntity(uuid);
			EntityImage now = present != null && behind.test(new ChunkPos(image.chunk())) ? AreaCopies.take(present) : null;
			if (now != null) {
				take.put(uuid, now);
			}
		});
		Map<UUID, EntityImage> bring = new LinkedHashMap<>();
		written.beingsAfter().forEach((uuid, image) -> {
			if (behind.test(new ChunkPos(image.chunk())) && (take.containsKey(uuid) || level.getEntity(uuid) == null)) {
				bring.put(uuid, image);
			}
		});
		AreaDelta delta = new AreaDelta(List.copyOf(cells), dataBefore, dataAfter,
				DueTicks.read(level, chunks.all(), open), written.ticksAfter().only(open), take, bring);
		return new AreaChange(chunks, delta, List.copyOf(fills), List.of(), Set.of(), open, settled, AreaCounts.NONE);
	}
}
