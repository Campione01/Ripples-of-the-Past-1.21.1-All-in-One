package rotp.core.subsystems.history.area;

import java.util.List;

import rotp.core.subsystems.history.apply.Recovery;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.HistoryChunk;
import rotp.core.subsystems.history.journal.SilentWriteListeners;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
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
	}

	void apply() {
		for (ChunkDelta part : delta.cells()) {
			partsTried++;
			cellsTried = 0;
			LevelChunk chunk = chunks.at(part.chunk);
			for (int index = 0; index < part.size(); index++) {
				cellsTried++;
				BlockPos pos = part.pos(index);
				BlockState was = part.before(index);
				BlockJournal.recordSilentWrite(chunk, level, pos, was, null);
				SilentWriteListeners.beforeWrite(level, pos);
				// a place of the same kind keeps its claims
				if (traits.of(was).poi() && !PoiTypes.forState(was).equals(PoiTypes.forState(part.after(index)))) {
					claims.remember(level, pos);
				}
				put(chunk, pos, was, part.after(index));
			}
		}
		for (AreaCopies.Made fill : fills) {
			fillsTried++;
			fill.put();
		}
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
		recovery.throwIfFailed();
	}

	private void giveData(LevelChunk chunk, BlockPos pos) {
		CompoundTag before = delta.dataBefore().get(pos.asLong());
		if (before != null) {
			AreaCopies.putBack(chunk, pos, before);
		}
	}
}
