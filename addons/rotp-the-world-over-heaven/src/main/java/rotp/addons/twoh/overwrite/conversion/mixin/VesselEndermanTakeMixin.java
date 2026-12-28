package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;

@Mixin(targets = "net.minecraft.world.entity.monster.EnderMan$EndermanTakeBlockGoal")
abstract class VesselEndermanTakeMixin {
    @Shadow @Final private EnderMan enderman;

    /** A being that is a walking block by itself is carried off by nobody. */
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean twoh$leavesSettledBeings(boolean holdable, @Local BlockPos pos) {
        return holdable && Walkers.settledAt(enderman.level(), pos) == null;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean twoh$takeAlong(Level level, BlockPos pos, boolean moving, Operation<Boolean> original) {
        return VesselBlockTrail.whileTaken(level, pos, enderman, () -> original.call(level, pos, moving));
    }
}
