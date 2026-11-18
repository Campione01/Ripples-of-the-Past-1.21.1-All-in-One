package rotp.core.mixin.history;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;

/** Chunks waiting to unload are still loaded: a mark has to see them. */
@Mixin(ChunkMap.class)
public interface ChunkMapHistoryAccessor {
	@Accessor("pendingUnloads")
	Long2ObjectLinkedOpenHashMap<ChunkHolder> jojo_ripples$pendingUnloads();
}
