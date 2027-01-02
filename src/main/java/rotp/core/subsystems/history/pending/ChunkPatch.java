package rotp.core.subsystems.history.pending;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.subsystems.history.apply.AttachmentRestore;
import rotp.core.subsystems.history.apply.BlockReturn;
import rotp.core.subsystems.history.apply.BlockWork;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * What a committed whole-world rewind still owes a chunk that was not loaded: the blocks, block entities and
 * attachments it had at the mark. Saved with the world and applied when the chunk next loads.
 */
public final class ChunkPatch {
	public final long sequence;
	/** The session that rewound; while it is open it must not take the patch for a change. */
	@Nullable public final UUID session;
	private final int minY;
	private int[] positions;
	private BlockState[] states;
	private final List<CompoundTag> blockEntities;
	/** Whether {@link #attachments} is what the chunk shall have (null: none), or attachments are left alone. */
	private boolean attachmentsKnown;
	@Nullable private CompoundTag attachments;

	private ChunkPatch(long sequence, @Nullable UUID session, int minY, int[] positions, BlockState[] states,
			List<CompoundTag> blockEntities, boolean attachmentsKnown, @Nullable CompoundTag attachments) {
		this.sequence = sequence;
		this.session = session;
		this.minY = minY;
		this.positions = positions;
		this.states = states;
		this.blockEntities = blockEntities;
		this.attachmentsKnown = attachmentsKnown;
		this.attachments = attachments;
	}

	public static ChunkPatch of(long sequence, UUID session, int minY, @Nullable ChunkPage page, @Nullable ChunkImage image) {
		int count = page != null ? page.size() : 0;
		int[] positions = new int[count];
		BlockState[] states = new BlockState[count];
		if (page != null) {
			int index = 0;
			for (Int2ObjectMap.Entry<BlockState> record : page.entries()) {
				positions[index] = record.getIntKey();
				states[index++] = record.getValue();
			}
		}
		List<CompoundTag> blockEntities = new ArrayList<>();
		CompoundTag attachments = null;
		if (image != null) {
			for (Long2ObjectMap.Entry<TagBytes> entry : image.blockEntities.long2ObjectEntrySet()) {
				blockEntities.add(entry.getValue().decode());
			}
			attachments = image.attachments != null ? image.attachments.decode() : null;
		}
		return new ChunkPatch(sequence, session, minY, positions, states, blockEntities, true, attachments);
	}

	/**
	 * Takes over what an older patch of the same chunk, not yet applied, holds and this one does not. This one goes
	 * back at least as far, so where both speak this one is right.
	 */
	public void fillFrom(ChunkPatch older) {
		if (older.positions.length > 0) {
			IntOpenHashSet own = new IntOpenHashSet(positions);
			List<Integer> extra = new ArrayList<>();
			for (int index = 0; index < older.positions.length; index++) {
				if (!own.contains(older.positions[index])) {
					extra.add(index);
				}
			}
			if (!extra.isEmpty()) {
				int[] mergedPositions = Arrays.copyOf(positions, positions.length + extra.size());
				BlockState[] mergedStates = Arrays.copyOf(states, states.length + extra.size());
				int at = positions.length;
				for (int index : extra) {
					mergedPositions[at] = older.positions[index];
					mergedStates[at++] = older.states[index];
				}
				positions = mergedPositions;
				states = mergedStates;
			}
		}
		if (!older.blockEntities.isEmpty()) {
			LongOpenHashSet own = new LongOpenHashSet();
			for (CompoundTag blockEntity : blockEntities) {
				own.add(BlockEntity.getPosFromTag(blockEntity).asLong());
			}
			for (CompoundTag blockEntity : older.blockEntities) {
				if (!own.contains(BlockEntity.getPosFromTag(blockEntity).asLong())) {
					blockEntities.add(blockEntity);
				}
			}
		}
		if (!attachmentsKnown && older.attachmentsKnown) {
			attachmentsKnown = true;
			attachments = older.attachments;
		}
	}

	public boolean isEmpty() {
		return positions.length == 0 && blockEntities.isEmpty() && !attachmentsKnown;
	}

	/** The part of this queue still owed after a later mark supersedes it. */
	public ChunkPatch keeping(ChunkPos chunk, Predicate<BlockPos> keep) {
		ChunkPage page = new ChunkPage();
		for (int index = 0; index < positions.length; index++) {
			if (keep.test(ChunkPage.unpack(positions[index], chunk, minY))) {
				page.put(positions[index], states[index]);
			}
		}
		ChunkPatch part = of(sequence, session, minY, page, null);
		part.attachmentsKnown = false;
		for (CompoundTag data : blockEntities) {
			if (keep.test(BlockEntity.getPosFromTag(data))) part.blockEntities.add(data);
		}
		return part;
	}

	/** A mark made while the chunk was cold may know only the changes already queued for it. */
	public void fromDisk(@Nullable ChunkPatch prior) {
		attachmentsKnown = false;
		if (prior != null) fillFrom(prior);
	}

	/** Project the earlier queue onto a first sample, without writing the chunk twice. */
	public void atMark(LevelChunk chunk, ChunkImage image, ChunkPage page, Runnable recorded) {
		for (int index = 0; index < positions.length; index++) {
			BlockPos pos = ChunkPage.unpack(positions[index], chunk.getPos(), minY);
			if (page.recordIfAbsent(ChunkPage.pack(pos, chunk.getMinBuildHeight()), states[index])) recorded.run();
			image.remove(pos);
		}
		for (CompoundTag data : blockEntities) {
			BlockPos pos = BlockEntity.getPosFromTag(data);
			image.remove(pos);
			image.blockEntities.put(pos.asLong(), TagBytes.of(data));
		}
		if (attachmentsKnown) image.attachments = attachments == null ? null : TagBytes.of(attachments);
	}

	/** Only the contents change. The same queued write still owns the chunk's replay stamp. */
	public ChunkPatch mapContents(BlockPos pos, java.util.function.UnaryOperator<CompoundTag> update) {
		for (int index = 0; index < blockEntities.size(); index++) {
			CompoundTag old = blockEntities.get(index);
			if (!pos.equals(BlockEntity.getPosFromTag(old))) continue;
			CompoundTag next = update.apply(old);
			if (old == next) break;
			List<CompoundTag> changed = new ArrayList<>(blockEntities);
			changed.set(index, next);
			return new ChunkPatch(sequence, session, minY, positions, states, changed, attachmentsKnown, attachments);
		}
		return this;
	}

	public void forEachBlockEntity(Consumer<CompoundTag> accept) {
		blockEntities.forEach(accept);
	}

	public int blocks() {
		return positions.length;
	}

	/**
	 * Writes the patch into its chunk while the chunk loads: only the chunk itself is touched, no neighbour is read.
	 *
	 * @param writer the journal of the session that rewound, if it is still open
	 * @param later  takes what has to wait for the end of the tick: contents only the block's own handlers can take
	 */
	public void apply(ServerLevel level, LevelChunk chunk, @Nullable BlockJournal.Source writer, Consumer<Runnable> later) {
		HolderLookup.Provider registries = level.registryAccess();
		List<BlockPos> restored = new ArrayList<>();
		List<BlockWork.Undo> blocks = new ArrayList<>();
		List<BlockWork.BlockEntityUndo> machines = new ArrayList<>();
		CompoundTag before = attachmentsKnown ? Sampler.chunkAttachments(chunk, registries) : null;
		ChunkPage page = new ChunkPage();
		for (int index = 0; index < positions.length; index++) {
			BlockPos pos = ChunkPage.unpack(positions[index], chunk.getPos(), minY);
			if (!level.isOutsideBuildHeight(pos)) {
				page.put(ChunkPage.pack(pos, level.getMinBuildHeight()), states[index]);
			}
		}
		ChunkImage image = new ChunkImage();
		for (CompoundTag saved : blockEntities) {
			image.blockEntities.put(BlockEntity.getPosFromTag(saved).asLong(), TagBytes.of(saved));
		}
		BlockReturn returning = new BlockReturn(level, true);
		returning.add(chunk, page, image);
		returning.prepare();
		var outcome = AtomicRollbackJournal.apply(List.of(
				AtomicRollbackJournal.entry("patch.blocks", () -> returning.writeBlocks(writer, blocks, restored),
						() -> BlockWork.undo(blocks, writer)),
				AtomicRollbackJournal.entry("patch.machines", () -> returning.writeContents(machines, new int[2]),
						() -> BlockWork.undoBlockEntities(machines)),
				AtomicRollbackJournal.entry("patch.attachments", () -> {
					if (attachmentsKnown) AttachmentRestore.restore(chunk, before, attachments,
							saved -> chunk.readAttachmentsFromNBT(registries, saved), Sampler::isOwnStamp);
				}, () -> {
					if (attachmentsKnown) AttachmentRestore.restore(chunk, attachments, before,
							saved -> chunk.readAttachmentsFromNBT(registries, saved), Sampler::isOwnStamp);
				})));
		if (!outcome.applied()) {
			var failure = new IllegalStateException("History patch " + sequence + " " + outcome.status(), outcome.failure());
			outcome.inverseFailures().forEach(error -> failure.addSuppressed(error.failure()));
			throw failure;
		}
		BlockWork.wakeInChunk(level, restored, chunk);
		chunk.setUnsaved(true);
		if (returning.needsFinish()) {
			later.accept(returning::finish);
		}
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putLong("seq", sequence);
		if (session != null) {
			tag.putUUID("session", session);
		}
		tag.putInt("minY", minY);
		Object2IntOpenHashMap<BlockState> indices = new Object2IntOpenHashMap<>();
		indices.defaultReturnValue(-1);
		ListTag palette = new ListTag();
		int[] index = new int[positions.length];
		for (int at = 0; at < positions.length; at++) {
			int known = indices.getInt(states[at]);
			if (known < 0) {
				known = palette.size();
				indices.put(states[at], known);
				palette.add(NbtUtils.writeBlockState(states[at]));
			}
			index[at] = known;
		}
		tag.put("palette", palette);
		tag.putIntArray("pos", positions);
		tag.putIntArray("idx", index);
		ListTag saved = new ListTag();
		saved.addAll(blockEntities);
		tag.put("bes", saved);
		tag.putBoolean("attKnown", attachmentsKnown);
		if (attachments != null) {
			tag.put("att", attachments);
		}
		return tag;
	}

	public static ChunkPatch load(CompoundTag tag, HolderGetter<Block> blocks) {
		ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
		BlockState[] known = new BlockState[palette.size()];
		for (int at = 0; at < known.length; at++) {
			known[at] = NbtUtils.readBlockState(blocks, palette.getCompound(at));
		}
		int[] positions = tag.getIntArray("pos");
		int[] index = tag.getIntArray("idx");
		int count = Math.min(positions.length, index.length);
		List<Integer> usable = new ArrayList<>(count);
		for (int at = 0; at < count; at++) {
			if (index[at] >= 0 && index[at] < known.length) {
				usable.add(at);
			}
		}
		int[] keptPositions = new int[usable.size()];
		BlockState[] states = new BlockState[usable.size()];
		for (int at = 0; at < keptPositions.length; at++) {
			keptPositions[at] = positions[usable.get(at)];
			states[at] = known[index[usable.get(at)]];
		}
		List<CompoundTag> blockEntities = new ArrayList<>();
		ListTag saved = tag.getList("bes", Tag.TAG_COMPOUND);
		for (int at = 0; at < saved.size(); at++) {
			blockEntities.add(saved.getCompound(at));
		}
		return new ChunkPatch(tag.getLong("seq"), tag.hasUUID("session") ? tag.getUUID("session") : null,
				tag.getInt("minY"), keptPositions, states, blockEntities, tag.getBoolean("attKnown"),
				tag.contains("att", Tag.TAG_COMPOUND) ? tag.getCompound("att") : null);
	}

	/** An estimate of the saved size, for the store's cap. */
	public long size() {
		long size = 64L + positions.length * 8L;
		for (CompoundTag blockEntity : blockEntities) {
			size += blockEntity.sizeInBytes();
		}
		if (attachments != null) {
			size += attachments.sizeInBytes();
		}
		return size;
	}
}
