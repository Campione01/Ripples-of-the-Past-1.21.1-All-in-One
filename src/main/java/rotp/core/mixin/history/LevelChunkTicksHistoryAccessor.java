package rotp.core.mixin.history;

import java.util.List;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.SavedTick;

/** The ticks a chunk was loaded with and has not begun to count down, for the world-history service. */
@Mixin(LevelChunkTicks.class)
public interface LevelChunkTicksHistoryAccessor<T> {
	@Accessor("pendingTicks")
	@Nullable
	List<SavedTick<T>> jojo_ripples$pendingTicks();
}
