package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import rotp.core.api.history.BlockCopy;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.copy.OutsideContents;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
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

/**
 * The blocks of one level on their way back to a record, with everything in them.
 *
 * <p>How each block entity comes back is settled before the first write ({@link #prepare}). One that cannot come back in
 * any way is left out with its block and the block's other half, and the rest goes on. Then all blocks are written, then
 * all block entities put in, and only then are contents made equal, so that a block which looks at its neighbour finds
 * it there. What a block no longer takes lies beside it once the whole step stands ({@link #finish}).</p>
 */
public final class BlockReturn {
	private static final Logger LOGGER = LogUtils.getLogger();

	/** What goes back in one chunk. */
	public static final class Share {
		private final LevelChunk chunk;
		@Nullable private final ChunkPage page;
		@Nullable private final ChunkImage image;
		private final List<BlockCopy> copies;
		private final IntOpenHashSet leftOut = new IntOpenHashSet(0);

		private Share(LevelChunk chunk, @Nullable ChunkPage page, @Nullable ChunkImage image, List<BlockCopy> copies) {
			this.chunk = chunk;
			this.page = page;
			this.image = image;
			this.copies = copies;
		}

		public LevelChunk chunk() {
			return chunk;
		}

		@Nullable
		public ChunkPage page() {
			return page;
		}

		/** The block records without those that were left out: the journal keeps these. */
		@Nullable
		public ChunkPage returned() {
			if (page == null || leftOut.isEmpty()) {
				return page;
			}
			ChunkPage returned = new ChunkPage();
			for (Int2ObjectMap.Entry<BlockState> record : page.entries()) {
				if (!leftOut.contains(record.getIntKey())) {
					returned.put(record.getIntKey(), record.getValue());
				}
			}
			return returned;
		}
	}

	/**
	 * @param written whether the block itself changes: undoing that brings back what was in it
	 * @param before  what stood there, and its object if the data is not enough
	 * @param moved   Stand-proof items of what stood there, which stay with this block
	 */
	private record Filling(Share share, BlockPos pos, CompoundTag copy, BlockCopies.Made made, boolean written,
			@Nullable CompoundTag before, @Nullable BlockEntity object, List<ItemStack> moved) {}

	private record Left(Share share, BlockPos pos, BlockState state, @Nullable CompoundTag copy) {}

	private record Laid(BlockPos pos, List<ItemStack> stacks) {}

	private final ServerLevel level;
	private final boolean alone;
	private final boolean proofItemsStay;
	private final int minY;
	private final List<Share> shares = new ArrayList<>();
	private final List<Filling> fillings = new ArrayList<>();
	private final List<Left> left = new ArrayList<>();
	private final List<Laid> laid = new ArrayList<>();

	/**
	 * @param alone while its chunk is being loaded: only the chunk itself is touched, no neighbour is read and no contents
	 *              are asked for; {@link #finish} does the rest at the end of the tick
	 */
	public BlockReturn(ServerLevel level, boolean alone) {
		this(level, alone, true);
	}

	/** @param proofItemsStay whether items proof against Stands stay with whoever has them now; else they go back too */
	BlockReturn(ServerLevel level, boolean alone, boolean proofItemsStay) {
		this.level = level;
		this.alone = alone;
		this.proofItemsStay = proofItemsStay;
		this.minY = level.getMinBuildHeight();
	}

	/** @param page the blocks to write; @param image the block entities to have, also where the block itself stays */
	public Share add(LevelChunk chunk, @Nullable ChunkPage page, @Nullable ChunkImage image) {
		return add(new Share(chunk, page, image, List.of()));
	}

	/** @param page the blocks to write; @param copies the same blocks, for what is in them */
	Share add(LevelChunk chunk, ChunkPage page, List<BlockCopy> copies) {
		return add(new Share(chunk, page, null, copies));
	}

	private Share add(Share share) {
		shares.add(share);
		return share;
	}

	// ---- before the first write

	/** Finds an object for each block entity that differs from its copy. Changes nothing in the world. */
	public void prepare() {
		for (Share share : shares) {
			if (share.image != null) {
				for (Long2ObjectMap.Entry<TagBytes> entry : share.image.blockEntities.long2ObjectEntrySet()) {
					BlockPos pos = BlockPos.of(entry.getLongKey());
					prepare(share, pos, entry.getValue().decode(), share.image.living(pos));
				}
			}
			for (BlockCopy copy : share.copies) {
				if (copy.data() != null) {
					prepare(share, copy.pos(), copy.data().copy(), copy.object());
				}
			}
		}
		// the list grows by the halves
		for (int index = 0; index < left.size(); index++) {
			leaveOtherHalf(left.get(index));
		}
	}

	private void prepare(Share share, BlockPos pos, CompoundTag copy, @Nullable BlockEntity living) {
		HolderLookup.Provider registries = level.registryAccess();
		LevelChunk chunk = share.chunk;
		int packed = ChunkPage.pack(pos, minY);
		BlockState now = chunk.getBlockState(pos);
		if (now.is(Sampler.EXEMPT_BLOCKS)) {
			return;
		}
		BlockState marked = share.page != null && share.page.contains(packed) ? share.page.get(packed) : now;
		CompoundTag before = BlockCopies.take(chunk, pos, alone);
		boolean written = marked != now && BlockWork.mayWrite(now, marked, proofItemsStay ? before : null, registries);
		BlockState state = written ? marked : now;
		BlockEntity present = before != null ? BlockCopies.at(chunk, pos) : null;
		if (proofItemsStay) {
			StandProofHistory.restoreSlots(copy, before != null ? before : new CompoundTag(), registries);
		}
		if (state.is(now.getBlock()) && copy.equals(before) && (living == null || living == present)) {
			return;
		}
		BlockCopies.Made made = BlockCopies.make(new BlockCopies.Place(pos, state, level, alone, proofItemsStay), copy, living,
				present);
		if (made != null) {
			List<ItemStack> moved = proofItemsStay && before != null && made.object() != present
					? StandProofHistory.withoutPlace(before, registries) : List.of();
			fillings.add(new Filling(share, pos, copy, made, written, before,
					BlockCopies.inParts(before) ? present : null, moved));
		}
		else if (marked == now || written) {
			leave(share, pos, marked, copy, null);
		}
		// else what stands there is not for a rewind to take away, and stays with what it holds
	}

	private void leave(Share share, BlockPos pos, BlockState state, @Nullable CompoundTag copy, @Nullable Throwable failure) {
		share.leftOut.add(ChunkPage.pack(pos, minY));
		left.add(new Left(share, pos, state, copy));
		LogOnce.warn(LOGGER, state.getBlock(), "World history: {} at {} in {} cannot be put back and is left out: it stays as it "
				+ "is, or what it held lies there. The rest goes on", BuiltInRegistries.BLOCK.getKey(state.getBlock()),
				pos.toShortString(), level.dimension().location(), failure);
	}

	private void leaveOtherHalf(Left half) {
		BlockPos pos = Halves.other(half.pos(), half.state());
		Share share = pos != null ? shareOf(pos) : null;
		int packed = pos != null ? ChunkPage.pack(pos, minY) : 0;
		if (share == null || share.page == null || !share.page.contains(packed) || share.leftOut.contains(packed)) {
			return;
		}
		leave(share, pos, share.page.get(packed), takeBack(pos), null);
	}

	@Nullable
	private Share shareOf(BlockPos pos) {
		for (Share share : shares) {
			if (share.chunk.getPos().x == SectionPos.blockToSectionCoord(pos.getX())
					&& share.chunk.getPos().z == SectionPos.blockToSectionCoord(pos.getZ())) {
				return share;
			}
		}
		return null;
	}

	/** Gives up the block entity planned for a position. @return its copy */
	@Nullable
	private CompoundTag takeBack(BlockPos pos) {
		for (Filling filling : fillings) {
			if (filling.pos().equals(pos)) {
				fillings.remove(filling);
				return filling.copy();
			}
		}
		return null;
	}

	/** How many block positions were left out so far. */
	public int leftOut() {
		return left.size();
	}

	// ---- the writes

	/**
	 * @param writer   the journal that asks for the writes and does not record them
	 * @param restored gets each position written
	 * @return how many blocks changed
	 */
	public int writeBlocks(@Nullable BlockJournal.Source writer, List<BlockWork.Undo> undo, List<BlockPos> restored) {
		int written = 0;
		for (Share share : shares) {
			if (share.page == null) {
				continue;
			}
			for (Int2ObjectMap.Entry<BlockState> record : share.page.entries()) {
				BlockPos pos = ChunkPage.unpack(record.getIntKey(), share.chunk.getPos(), minY);
				BlockState state = record.getValue();
				if (!share.leftOut.contains(record.getIntKey()) && write(share.chunk, pos, state, writer, undo,
						failure -> leave(share, pos, state, takeBack(pos), failure))) {
					written++;
					restored.add(pos);
				}
			}
		}
		for (Left lost : left) {
			writeInstead(lost, writer, undo, restored);
		}
		return written;
	}

	/** Where a block does not come back: whatever it held exists afterwards, and exists once. */
	private void writeInstead(Left lost, @Nullable BlockJournal.Source writer, List<BlockWork.Undo> undo,
			List<BlockPos> restored) {
		LevelChunk chunk = lost.share().chunk;
		BlockPos pos = lost.pos();
		BlockState now = chunk.getBlockState(pos);
		if (now.is(lost.state().getBlock())) {
			// it stands there and keeps what it holds; if it lost its block entity, what that held is nowhere else
			if (lost.copy() != null && BlockCopies.at(chunk, pos) == null) {
				laid.add(new Laid(pos, BlockCopies.items(lost.copy(), level.registryAccess(), proofItemsStay)));
			}
			return;
		}
		// what came in its place since the record goes, even though the block does not come back
		BlockState empty = lost.state().getFluidState().createLegacyBlock();
		boolean written = write(chunk, pos, empty, writer, undo, failure -> LogOnce.warn(LOGGER, now.getBlock(),
				"World history: {} at {} could not be taken away and stays", BuiltInRegistries.BLOCK.getKey(now.getBlock()),
				pos.toShortString(), failure));
		if (written) {
			restored.add(pos);
		}
		if (written || now == empty) {
			laid.add(new Laid(pos, itemsOf(lost)));
		}
	}

	private boolean write(LevelChunk chunk, BlockPos pos, BlockState state, @Nullable BlockJournal.Source writer,
			List<BlockWork.Undo> undo, Consumer<Throwable> failed) {
		int before = undo.size();
		boolean[] changed = new boolean[1];
		if (!ForeignCode.run(() -> changed[0] = BlockWork.write(level, chunk, pos, state, writer, undo, !alone, proofItemsStay),
				failed)) {
			// half a block is worse than none: a failure of this inverse takes the whole step back
			BlockWork.undo(undo.subList(before, undo.size()), writer);
		}
		return changed[0];
	}

	private List<ItemStack> itemsOf(Left lost) {
		List<ItemStack> items = new ArrayList<>();
		if (Halves.carriesItem(lost.state())) {
			items.add(new ItemStack(lost.state().getBlock().asItem()));
		}
		if (lost.copy() != null) {
			items.addAll(BlockCopies.items(lost.copy(), level.registryAccess(), proofItemsStay));
		}
		return items;
	}

	/** @param counts adds to [0] the block entities put back and to [1] those that could not be */
	public void writeContents(List<BlockWork.BlockEntityUndo> undo, int[] counts) {
		counts[1] += left.size();
		List<Filling> failed = new ArrayList<>();
		for (Filling filling : fillings) {
			LevelChunk chunk = filling.share().chunk;
			BlockEntity object = filling.made().object();
			undo.add(filling.written() ? new BlockWork.BlockEntityUndo(level, chunk, filling.pos(), null, null)
					: new BlockWork.BlockEntityUndo(level, chunk, filling.pos(), filling.before(), filling.object()));
			if (!alone && !filling.written()) {
				SilentWriteListeners.beforeWrite(level, filling.pos());
			}
			if (BlockCopies.at(chunk, filling.pos()) == object
					|| ForeignCode.run(() -> BlockWork.put(chunk, filling.pos(), object), failure -> LogOnce.warn(LOGGER,
							object.getType(), "World history: {} at {} does not take its block entity back; what it held lies there",
							chunk.getBlockState(filling.pos()), filling.pos(), failure))) {
				counts[0]++;
				if (!filling.made().over().isEmpty()) {
					laid.add(new Laid(filling.pos(), filling.made().over()));
				}
			}
			else {
				failed.add(filling);
				counts[1]++;
				laid.add(new Laid(filling.pos(), BlockCopies.items(filling.copy(), level.registryAccess(), proofItemsStay)));
			}
			level.getChunkSource().blockChanged(filling.pos());
		}
		fillings.removeAll(failed);
		if (!alone) {
			settle();
		}
	}

	private void settle() {
		HolderLookup.Provider registries = level.registryAccess();
		for (Filling filling : fillings) {
			List<ItemStack> over = new ArrayList<>();
			if (filling.made().settle()) {
				over.addAll(BlockCopies.settle(filling.made().object(), filling.copy(), registries, proofItemsStay));
			}
			if (!filling.moved().isEmpty()) {
				over.addAll(OutsideContents.add(filling.made().object(), filling.moved()));
			}
			if (!over.isEmpty()) {
				laid.add(new Laid(filling.pos(), over));
			}
		}
	}

	// ---- once the step stands

	/** Whether a return that was made while its chunk loaded still has to be finished. */
	public boolean needsFinish() {
		return !laid.isEmpty() || fillings.stream().anyMatch(filling -> filling.made().settle() || !filling.moved().isEmpty());
	}

	/** Lays what no longer fitted, and tells whatever reads a block's contents. Not to be taken back any more. */
	public void finish() {
		if (alone) {
			fillings.removeIf(filling -> !((HistoryChunk) filling.share().chunk).jojo_ripples$historyLoaded()
					|| BlockCopies.at(filling.share().chunk, filling.pos()) != filling.made().object());
			settle();
		}
		for (Laid here : laid) {
			Leftovers.lay(level, here.pos(), here.stacks());
		}
		laid.clear();
		for (Filling filling : fillings) {
			BlockState state = filling.share().chunk.getBlockState(filling.pos());
			if (state.hasAnalogOutputSignal() && isLoadedAround(filling.pos())) {
				level.updateNeighbourForOutputSignal(filling.pos(), state.getBlock());
			}
		}
		fillings.clear();
	}

	// a comparator can stand behind the next block
	private boolean isLoadedAround(BlockPos pos) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			if (!BlockWork.isLoaded(level, pos.relative(direction, 2))) {
				return false;
			}
		}
		return true;
	}
}
