package rotp.addons.d4c.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.d4c.D4CCorpseStorage;

@Mixin(LevelChunk.class)
abstract class CorpseStorageLevelChunkMixin {
    @Inject(method = "setBlockEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/BlockEntity;setRemoved()V"))
    private void d4c$revokeReplacedStorage(BlockEntity replacement, CallbackInfo ci) {
        D4CCorpseStorage.blockRemoved(((LevelChunk) (Object) this).getLevel(), replacement.getBlockPos());
    }

    @Inject(method = "removeBlockEntity", at = @At("HEAD"))
    private void d4c$revokeRemovedStorage(BlockPos pos, CallbackInfo ci) {
        D4CCorpseStorage.dugUp(((LevelChunk) (Object) this).getLevel(), pos);
        D4CCorpseStorage.blockRemoved(((LevelChunk) (Object) this).getLevel(), pos);
    }
}
