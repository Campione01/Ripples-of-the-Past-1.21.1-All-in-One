package rotp.addons.mandom.mixin;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelChunk.class)
public interface ChunkTickersAccess {
    @Accessor("tickersInLevel")
    Map<BlockPos, ?> rotpMandom$tickers();
}
