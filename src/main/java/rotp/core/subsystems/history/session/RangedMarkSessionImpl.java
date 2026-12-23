package rotp.core.subsystems.history.session;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import javax.annotation.Nullable;

import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.BlockEntityRecord;
import rotp.core.api.history.BlockRecord;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.HistoryUsage;
import rotp.core.api.history.RangedMarkRequest;
import rotp.core.api.history.RangedMarkSession;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.apply.RangedBlockRestore;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * A ranged mark session: the first-touch block journal of a square of chunks in one level and, if asked for, the
 * mark's block entities of that square.
 */
public final class RangedMarkSessionImpl extends AbstractSession implements RangedMarkSession {
	private final ResourceKey<Level> dimension;
	private final ChunkPos center;
	private final int chunkRadius;
	private final int maxBlocks;
	private final boolean sampleBlockEntities;
	private final int minBuildHeight;
	private final LongOpenHashSet seen = new LongOpenHashSet();
	private final Long2ObjectOpenHashMap<ChunkImage> chunks = new Long2ObjectOpenHashMap<>();
	private int blockEntities;

	public RangedMarkSessionImpl(HistoryRuntime runtime, ServerLevel level, RangedMarkRequest request) {
		super(runtime, request.source(), request.owner(), State.OPEN);
		this.dimension = level.dimension();
		this.center = request.center();
		this.chunkRadius = request.chunkRadius();
		this.maxBlocks = request.maxBlocks();
		this.sampleBlockEntities = request.sampleBlockEntities();
		this.minBuildHeight = level.getMinBuildHeight();
		this.markGameTime = level.getGameTime();
		if (sampleBlockEntities) {
			LoadedChunks.forEach(level, chunk -> sample(chunk, false));
		}
	}

	/** @param alone whether the chunk is in the middle of a load or a write */
	private void sample(LevelChunk chunk, boolean alone) {
		ChunkPos pos = chunk.getPos();
		if (!sampleBlockEntities || !covers(dimension, pos.x, pos.z) || !seen.add(pos.toLong())
				|| !(chunk.getLevel() instanceof ServerLevel level)) {
			return;
		}
		ChunkImage image = alone ? sampleAlone(chunk) : Sampler.chunk(chunk, level.registryAccess(), false);
		image.attachments = null;
		if (!image.isEmpty()) {
			chunks.put(pos.toLong(), image);
			blockEntities += image.blockEntities.size();
			bytes += image.size();
		}
	}

	@Override
	protected TagBytes exchange(TagBytes old, TagBytes complete) {
		bytes += complete.size() - old.size();
		return complete;
	}

	@Override
	protected void beforeFirstWrite(LevelChunk chunk) {
		sample(chunk, true);
	}

	/** A chunk of the square that was not loaded at the mark: what it holds now is what it held then. */
	public void chunkLoaded(ServerLevel level, LevelChunk chunk) {
		if (state == State.OPEN && level.dimension().equals(dimension)) {
			sample(chunk, true);
		}
	}

	public void chunkUnloaded(ServerLevel level, LevelChunk chunk) {
		ChunkImage image = level.dimension().equals(dimension) ? chunks.get(chunk.getPos().toLong()) : null;
		if (image != null) {
			image.chunkUnloaded();
		}
	}

	@Override
	public boolean covers(ResourceKey<Level> level, int chunkX, int chunkZ) {
		return level.equals(dimension) && Math.abs(chunkX - center.x) <= chunkRadius
				&& Math.abs(chunkZ - center.z) <= chunkRadius;
	}

	@Override
	protected boolean overLimit() {
		return journalledBlocks > maxBlocks;
	}

	@Override
	protected void free() {
		seen.clear();
		chunks.clear();
		blockEntities = 0;
	}

	@Override
	public HistoryUsage usage() {
		return new HistoryUsage(bytes, journalledBlocks, 0, blockEntities, 0, seen.size(), 0);
	}

	@Override
	public ResourceKey<Level> dimension() {
		return dimension;
	}

	@Override
	public ChunkPos center() {
		return center;
	}

	@Override
	public int chunkRadius() {
		return chunkRadius;
	}

	@Override
	public boolean covers(BlockPos pos) {
		return covers(dimension, SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
	}

	@Override
	public List<BlockRecord> changedBlocks() {
		List<BlockRecord> records = new ArrayList<>(journalledBlocks);
		Long2ObjectOpenHashMap<ChunkPage> ofLevel = pages.get(dimension);
		if (ofLevel != null) {
			for (Long2ObjectMap.Entry<ChunkPage> page : ofLevel.long2ObjectEntrySet()) {
				ChunkPos chunk = new ChunkPos(page.getLongKey());
				for (Int2ObjectMap.Entry<BlockState> record : page.getValue().entries()) {
					records.add(new BlockRecord(ChunkPage.unpack(record.getIntKey(), chunk, minBuildHeight),
							record.getValue()));
				}
			}
		}
		return records;
	}

	@Override
	@Nullable
	public CompoundTag blockEntityAtMark(BlockPos pos) {
		ChunkImage image = chunks.get(ChunkPos.asLong(pos));
		TagBytes saved = image != null ? image.blockEntities.get(pos.asLong()) : null;
		return saved != null ? saved.decode() : null;
	}

	@Override
	public List<BlockEntityRecord> changedBlockEntities(ServerLevel level) {
		List<BlockEntityRecord> changed = new ArrayList<>();
		if (state != State.OPEN || !level.dimension().equals(dimension)) {
			return changed;
		}
		for (Long2ObjectMap.Entry<ChunkImage> image : chunks.long2ObjectEntrySet()) {
			LevelChunk chunk = LoadedChunks.find(level, image.getLongKey());
			if (chunk == null) {
				continue;
			}
			for (Long2ObjectMap.Entry<TagBytes> blockEntity : image.getValue().blockEntities.long2ObjectEntrySet()) {
				BlockPos pos = BlockPos.of(blockEntity.getLongKey());
				CompoundTag marked = blockEntity.getValue().decode();
				if (!marked.equals(BlockCopies.take(chunk, pos))) {
					changed.add(new BlockEntityRecord(pos, marked));
				}
			}
		}
		return changed;
	}

	@Override
	public List<BlockCopy> changedCopies(ServerLevel level) {
		List<BlockCopy> copies = new ArrayList<>(journalledBlocks);
		if (state != State.OPEN || !level.dimension().equals(dimension)) {
			return copies;
		}
		LongOpenHashSet changed = new LongOpenHashSet();
		for (BlockRecord record : changedBlocks()) {
			changed.add(record.pos().asLong());
			copies.add(atMark(level, record.pos(), record.stateAtMark()));
		}
		for (BlockEntityRecord record : changedBlockEntities(level)) {
			if (!changed.contains(record.pos().asLong())) {
				copies.add(atMark(level, record.pos(), level.getBlockState(record.pos())));
			}
		}
		return copies;
	}

	private BlockCopy atMark(ServerLevel level, BlockPos pos, BlockState stateAtMark) {
		ChunkImage image = chunks.get(ChunkPos.asLong(pos));
		BlockEntity object = image != null ? image.living(pos) : null;
		LevelChunk chunk = object != null ? LoadedChunks.find(level, ChunkPos.asLong(pos)) : null;
		return chunk != null ? BlockCopy.of(chunk, pos, stateAtMark, blockEntityAtMark(pos), object)
				: BlockCopy.of(pos, stateAtMark, blockEntityAtMark(pos));
	}

	@Override
	public BlockRestore prepareRestore(ServerLevel level) {
		return new RangedBlockRestore(this, level);
	}

	public Long2ObjectOpenHashMap<ChunkImage> chunkImages() {
		return chunks;
	}
}
