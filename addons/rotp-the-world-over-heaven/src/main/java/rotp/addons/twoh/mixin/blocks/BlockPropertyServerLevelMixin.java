package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(ServerLevel.class)
abstract class BlockPropertyServerLevelMixin {
    @Inject(method = "onBlockStateChange", at = @At("HEAD"))
    private void twoh$forgetReplacedBlock(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        BlockOverwrites.blockChanged((ServerLevel) (Object) this, pos, oldState, newState);
    }
}
