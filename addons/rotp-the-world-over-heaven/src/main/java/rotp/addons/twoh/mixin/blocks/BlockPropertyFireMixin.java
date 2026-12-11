package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(FireBlock.class)
abstract class BlockPropertyFireMixin {
    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void twoh$preventBurnout(Level level, BlockPos pos, int chance, RandomSource random, int age,
            Direction side, CallbackInfo ci) {
        if (BlockOverwrites.fireproof(level, pos)) {
            ci.cancel();
        }
    }

    @Inject(method = "canCatchFire", at = @At("HEAD"), cancellable = true)
    private void twoh$preventFireAttachment(BlockGetter level, BlockPos pos, Direction side,
            CallbackInfoReturnable<Boolean> cir) {
        if (level instanceof LevelAccessor access && BlockOverwrites.fireproof(access, pos)) {
            cir.setReturnValue(false);
        }
    }

    @Redirect(method = "getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFireSpreadSpeed(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)I"))
    private int twoh$preventSpread(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return level instanceof LevelAccessor access && BlockOverwrites.fireproof(access, pos, state)
                ? 0 : state.getFireSpreadSpeed(level, pos, side);
    }
}
