package rotp.addons.twoh.overwrite.conversion.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(ServerLevel.class)
abstract class VesselBlockChangeMixin {
    @Inject(method = "onBlockStateChange", at = @At("HEAD"))
    private void twoh$observeVesselBlock(BlockPos pos, BlockState old, BlockState now, CallbackInfo info) {
        VesselBlockTrail.blockChanged((ServerLevel) (Object) this, pos, now);
    }
}
