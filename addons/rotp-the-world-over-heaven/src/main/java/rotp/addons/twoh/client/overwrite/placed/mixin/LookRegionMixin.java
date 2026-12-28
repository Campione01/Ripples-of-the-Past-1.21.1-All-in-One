package rotp.addons.twoh.client.overwrite.placed.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.placed.LitRegion;
import rotp.addons.twoh.client.overwrite.placed.LookLight;
import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

@Mixin(RenderRegionCache.class)
abstract class LookRegionMixin {
    @ModifyExpressionValue(method = "createRegion(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/SectionPos;Z)"
            + "Lnet/minecraft/client/renderer/chunk/RenderChunkRegion;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;isSectionEmpty(I)Z"))
    private boolean twoh$drawHalfInTheAir(boolean empty, Level level, SectionPos section) {
        return empty && !PlacedLooks.isSeenIn(level, section.x(), section.y(), section.z());
    }

    @Nullable
    @ModifyReturnValue(method = "createRegion(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/SectionPos;Z)"
            + "Lnet/minecraft/client/renderer/chunk/RenderChunkRegion;", at = @At("RETURN"))
    private RenderChunkRegion twoh$lightLooks(@Nullable RenderChunkRegion region, Level level, SectionPos section) {
        if (region != null && PlacedLooks.any()) ((LitRegion) region).twoh$light(LookLight.around(level, section));
        return region;
    }
}
