package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(FallingBlockEntity.class)
abstract class BlockPropertyFallingMixin {
    @Inject(method = "fall", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private static void twoh$keepFallingBlockInPlace(Level level, BlockPos pos, BlockState state,
            CallbackInfoReturnable<FallingBlockEntity> cir, FallingBlockEntity fall) {
        if (BlockOverwrites.noFall(level, pos, state) || BlockOverwrites.stasis(level, pos, state)) {
            // The callers may configure the returned entity. Keep it out of the level and keep the source block.
            cir.setReturnValue(fall);
        }
    }
}
