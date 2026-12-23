package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.core.api.history.BlockCopy;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Single copies put back in one step. */
public final class CopiedBlocks extends StagedBlocks {

	/** @param proofItemsStay see {@link BlockReturn} */
	public CopiedBlocks(ServerLevel level, Collection<BlockCopy> copies, boolean proofItemsStay) {
		super(level, new BlockReturn(level, false, proofItemsStay));
		Map<BlockPos, BlockCopy> last = new LinkedHashMap<>();
		copies.forEach(copy -> last.put(copy.pos(), copy));
		Map<Long, List<BlockCopy>> byChunk = new LinkedHashMap<>();
		last.values().forEach(copy -> byChunk.computeIfAbsent(ChunkPos.asLong(copy.pos()), key -> new ArrayList<>()).add(copy));
		byChunk.forEach((pos, here) -> {
			LevelChunk chunk = LoadedChunks.find(level, pos);
			if (chunk == null) {
				unloaded.add(new ChunkPos(pos));
				return;
			}
			ChunkPage page = new ChunkPage();
			here.forEach(copy -> page.put(ChunkPage.pack(copy.pos(), level.getMinBuildHeight()), copy.state()));
			returning.add(chunk, page, here);
			stagedBlocks += here.size();
		});
	}

	/** The copies that would come back now, whole pairs only. Changes nothing in the world. */
	public static List<BlockCopy> returnable(ServerLevel level, Collection<BlockCopy> copies, boolean proofItemsStay) {
		Map<BlockPos, BlockCopy> going = new LinkedHashMap<>();
		List<BlockCopy> staying = new ArrayList<>();
		for (BlockCopy copy : copies) {
			if (canReturn(level, copy, proofItemsStay)) {
				going.put(copy.pos(), copy);
			}
			else {
				staying.add(copy);
			}
		}
		for (BlockCopy copy : staying) {
			going.remove(Halves.other(copy.pos(), copy.state()));
		}
		return List.copyOf(going.values());
	}

	private static boolean canReturn(ServerLevel level, BlockCopy copy, boolean proofItemsStay) {
		LevelChunk chunk = LoadedChunks.find(level, ChunkPos.asLong(copy.pos()));
		if (chunk == null) {
			return false;
		}
		HolderLookup.Provider registries = level.registryAccess();
		BlockState now = chunk.getBlockState(copy.pos());
		CompoundTag held = now.hasBlockEntity() ? BlockCopies.take(chunk, copy.pos()) : null;
		if (now == copy.state() ? now.is(Sampler.EXEMPT_BLOCKS)
				: !BlockWork.mayWrite(now, copy.state(), proofItemsStay ? held : null, registries)) {
			return false;
		}
		if (copy.data() == null) {
			return true;
		}
		CompoundTag data = copy.data().copy();
		if (proofItemsStay) {
			StandProofHistory.restoreSlots(data, held != null ? held : new CompoundTag(), registries);
		}
		return BlockCopies.make(new BlockCopies.Place(copy.pos(), copy.state(), level, false, proofItemsStay), data,
				copy.object(), BlockCopies.at(chunk, copy.pos())) != null;
	}
}
