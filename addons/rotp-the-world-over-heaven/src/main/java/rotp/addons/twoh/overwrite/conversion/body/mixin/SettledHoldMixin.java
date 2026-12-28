package rotp.addons.twoh.overwrite.conversion.body.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.overwrite.conversion.ConversionSettling;

/** Rails, wires and repeaters look by themselves whether they still have a hold. */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class SettledHoldMixin {
    @Inject(method = "handleNeighborChanged", at = @At("HEAD"), cancellable = true)
    private void twoh$beingLiftsOff(Level level, BlockPos pos, Block block, BlockPos from, boolean moving, CallbackInfo callback) {
        if (ConversionSettling.losesHold(level, pos)) callback.cancel();
    }
}
