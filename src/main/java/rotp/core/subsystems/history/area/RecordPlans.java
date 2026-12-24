package rotp.core.subsystems.history.area;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaCounts;
import rotp.core.api.history.AreaRules;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.StandProofHistory;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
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
	 * has gone elsewhere with the write; so does anything that was set down. Creatures the write brought or changed stay as
	 * they are, and so do players. What {@link NotUndone} names stays away, unless whoever made the write was handed it and
	 * still has it: then it goes out of their bag and back to where it stood, if the rules do not leave that bag alone.
	 *
	 * @param header      of the write that is undone
	 * @param older       earlier writes that share cells with it, the newest first: where one of them was undone since, the
	 *                    state before this write is no longer the one to go back to, but the one before that older write
	 * @param keepsBlocks see {@link AreaRecords#keepBlocks}
	 * @param without     what an earlier try of the same undo was refused
	 */
	static AreaChange undo(AreaChunks chunks, AreaDelta written, AreaHeader header, List<Older> older, boolean keepsBlocks,
			AreaRules rules, NotTaken without, boolean forWrite) {
		ServerLevel level = chunks.level;
		HolderLookup.Provider registries = level.registryAccess();
		long gameTime = header.entry().gameTime();
		NotUndone notUndone = written.notUndone();
		OwnersBag bag = new OwnersBag(level, rules.leavesOwnersBag() ? null : header.entry().label().owner());
		Long2ObjectMap<CompoundTag> data = new Long2ObjectOpenHashMap<>();
		Rewinder writer = header.writer();
		AreaPlanner planner = new AreaPlanner(chunks, rules, writer, gameTime, pos -> false,
				(pos, noRoom) -> data.get(pos.asLong()), false, without, forWrite);
		StateTraits traits = new StateTraits();
		for (ChunkDelta cells : written.cells()) {
			LevelChunk chunk = chunks.at(cells.chunk);
			for (int index = 0; index < cells.size(); index++) {
				BlockPos pos = cells.pos(index);
				BlockState put = cells.after(index);
				// a second writing found it there already, and whoever has taken it away since has it
				if (level.isOutsideBuildHeight(pos) || cells.before(index) == put) {
					continue;
				}
				Before before = before(pos, new Before(cells.before(index), written.dataBefore()), older);
				BlockState goesBack = traits.of(before.state()).atRest();
				BlockState now = chunk.getBlockState(pos);
				if (traits.of(now).atRest() == goesBack || now.isAir() && goesBack.isAir()) {
					continue;
				}
				if (keepsBlocks && !AreaPlanner.isEmpty(put) || !now.is(put.getBlock()) && !now.canBeReplaced()
						&& !rules.changedByItself(level, pos, put, now)) {
					planner.leave(pos);
					continue;
				}
				// what an older write had put there is not what somebody was handed for this one
				NotUndone.Held held = before.data() == written.dataBefore() ? notUndone.cells().get(pos.asLong()) : null;
				if (held != null && !bag.givesFor(pos, held)) {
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
			// loose things and shots are now where they came from
			if (written.beingsAfter().containsKey(uuid) || level.getEntity(uuid) != null
					|| TimeImmunities.exemptFromRewind(level, uuid, gameTime, writer)
					|| !AreaCopies.isLasting(level, image)) {
				return;
			}
			EntityImage own = header.whole() ? AreaCopies.emptied(level, image) : image;
			EntityImage comes = without.contains(uuid) ? null
					: AreaCopies.returning(level, AreaCopies.without(own, copy -> SingleStacks.takeOut(copy, registries)),
							entity -> false);
			NotUndone.Held held = notUndone.beings().get(uuid);
			if (comes != null && (held == null || bag.givesFor(uuid, held))) {
				planner.bring(uuid, comes);
			}
			else {
				planner.beingsLeft++;
			}
		});
		AreaChange undo = planner.finish(written.ticksBefore());
		return undo.with(bag.price(undo.delta()));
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
	 * before it. Unless the write took the place back as a whole, a block with something in it stays with all it holds:
	 * the write changed none that held anything, so these things are there because the crash has brought them back.
	 *
	 * @param whole   see {@link AreaHeader#whole}
	 * @param behind  whether a chunk was saved last before the write
	 * @param late    whether people have been there since the crash: what they changed stays, no creature that is there is
	 *                exchanged, and none is brought that may be somewhere
	 * @param without what an earlier try of the same completion was refused
	 */
	static AreaChange completion(AreaChunks chunks, AreaDelta written, boolean whole, Predicate<ChunkPos> behind,
			boolean late, NotTaken without) {
		ServerLevel level = chunks.level;
		Staying staying = new Staying(chunks, written, late || !whole, behind, late, without);
		List<ChunkDelta> cells = new ArrayList<>();
		List<AreaCopies.Made> fills = new ArrayList<>();
		Long2ObjectMap<CompoundTag> dataBefore = new Long2ObjectLinkedOpenHashMap<>();
		Long2ObjectMap<CompoundTag> dataAfter = new Long2ObjectLinkedOpenHashMap<>();
		int changed = 0;
		for (ChunkDelta part : written.cells()) {
			if (!behind.test(part.chunk)) {
				continue;
			}
			LevelChunk chunk = chunks.at(part.chunk);
			ChunkDelta open = new ChunkDelta(part.chunk, part.minBuildHeight);
			for (int index = 0; index < part.size(); index++) {
				BlockPos pos = part.pos(index);
				if (level.isOutsideBuildHeight(pos) || staying.contains(pos)) {
					continue;
				}
				BlockState now = chunk.getBlockState(pos);
				BlockState becomes = part.after(index);
				boolean changes = now != becomes && !(now.isAir() && becomes.isAir());
				if (changes) {
					open.add(part.cell(index), now, becomes);
				}
				CompoundTag saved = written.dataAfter().get(pos.asLong());
				CompoundTag present = now.hasBlockEntity() && (changes || saved != null) ? AreaCopies.take(chunk, pos) : null;
				if (saved != null) {
					dataAfter.put(pos.asLong(), saved);
					List<ItemStack> noRoom = new ArrayList<>();
					if (present != null && !now.is(becomes.getBlock())) {
						// the write laid the items proof against Stands down, and the crash has put them back into what goes
						StandProofHistory.turnBack(saved.copy(), present, level.registryAccess(), noRoom);
					}
					AreaCopies.Made fill = AreaCopies.make(chunk, pos, becomes, saved, noRoom);
					// the block itself belongs to the write and comes all the same
					if (fill != null) {
						fills.add(fill);
					}
				}
				if (present != null) {
					dataBefore.put(pos.asLong(), present);
				}
			}
			cells.add(open);
			changed += open.size();
		}
		Predicate<BlockPos> settled = pos -> staying.isOfWrite(pos) && !staying.contains(pos);
		Predicate<BlockPos> open = pos -> behind.test(new ChunkPos(pos)) && settled.test(pos);
		int contentsChanged = 0;
		int contentsLeft = 0;
		for (Long2ObjectMap.Entry<CompoundTag> entry : written.dataAfter().long2ObjectEntrySet()) {
			BlockPos pos = BlockPos.of(entry.getLongKey());
			if (staying.isOfWrite(pos) || !behind.test(new ChunkPos(pos)) || level.isOutsideBuildHeight(pos)) {
				continue;
			}
			// a block that stayed and got something else; it may have come to stand there only after the last save
			LevelChunk chunk = chunks.at(new ChunkPos(pos));
			BlockState state = chunk.getBlockState(pos);
			if (!state.hasBlockEntity()) {
				continue;
			}
			AreaCopies.Made fill = without.contains(pos) || late && AreaContents.isFilled(level, chunk, pos, state) ? null
					: AreaCopies.make(chunk, pos, state, entry.getValue(), List.of());
			if (fill == null) {
				contentsLeft++;
				continue;
			}
			CompoundTag present = AreaCopies.take(chunk, pos);
			if (present != null) {
				dataBefore.put(entry.getLongKey(), present);
			}
			dataAfter.put(entry.getLongKey(), entry.getValue());
			fills.add(fill);
			contentsChanged++;
		}

		Map<UUID, EntityImage> take = new LinkedHashMap<>();
		Map<UUID, EntityImage> bring = new LinkedHashMap<>();
		Predicate<EntityImage> isBehind = image -> image != null && behind.test(new ChunkPos(image.chunk()));
		if (!late) {
			written.beingsBefore().forEach((uuid, image) -> {
				Entity present = written.beingsAfter().containsKey(uuid) || !isBehind.test(image) ? null : level.getEntity(uuid);
				EntityImage body = present != null ? AreaCopies.take(present) : null;
				if (body != null) {
					take.put(uuid, body);
				}
			});
		}
		int beingsLeft = 0;
		for (Map.Entry<UUID, EntityImage> being : written.beingsAfter().entrySet()) {
			UUID uuid = being.getKey();
			boolean isMissing = isBehind.test(being.getValue());
			Entity present = level.getEntity(uuid);
			EntityImage body = null;
			if (present == null) {
				if (!isMissing || late && !NotedBeings.isGone(level.getServer(), uuid)) {
					continue;
				}
			}
			else {
				// if both were saved, the one before the write and the one after it, the game kept whichever it met first
				boolean isOld = isBehind.test(written.beingsBefore().get(uuid)) && (isMissing || !present.isAlive());
				body = isOld && !late ? AreaCopies.take(present) : null;
				if (body == null) {
					continue;
				}
			}
			if (body != null) {
				take.put(uuid, body);
			}
			EntityImage comes = without.contains(uuid) ? null
					: AreaCopies.returning(level, being.getValue(), entity -> take.containsKey(entity.getUUID()));
			if (comes == null) {
				take.remove(uuid);
				beingsLeft++;
				continue;
			}
			bring.put(uuid, comes);
		}
		AreaDelta delta = new AreaDelta(List.copyOf(cells), dataBefore, dataAfter,
				DueTicks.read(level, chunks.all(), open), written.ticksAfter().only(open), take, bring, NotUndone.NOTHING);
		AreaCounts counts = new AreaCounts(changed, 0, contentsChanged, staying.cells.size() + contentsLeft,
				staying.containers + contentsLeft, 0, Map.of(), Map.of(), beingsLeft, 0);
		return new AreaChange(chunks, delta, List.copyOf(fills), open, settled, counts, AreaGifts.Handout.NOTHING, null);
	}

	/**
	 * The cells of an interrupted write that stay as they are now, and with each of them the other part of a block that
	 * would stand there by half then.
	 */
	private static final class Staying {
		private final Long2ObjectMap<ChunkDelta> written;
		private final StateTraits traits = new StateTraits();
		private final LongSet cells = new LongOpenHashSet();
		private int containers;

		/** @param ifFilled whether a block stays because there is something in it */
		private Staying(AreaChunks chunks, AreaDelta delta, boolean ifFilled, Predicate<ChunkPos> behind, boolean late,
				NotTaken without) {
			written = delta.byChunk();
			ServerLevel level = chunks.level;
			ArrayDeque<BlockPos> found = new ArrayDeque<>();
			for (ChunkDelta part : delta.cells()) {
				if (!behind.test(part.chunk)) {
					continue;
				}
				LevelChunk chunk = chunks.at(part.chunk);
				for (int index = 0; index < part.size(); index++) {
					BlockPos pos = part.pos(index);
					if (level.isOutsideBuildHeight(pos)) {
						continue;
					}
					BlockState now = chunk.getBlockState(pos);
					boolean filled = ifFilled && now.hasBlockEntity() && AreaContents.isFilled(level, chunk, pos, now);
					if (filled) {
						containers++;
					}
					if (filled || without.contains(pos)
							|| late && !isSame(now, part.before(index)) && !isSame(now, part.after(index))) {
						found.add(pos);
					}
				}
			}
			BlockPos pos;
			while ((pos = found.poll()) != null) {
				if (!cells.add(pos.asLong())) {
					continue;
				}
				ChunkDelta part = written.get(ChunkPos.asLong(pos));
				BlockState becomes = part.after(part.indexOf(pos));
				for (BlockPos other : new BlockPos[] {Halves.otherPart(pos, becomes), Halves.otherPart(pos, chunks.state(pos))}) {
					if (other != null && isOfWrite(other) && behind.test(new ChunkPos(other))) {
						found.add(other);
					}
				}
			}
		}

		private boolean isSame(BlockState one, BlockState other) {
			return traits.of(one).atRest() == traits.of(other).atRest() || one.isAir() && other.isAir();
		}

		private boolean isOfWrite(BlockPos pos) {
			ChunkDelta part = written.get(ChunkPos.asLong(pos));
			return part != null && part.indexOf(pos) >= 0;
		}

		private boolean contains(BlockPos pos) {
			return cells.contains(pos.asLong());
		}
	}
}
