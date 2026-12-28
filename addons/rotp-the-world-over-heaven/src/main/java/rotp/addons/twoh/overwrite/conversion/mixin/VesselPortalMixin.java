package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.NetherPortalBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(NetherPortalBlock.class)
abstract class VesselPortalMixin {
    @ModifyExpressionValue(method = "updateShape", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/portal/PortalShape;isComplete()Z"))
    private boolean twoh$standsWithoutAFrame(boolean complete, @Local(argsOnly = true) LevelAccessor level,
            @Local(argsOnly = true, ordinal = 0) BlockPos pos) {
        return complete || VesselBlockTrail.needsNoFrame(level, pos);
    }
}
