package rotp.addons.twoh.client.overwrite.placed.mixin;

import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.client.overwrite.placed.ChunkPaint;
import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

/** The copy of a chunk from which the game draws its sections. It is made on the client's own thread. */
@Mixin(targets = "net.minecraft.client.renderer.chunk.RenderChunk")
abstract class LookChunkMixin {
    @Shadow @Final @Mutable private Map<BlockPos, BlockEntity> blockEntities;
    @Shadow @Final @Nullable private List<PalettedContainer<BlockState>> sections;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void twoh$paintLooks(LevelChunk chunk, CallbackInfo callback) {
        if (PlacedLooks.any() && sections != null) blockEntities = ChunkPaint.paint(chunk, sections, blockEntities);
    }
}
