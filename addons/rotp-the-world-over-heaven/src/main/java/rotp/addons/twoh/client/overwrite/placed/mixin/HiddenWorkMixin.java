package rotp.addons.twoh.client.overwrite.placed.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

/** A campfire that looks like a stone does not smoke. */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
abstract class HiddenWorkMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick("
            + "Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/block/entity/BlockEntity;)V"))
    private void twoh$workUnseen(BlockEntityTicker<BlockEntity> ticker, Level level, BlockPos pos, BlockState real, BlockEntity entity,
            Operation<Void> original) {
        if (PlacedLooks.isHidden(level, pos, real)) PlacedLooks.workUnseen(() -> original.call(ticker, level, pos, real, entity));
        else original.call(ticker, level, pos, real, entity);
    }
}
