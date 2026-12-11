package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(PistonBaseBlock.class)
abstract class BlockPropertyPistonMixin {
    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private static void twoh$preventMovement(BlockState state, Level level, BlockPos pos, Direction movement,
            boolean allowDestroy, Direction facing, CallbackInfoReturnable<Boolean> cir) {
        if (BlockOverwrites.unbreakable(level, pos, state)) {
            cir.setReturnValue(false);
        }
    }
}
