package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(PistonBaseBlock.class)
abstract class VesselPistonMixin {
    @WrapOperation(method = "moveBlocks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;onDestroyedByPushReaction(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/level/material/FluidState;)V"))
    private void twoh$whileCrushed(BlockState crushed, Level level, BlockPos pos, Direction movement, FluidState fluid,
            Operation<Void> original) {
        VesselBlockTrail.whileBroken(level, pos, null, () -> {
            original.call(crushed, level, pos, movement, fluid);
            return true;
        });
    }

    @WrapOperation(method = "moveBlocks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/piston/MovingPistonBlock;newMovingBlockEntity(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;ZZ)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity twoh$takeAlong(BlockPos to, BlockState moving, BlockState moved, Direction facing, boolean extending,
            boolean head, Operation<BlockEntity> original, @Local(argsOnly = true) Level level) {
        if (!head) VesselBlockTrail.moved(level, to.relative(extending ? facing.getOpposite() : facing), to, moved);
        return original.call(to, moving, moved, facing, extending, head);
    }
}
