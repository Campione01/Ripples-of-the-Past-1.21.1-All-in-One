package rotp.core.api.history;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import rotp.core.subsystems.history.apply.BlockWork;
import rotp.core.subsystems.history.journal.SilentWriteListeners;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Puts blocks back the way the world-history service does, for an add-on that keeps a block history of its own.
 *
 * <p>A block set through the game's usual way reacts: the block that goes runs its removal (a container drops what it
 * holds), what stood on it breaks into an item, the block that comes runs its placement. Putting the world back to an
 * earlier state must do none of that, or what dropped exists twice: once on the ground and once where the rewind
 * returned it. These writes change the block and nothing else; {@link #wake} afterwards tells the surroundings.</p>
 *
 * <p>Server thread only. Every open history session but the caller's own records such a write as any other
 * change.</p>
 */
public final class SilentBlocks {
	/** Hears of silent writes, see {@link #listen}. */
	@FunctionalInterface
	public interface WriteListener {
		/**
		 * The block at this position or what it holds is about to be replaced; both are still there. May look, but must
		 * not change the world. The chunk is loaded.
		 */
		void beforeWrite(ServerLevel level, BlockPos pos);
	}

	private SilentBlocks() {}

	/**
	 * Silent writes pass by the game's own block changes, so an add-on that journals those would miss them. A listener
	 * hears of each one right before it happens: the writes of this class, of every rewind and of
	 * {@link AreaHistory}. Not of a chunk that is brought in line while it loads. Register once, during mod
	 * initialization. A listener that throws is logged once and does not stop the write.
	 *
	 * @param owner the ability or add-on that listens; one listener for each
	 */
	public static void listen(ResourceLocation owner, WriteListener listener) {
		SilentWriteListeners.add(owner, listener);
	}

	/**
	 * Sets a block without the old block's removal reaction, the new block's placement reaction and neighbour shape
	 * updates. A block entity the new block does not take is removed without dropping anything; a block that needs
	 * one gets a new, empty one ({@link #loadBlockEntity} fills it). Clients are told.
	 *
	 * @return whether the block changed; false also where the chunk is not loaded
	 */
	public static boolean set(ServerLevel level, BlockPos pos, BlockState state) {
		Objects.requireNonNull(state, "state");
		LevelChunk chunk = chunk(level, pos);
		return chunk != null && BlockWork.write(level, chunk, pos.immutable(), state, null, null, true);
	}

	/**
	 * Replaces the block entity at a position by one read from saved data, as a chunk load creates it.
	 *
	 * @return false if the block there takes no such block entity, the data cannot be read, or the chunk is not loaded
	 */
	public static boolean loadBlockEntity(ServerLevel level, BlockPos pos, CompoundTag saved) {
		Objects.requireNonNull(saved, "saved");
		LevelChunk chunk = chunk(level, pos);
		if (chunk == null) {
			return false;
		}
		SilentWriteListeners.beforeWrite(level, pos.immutable());
		if (!BlockWork.replaceBlockEntity(chunk, pos.immutable(), saved, level.registryAccess())) {
			return false;
		}
		level.getChunkSource().blockChanged(pos);
		return true;
	}

	/**
	 * After the writes of one restore: a restored fluid ticks again, and each loaded neighbour and a comparator that reads
	 * the block hear that it changed. No chunk is loaded for it.
	 */
	public static void wake(ServerLevel level, Collection<BlockPos> written) {
		requireServerThread(level);
		BlockWork.wake(level, List.copyOf(written));
	}

	@Nullable
	private static LevelChunk chunk(ServerLevel level, BlockPos pos) {
		requireServerThread(level);
		if (level.isOutsideBuildHeight(pos)) {
			return null;
		}
		return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
				SectionPos.blockToSectionCoord(pos.getZ()));
	}

	private static void requireServerThread(ServerLevel level) {
		if (!level.getServer().isSameThread()) {
			throw new IllegalStateException("Blocks are put back on the server thread only");
		}
	}
}
