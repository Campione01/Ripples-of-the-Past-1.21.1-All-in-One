package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;

import rotp.core.subsystems.history.world.InMemoryEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** The chunks a plan or a write works on, loaded with everything in them. Server thread, within one tick. */
final class AreaChunks {
	final ServerLevel level;
	private final Long2ObjectLinkedOpenHashMap<LevelChunk> chunks = new Long2ObjectLinkedOpenHashMap<>();

	private AreaChunks(ServerLevel level) {
		this.level = level;
	}

	/** @return null while one of the chunks is missing, unfinished or still without its creatures */
	@Nullable
	static AreaChunks of(ServerLevel level, Collection<ChunkPos> wanted) {
		AreaChunks area = new AreaChunks(level);
		for (ChunkPos pos : wanted) {
			if (area.find(pos.x, pos.z) == null) {
				return null;
			}
		}
		return area;
	}

	@Nullable
	private LevelChunk find(int x, int z) {
		long key = ChunkPos.asLong(x, z);
		LevelChunk chunk = chunks.get(key);
		if (chunk == null) {
			chunk = level.getChunkSource().getChunkNow(x, z);
			if (chunk == null || !level.areEntitiesLoaded(key)) {
				return null;
			}
			chunks.put(key, chunk);
		}
		return chunk;
	}

	/** One of the wanted chunks. */
	LevelChunk at(ChunkPos pos) {
		return chunks.get(pos.toLong());
	}

	/** The chunk of a block in the place or right beside it; null if a chunk beside the place is not loaded. */
	@Nullable
	LevelChunk of(BlockPos pos) {
		return find(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
	}

	/** What stands there now; air above and below the level and where nothing is loaded. */
	BlockState state(BlockPos pos) {
		LevelChunk chunk = level.isOutsideBuildHeight(pos) ? null : of(pos);
		return chunk != null ? chunk.getBlockState(pos) : Blocks.AIR.defaultBlockState();
	}

	/** Every entity in these chunks now, players and Stands among them. */
	void forEachEntity(Consumer<Entity> action) {
		for (LevelChunk chunk : List.copyOf(chunks.values())) {
			InMemoryEntities.forEachInChunk(level, chunk.getPos().toLong(), entity -> {
				if (!entity.isRemoved()) {
					action.accept(entity);
				}
			});
		}
	}

	List<LevelChunk> all() {
		return new ArrayList<>(chunks.values());
	}
}
