package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(targets = "net.minecraft.world.entity.monster.Silverfish$SilverfishMergeWithStoneGoal")
abstract class BlockPropertySilverfishMixin {
    @Inject(method = "start", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/LevelAccessor;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void twoh$preventEnteringProtectedStone(CallbackInfo ci, LevelAccessor level, BlockPos pos, BlockState state) {
        if (BlockOverwrites.unbreakable(level, pos, state)) {
            ci.cancel();
        }
    }
}
