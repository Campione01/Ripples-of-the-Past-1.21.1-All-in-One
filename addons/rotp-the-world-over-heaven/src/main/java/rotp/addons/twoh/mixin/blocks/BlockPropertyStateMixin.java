package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockPropertyStateMixin {
    @Inject(method = {"tick", "randomTick"}, at = @At("HEAD"), cancellable = true)
    private void twoh$holdTick(ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (BlockOverwrites.stasis(level, pos, (BlockState) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleNeighborChanged", at = @At("HEAD"), cancellable = true)
    private void twoh$holdNeighborChange(Level level, BlockPos pos, Block block, BlockPos fromPos,
            boolean isMoving, CallbackInfo ci) {
        if (BlockOverwrites.stasis(level, pos, (BlockState) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "updateShape", at = @At("HEAD"), cancellable = true)
    private void twoh$holdShape(Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos fromPos,
            CallbackInfoReturnable<BlockState> cir) {
        BlockState state = (BlockState) (Object) this;
        if (BlockOverwrites.stasis(level, pos, state)) {
            cir.setReturnValue(state);
        }
    }

    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void twoh$holdEntityTrigger(Level level, BlockPos pos, Entity entity, CallbackInfo ci) {
        if (BlockOverwrites.stasis(level, pos, (BlockState) (Object) this)) {
            ci.cancel();
        }
    }
}
