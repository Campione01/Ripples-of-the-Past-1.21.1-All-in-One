package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import rotp.core.api.history.HistorySession;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.session.RangedMarkSessionImpl;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * A ranged mark session's blocks and sampled block entities put back in one step.
 */
public final class RangedBlockRestore extends StagedBlocks {
	private final RangedMarkSessionImpl session;
	private final List<BlockReturn.Share> work = new ArrayList<>();

	public RangedBlockRestore(RangedMarkSessionImpl session, ServerLevel level) {
		super(level, new BlockReturn(level, false));
		this.session = session;
		if (session.state() != HistorySession.State.OPEN || !level.dimension().equals(session.dimension())) {
			return;
		}
		LongOpenHashSet planned = new LongOpenHashSet();
		Long2ObjectOpenHashMap<ChunkPage> pages = session.pages().get(session.dimension());
		if (pages != null) {
			for (Long2ObjectMap.Entry<ChunkPage> entry : pages.long2ObjectEntrySet()) {
				if (entry.getValue().isEmpty()) {
					continue;
				}
				planned.add(entry.getLongKey());
				LevelChunk chunk = LoadedChunks.find(level, entry.getLongKey());
				if (chunk == null) {
					unloaded.add(new ChunkPos(entry.getLongKey()));
				}
				else {
					work.add(returning.add(chunk, entry.getValue(), session.chunkImages().get(entry.getLongKey())));
					stagedBlocks += entry.getValue().size();
				}
			}
		}
		// a container emptied without a block change differs only in its block entity
		for (Long2ObjectMap.Entry<ChunkImage> entry : session.chunkImages().long2ObjectEntrySet()) {
			if (!planned.contains(entry.getLongKey())) {
				LevelChunk chunk = LoadedChunks.find(level, entry.getLongKey());
				if (chunk != null) {
					work.add(returning.add(chunk, null, entry.getValue()));
				}
				else if (session.leftWithOtherContents(entry.getLongKey())) {
					unloaded.add(new ChunkPos(entry.getLongKey()));
				}
			}
		}
	}

	@Override
	public boolean ready() {
		return session.state() == HistorySession.State.OPEN && level.dimension().equals(session.dimension()) && super.ready();
	}

	@Override
	protected BlockJournal.Source writer() {
		return session;
	}

	@Override
	protected void settled() {
		if (session.state() == HistorySession.State.OPEN) {
			for (BlockReturn.Share share : work) {
				ChunkPage returned = share.returned();
				if (returned != null) {
					session.settlePage(session.dimension(), share.chunk().getPos().toLong(), returned);
				}
			}
			BlockJournal.changed();
		}
	}
}
