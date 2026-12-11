package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(targets = "net.minecraft.world.entity.monster.EnderMan$EndermanTakeBlockGoal")
abstract class BlockPropertyEndermanMixin {
    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void twoh$preventPickingUpProtectedBlock(CallbackInfo ci, RandomSource random, Level level,
            int x, int y, int z, BlockPos pos, BlockState state) {
        if (BlockOverwrites.unbreakable(level, pos, state)) {
            ci.cancel();
        }
    }
}
