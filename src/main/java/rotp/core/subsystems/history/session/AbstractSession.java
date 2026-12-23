package rotp.core.subsystems.history.session;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistorySession;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.journal.HistoryChunk;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * What every mark session is: an identity, a state, and a first-touch block journal in pages by level and chunk.
 */
public abstract class AbstractSession implements HistorySession, BlockJournal.Source {
	protected final HistoryRuntime runtime;
	private final UUID id = UUID.randomUUID();
	private final ResourceLocation source;
	@Nullable private final UUID owner;

	protected State state;
	@Nullable protected HistoryCloseReason closeReason;
	protected long markGameTime = -1L;

	protected final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<ChunkPage>> pages = new HashMap<>();
	protected int journalledBlocks;
	/** Private records only. Whole-world image bytes are charged once per budget. */
	protected long bytes;
	/** Set when the session went over its cap: it records nothing more and the runtime closes it at the tick's end. */
	protected boolean overBudget;

	private record Incomplete(LevelChunk chunk, ChunkImage image) {}

	private final List<Incomplete> incomplete = new ArrayList<>();

	protected AbstractSession(HistoryRuntime runtime, ResourceLocation source, @Nullable UUID owner, State state) {
		this.runtime = runtime;
		this.source = source;
		this.owner = owner;
		this.state = state;
	}

	@Override
	public final UUID id() {
		return id;
	}

	@Override
	public final ResourceLocation source() {
		return source;
	}

	@Override
	@Nullable
	public final UUID owner() {
		return owner;
	}

	@Override
	public final State state() {
		return state;
	}

	@Override
	@Nullable
	public final HistoryCloseReason closeReason() {
		return closeReason;
	}

	@Override
	public final long markGameTime() {
		return markGameTime;
	}

	@Override
	public final void close() {
		runtime.close(this, HistoryCloseReason.EXPLICIT);
	}

	public final boolean overBudget() {
		return overBudget;
	}

	public final long bytes() {
		return bytes;
	}

	public final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<ChunkPage>> pages() {
		return pages;
	}

	@Override
	public boolean recording() {
		return state == State.OPEN && !overBudget;
	}

	@Override
	@Nullable
	public final ChunkPage page(ResourceKey<Level> dimension, long chunk) {
		Long2ObjectOpenHashMap<ChunkPage> ofLevel = pages.get(dimension);
		return ofLevel != null ? ofLevel.get(chunk) : null;
	}

	@Override
	public final ChunkPage createPage(LevelChunk chunk) {
		beforeFirstWrite(chunk);
		Long2ObjectOpenHashMap<ChunkPage> ofLevel =
				pages.computeIfAbsent(chunk.getLevel().dimension(), dimension -> new Long2ObjectOpenHashMap<>());
		long pos = chunk.getPos().toLong();
		ChunkPage page = ofLevel.get(pos);
		if (page == null) {
			page = new ChunkPage();
			ofLevel.put(pos, page);
		}
		return page;
	}

	@Override
	public final void onRecorded() {
		journalledBlocks++;
		grow(ChunkPage.BYTES_PER_RECORD);
	}

	/** The chunk has no page yet and is about to be written. */
	protected void beforeFirstWrite(LevelChunk chunk) {}

	/**
	 * Samples a chunk while it is being loaded, watched or written. A block entity whose saved data is not enough is asked
	 * for the rest at the end of this tick: a handler may look at a neighbour, and so load a chunk inside a chunk's load.
	 */
	protected final ChunkImage sampleAlone(LevelChunk chunk) {
		ChunkImage image = Sampler.chunk(chunk, chunk.getLevel().registryAccess(), true);
		if (image.keepsObjects()) {
			incomplete.add(new Incomplete(chunk, image));
		}
		return image;
	}

	/** At the end of the tick, before anything is put back. */
	public final void completeSamples() {
		if (incomplete.isEmpty()) {
			return;
		}
		List<Incomplete> due = List.copyOf(incomplete);
		incomplete.clear();
		for (Incomplete sample : due) {
			if (state == State.OPEN && ((HistoryChunk) sample.chunk()).jojo_ripples$historyLoaded()) {
				Sampler.complete(sample.chunk(), sample.image(), sample.chunk().getLevel().registryAccess(), this::exchange);
			}
		}
	}

	/** A sampled copy was completed. @return what the image shall hold */
	protected abstract TagBytes exchange(TagBytes old, TagBytes complete);

	/** Retires the restored records. A restore that left positions alone keeps the mark's record of each. */
	public final void settlePage(ResourceKey<Level> dimension, long chunk, ChunkPage restored) {
		ChunkPage page = page(dimension, chunk);
		if (page == restored) {
			dropPage(dimension, chunk);
		}
		else if (page != null) {
			int before = page.size();
			for (var record : restored.entries()) {
				page.remove(record.getIntKey());
			}
			forgetRecords(before - page.size());
			if (page.isEmpty()) {
				dropPage(dimension, chunk);
			}
		}
	}

	/** Drops a chunk's page: the chunk is at the mark again, or a pending patch will put it there. */
	public final void dropPage(ResourceKey<Level> dimension, long chunk) {
		Long2ObjectOpenHashMap<ChunkPage> ofLevel = pages.get(dimension);
		ChunkPage page = ofLevel != null ? ofLevel.remove(chunk) : null;
		if (page != null) {
			forgetRecords(page.size());
		}
	}

	/** Records dropped from pages by a restore. */
	public final void forgetRecords(int count) {
		journalledBlocks -= count;
		grow(-(long) count * ChunkPage.BYTES_PER_RECORD);
	}

	public final void grow(long by) {
		bytes += by;
		if (by >= 0L && !overBudget && overLimit()) {
			overBudget = true;
			runtime.wentOverBudget(this);
		}
	}

	protected abstract boolean overLimit();

	/** Takes the session out of use and frees what it holds. The runtime calls it, nobody else. */
	public final void closed(HistoryCloseReason reason) {
		state = State.CLOSED;
		closeReason = reason;
		pages.clear();
		incomplete.clear();
		journalledBlocks = 0;
		bytes = 0L;
		free();
	}

	protected abstract void free();
}
