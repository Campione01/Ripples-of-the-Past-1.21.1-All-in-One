package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(Level.class)
abstract class BlockPropertyLevelMixin {
    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void twoh$protectEntityDestruction(BlockPos pos, boolean drop, @Nullable Entity breaker, int depth,
            CallbackInfoReturnable<Boolean> cir) {
        if (breaker != null && BlockOverwrites.unbreakable((Level) (Object) this, pos)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void twoh$holdState(BlockPos pos, BlockState next, int flags, int depth, CallbackInfoReturnable<Boolean> cir) {
        Level level = (Level) (Object) this;
        if (BlockOverwrites.stasis(level, pos, next) && level.getBlockState(pos).is(next.getBlock())) {
            cir.setReturnValue(false);
            return;
        }
        boolean lit = (next.getBlock() instanceof AbstractCandleBlock || next.getBlock() instanceof CampfireBlock)
                && next.getValue(BlockStateProperties.LIT);
        if ((next.is(BlockTags.FIRE) || lit) && BlockOverwrites.fireproof(level, pos)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "markAndNotifyBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;onBlockStateChange("
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private void twoh$keepLook(BlockPos pos, @Nullable LevelChunk chunk, BlockState old, BlockState now, int flags, int depth,
            CallbackInfo ci) {
        if ((Object) this instanceof ServerLevel level) {
            BlockOverwrites.blockTurned(level, pos, old, now);
        }
    }
}
