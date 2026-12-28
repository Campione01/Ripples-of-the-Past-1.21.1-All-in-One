package rotp.addons.mandom.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(LevelChunk.class)
abstract class ChunkBlockEntityMixin {
    @Shadow private boolean loaded;

    @Inject(method = "setLoaded", at = @At("RETURN"))
    private void rotpMandom$loaded(boolean loaded, CallbackInfo callback) {
        MandomRewindService.chunkLoaded((LevelChunk) (Object) this, loaded);
    }

    // Construction also calls setBlockEntity. Its positions are picked up as a batch at setLoaded(true).
    @Inject(method = "setBlockEntity", at = @At("RETURN"))
    private void rotpMandom$placed(BlockEntity block, CallbackInfo callback) {
        if (loaded) MandomRewindService.blockEntityChanged(block.getLevel(), block.getBlockPos());
    }

    @Inject(method = "removeBlockEntity", at = @At("RETURN"))
    private void rotpMandom$removed(BlockPos pos, CallbackInfo callback) {
        if (loaded) MandomRewindService.blockEntityChanged(((LevelChunk) (Object) this).getLevel(), pos);
    }
}
