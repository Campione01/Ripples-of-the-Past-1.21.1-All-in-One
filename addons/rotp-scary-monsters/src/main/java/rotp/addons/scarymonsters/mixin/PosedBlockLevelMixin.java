package rotp.addons.scarymonsters.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.scarymonsters.object.SourcePose;

@Mixin(Level.class)
abstract class PosedBlockLevelMixin {
    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void scaryMonsters$takeBeforeDropping(BlockPos pos, boolean drops, Entity breaker, int recursionLeft,
            CallbackInfoReturnable<Boolean> result) {
        if ((Object) this instanceof ServerLevel level && SourcePose.breakBlock(level, pos, breaker)) {
            result.setReturnValue(false);
        }
    }

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void scaryMonsters$takeBeforeReplacing(BlockPos pos, BlockState state, int flags, int recursionLeft,
            CallbackInfoReturnable<Boolean> result) {
        if ((Object) this instanceof ServerLevel level && SourcePose.replaceBlock(level, pos, state.getBlock())) {
            result.setReturnValue(false);
        }
    }
}
