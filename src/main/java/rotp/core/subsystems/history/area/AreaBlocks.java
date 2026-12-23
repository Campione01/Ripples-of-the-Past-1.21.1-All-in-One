package rotp.core.subsystems.history.area;

import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.subsystems.history.apply.Recovery;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.HistoryChunk;
import rotp.core.subsystems.history.journal.SilentWriteListeners;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Puts the blocks of a delta with their data, and takes them back. While it runs no block reacts and nothing drops.
 * The same silent writer as in {@link rotp.core.subsystems.history.apply.BlockWork}, without what that one looks up
 * again for every cell: the planner has answered it already, and a large place has hundreds of thousands of cells.
 */
final class AreaBlocks {
	private final ServerLevel level;
	private final AreaChunks chunks;
	private final AreaDelta delta;
	private final AreaClaims claims;
	private final StateTraits traits = new StateTraits();
	private final List<AreaCopies.Made> fills;
	/** What stands there before the write, by packed position, where its data alone would not bring it back exactly. */
	private final Long2ObjectMap<BlockEntity> objectsBefore = new Long2ObjectOpenHashMap<>();
	/** What the blocks do not take of what they should hold, and what stays of those that go, by packed position. */
	private final Long2ObjectMap<List<ItemStack>> leftovers = new Long2ObjectLinkedOpenHashMap<>();
	/** Cells whose block broke with an exception of its own when it was put, filled or taken away. */
	private final LongSet notTaken = new LongOpenHashSet();
	/** How far the write has got; a cell or a block entity counts from the moment it is tried. */
	private int partsTried;
	private int cellsTried;
	private int fillsTried;

	AreaBlocks(AreaChange change, AreaClaims claims) {
		this.chunks = change.chunks();
		this.level = chunks.level;
		this.delta = change.delta();
		this.fills = change.fills();
		this.claims = claims;
		for (Long2ObjectMap.Entry<CompoundTag> held : delta.dataBefore().long2ObjectEntrySet()) {
			BlockPos pos = BlockPos.of(held.getLongKey());
			BlockEntity object = AreaCopies.objectOf(chunks.of(pos), pos, held.getValue());
			if (object != null) {
				objectsBefore.put(held.getLongKey(), object);
			}
		}
	}

	/** Throws if a block breaks, but only once all were tried: {@link #notTaken} names all of them then. */
	void apply() {
		for (ChunkDelta part : delta.cells()) {
			partsTried++;
			cellsTried = 0;
			LevelChunk chunk = chunks.at(part.chunk);
			for (int index = 0; index < part.size(); index++) {
				cellsTried++;
				BlockPos pos = part.pos(index);
				BlockState was = part.before(index);
				BlockState becomes = part.after(index);
				BlockJournal.recordSilentWrite(chunk, level, pos, was, null);
				SilentWriteListeners.beforeWrite(level, pos);
				// a place of the same kind keeps its claims
				if (traits.of(was).poi() && !PoiTypes.forState(was).equals(PoiTypes.forState(becomes))) {
					claims.remember(level, pos);
				}
				try {
					put(chunk, pos, was, becomes);
				}
				catch (RuntimeException exception) {
					// only a block that holds something runs code of its own here
					if (!was.hasBlockEntity() && !becomes.hasBlockEntity()) {
						throw exception;
					}
					refused(pos, becomes.hasBlockEntity() ? becomes : was, exception);
				}
			}
		}
		Long2ObjectMap<ChunkDelta> changed = delta.byChunk();
		for (AreaCopies.Made fill : fills) {
			fillsTried++;
			if (notTaken.contains(fill.pos().asLong())) {
				continue;
			}
			ChunkDelta part = changed.get(fill.chunk().getPos().toLong());
			if (part == null || part.indexOf(fill.pos()) < 0) {
				SilentWriteListeners.beforeWrite(level, fill.pos());
			}
			try {
				fill.put();
			}
			catch (RuntimeException exception) {
				refused(fill.pos(), fill.block().getBlockState(), exception);
			}
		}
		// only now, for a block may look at its neighbour
		for (AreaCopies.Made fill : fills) {
			if (notTaken.contains(fill.pos().asLong())) {
				continue;
			}
			try {
				List<ItemStack> over = fill.settle();
				if (!over.isEmpty()) {
					leftovers.put(fill.pos().asLong(), over);
				}
			}
			catch (RuntimeException exception) {
				refused(fill.pos(), fill.block().getBlockState(), exception);
			}
		}
		if (!notTaken.isEmpty()) {
			throw new IllegalStateException(notTaken.size() + " blocks broke when they were put or taken away");
		}
		letGo(changed);
	}

	/** Items proof against Stands come out of a block that goes, unless what comes was made with them in mind. */
	private void letGo(Long2ObjectMap<ChunkDelta> changed) {
		LongSet filled = new LongOpenHashSet();
		fills.forEach(fill -> filled.add(fill.pos().asLong()));
		for (Long2ObjectMap.Entry<CompoundTag> held : delta.dataBefore().long2ObjectEntrySet()) {
			BlockPos pos = BlockPos.of(held.getLongKey());
			ChunkDelta part = changed.get(ChunkPos.asLong(pos));
			int index = part != null ? part.indexOf(pos) : -1;
			if (index < 0 || filled.contains(held.getLongKey()) || part.before(index).is(part.after(index).getBlock())) {
				continue;
			}
			List<ItemStack> proof = StandProofHistory.looseStacks(held.getValue(), level.registryAccess());
			if (!proof.isEmpty()) {
				leftovers.put(held.getLongKey(), proof);
			}
		}
	}

	private void refused(BlockPos pos, BlockState state, RuntimeException why) {
		notTaken.add(pos.asLong());
		AreaCopies.reportOnce(state.getBlock(), "broke when it was put or taken away, and what stands there is left", why);
	}

	/** By packed position; empty unless {@link #apply} failed for them. */
	LongSet notTaken() {
		return notTaken;
	}

	private void put(LevelChunk chunk, BlockPos pos, BlockState now, BlockState becomes) {
		if (((HistoryChunk) chunk).jojo_ripples$setBlockStateSilently(pos, becomes) != now
				|| chunk.getBlockState(pos) != becomes) {
			throw new IllegalStateException("Could not put " + becomes + " at " + pos + ", where " + now + " was expected");
		}
		if (traits.of(now).poi() || traits.of(becomes).poi()) {
			level.onBlockStateChange(pos, now, becomes);
		}
		level.getPathTypeCache().invalidate(pos);
	}

	/** Back from wherever the write stopped, the last cell first. */
	void undo() {
		Recovery recovery = new Recovery();
		for (int number = partsTried - 1; number >= 0; number--) {
			ChunkDelta part = delta.cells().get(number);
			LevelChunk chunk = chunks.at(part.chunk);
			for (int index = (number == partsTried - 1 ? cellsTried : part.size()) - 1; index >= 0; index--) {
				BlockPos pos = part.pos(index);
				BlockState was = part.before(index);
				BlockState now = chunk.getBlockState(pos);
				if (now != was) {
					recovery.attempt(() -> {
						put(chunk, pos, now, was);
						giveData(chunk, pos);
					});
				}
				else if (was.hasBlockEntity() && chunk.getBlockEntity(pos) == null) {
					// it broke halfway through being taken away
					recovery.attempt(() -> giveData(chunk, pos));
				}
			}
		}
		for (int number = fillsTried - 1; number >= 0; number--) {
			AreaCopies.Made fill = fills.get(number);
			// where the block itself did not change, this is still in it, or nothing if it could not be put
			if (fill.isThere() || fill.chunk().getBlockEntity(fill.pos()) == null) {
				recovery.attempt(() -> giveData(fill.chunk(), fill.pos()));
			}
		}
		partsTried = 0;
		fillsTried = 0;
		leftovers.clear();
		recovery.throwIfFailed();
	}

	private void giveData(LevelChunk chunk, BlockPos pos) {
		CompoundTag before = delta.dataBefore().get(pos.asLong());
		if (before != null) {
			AreaCopies.putBack(chunk, pos, before, objectsBefore.get(pos.asLong()));
		}
	}

	/** Once the write stands and is not taken back any more: what a block does not take lies beside it. */
	void layLeftovers() {
		for (Long2ObjectMap.Entry<List<ItemStack>> over : leftovers.long2ObjectEntrySet()) {
			Leftovers.lay(level, BlockPos.of(over.getLongKey()), over.getValue());
		}
		leftovers.clear();
	}
}
