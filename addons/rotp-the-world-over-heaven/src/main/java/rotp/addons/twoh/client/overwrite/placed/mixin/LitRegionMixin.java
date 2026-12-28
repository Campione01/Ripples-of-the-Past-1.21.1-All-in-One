package rotp.addons.twoh.client.overwrite.placed.mixin;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import rotp.addons.twoh.client.overwrite.placed.LitRegion;
import rotp.addons.twoh.client.overwrite.placed.LookLight;

@Mixin(RenderChunkRegion.class)
abstract class LitRegionMixin implements LitRegion {
    @Unique @Nullable private Long2IntMap twoh$light;

    @Override
    public void twoh$light(Long2IntMap light) {
        twoh$light = light;
    }

    @Override
    public int twoh$light(BlockPos pos) {
        return twoh$light == null ? LookLight.NONE : twoh$light.get(pos.asLong());
    }
}
