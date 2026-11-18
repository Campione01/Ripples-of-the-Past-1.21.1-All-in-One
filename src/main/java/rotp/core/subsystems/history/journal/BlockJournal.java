package rotp.core.subsystems.history.journal;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The one block hook of the history service, called from LevelChunk.setBlockState before a block changes. With no
 * session open it costs the read of {@link #active}. A chunk caches which journals cover it until the set of journals
 * changes.
 */
public final class BlockJournal {
	/** Whether any session journals blocks. Read by the hook before anything else. */
	public static volatile boolean active;

	/** Above zero while a new chunk is being post-processed. Server thread only. */
	public static int generating;

	private static final Binding[] NO_BINDINGS = new Binding[0];
	private static volatile Source[] sources = new Source[0];
	private static volatile int epoch = 1;

	private BlockJournal() {}

	/** A session's block journal. */
	public interface Source {
		boolean recording();

		boolean covers(ResourceKey<Level> dimension, int chunkX, int chunkZ);

		@Nullable
		ChunkPage page(ResourceKey<Level> dimension, long chunk);

		/** The chunk is about to be written for the first time since this journal covers it. */
		ChunkPage createPage(LevelChunk chunk);

		/** A block entered the journal. */
		void onRecorded();
	}

	private static final class Binding {
		private final Source source;
		private ChunkPage page;

		private Binding(Source source, @Nullable ChunkPage page) {
			this.source = source;
			this.page = page;
		}
	}

	public static synchronized void add(Source source) {
		List<Source> list = new ArrayList<>(List.of(sources));
		if (!list.contains(source)) {
			list.add(source);
			sources = list.toArray(Source[]::new);
		}
		changed();
	}

	public static synchronized void remove(Source source) {
		List<Source> list = new ArrayList<>(List.of(sources));
		if (list.remove(source)) {
			sources = list.toArray(Source[]::new);
		}
		changed();
	}

	public static synchronized void clear() {
		sources = new Source[0];
		changed();
	}

	/** After a source's pages were replaced or its recording state changed: chunks look their journals up again. */
	public static synchronized void changed() {
		epoch++;
		active = sources.length > 0;
	}

	public static int sourceCount() {
		return sources.length;
	}

	public static void beforeWrite(LevelChunk chunk, BlockPos pos, BlockState newState) {
		if (generating > 0 || !(chunk.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
				|| level.isOutsideBuildHeight(pos)) {
			return;
		}
		Binding[] bindings = bindings(chunk, level);
		if (bindings.length == 0) {
			return;
		}
		BlockState old = chunk.getBlockState(pos);
		if (old == newState) {
			return;
		}
		record(bindings, chunk, level, pos, old, null);
	}

	/**
	 * A write that did not pass the hook (the service's own silent writer): every journal but the writing session's
	 * takes it as any other change.
	 */
	public static void recordSilentWrite(LevelChunk chunk, ServerLevel level, BlockPos pos, BlockState old,
			@Nullable Source except) {
		if (!active) {
			return;
		}
		Binding[] bindings = bindings(chunk, level);
		if (bindings.length != 0) {
			record(bindings, chunk, level, pos, old, except);
		}
	}

	private static void record(Binding[] bindings, LevelChunk chunk, ServerLevel level, BlockPos pos, BlockState old,
			@Nullable Source except) {
		int packed = ChunkPage.pack(pos, level.getMinBuildHeight());
		for (Binding binding : bindings) {
			Source source = binding.source;
			if (source == except || !source.recording()) {
				continue;
			}
			ChunkPage page = binding.page;
			if (page == null) {
				page = source.createPage(chunk);
				binding.page = page;
			}
			if (page.recordIfAbsent(packed, old)) {
				source.onRecorded();
			}
		}
	}

	private static Binding[] bindings(LevelChunk chunk, ServerLevel level) {
		HistoryChunk holder = (HistoryChunk) chunk;
		int now = epoch;
		if (holder.jojo_ripples$historyEpoch() == now && holder.jojo_ripples$historyBindings() instanceof Binding[] known) {
			return known;
		}
		Source[] all = sources;
		ChunkPos pos = chunk.getPos();
		ResourceKey<Level> dimension = level.dimension();
		List<Binding> covering = null;
		for (Source source : all) {
			if (source.recording() && source.covers(dimension, pos.x, pos.z)) {
				if (covering == null) {
					covering = new ArrayList<>(2);
				}
				covering.add(new Binding(source, source.page(dimension, pos.toLong())));
			}
		}
		Binding[] result = covering == null ? NO_BINDINGS : covering.toArray(Binding[]::new);
		holder.jojo_ripples$setHistoryBindings(result, now);
		return result;
	}
}
