package rotp.addons.twoh.overwrite.past.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.past.PastGround;

/** Most creatures that move a block tell nobody; all of them set it here. */
@Mixin(Level.class)
abstract class PastLevelMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"))
    private void twoh$noteWhatWasThere(BlockPos pos, BlockState next, int flags, int depth, CallbackInfoReturnable<Boolean> cir) {
        PastGround.changing((Level) (Object) this, pos, next);
    }
}
