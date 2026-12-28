package rotp.addons.twoh.overwrite.past.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.past.PastGround;

/** The loot of a chest that nobody has opened is made only here, on its way to the ground. */
@Mixin(Containers.class)
abstract class PastSpillMixin {
    @Inject(method = "dropContentsOnDestroy", at = @At("HEAD"))
    private static void twoh$noteWhatFallsOut(BlockState chest, BlockState next, Level level, BlockPos pos, CallbackInfo ci) {
        if (!chest.is(next.getBlock())) PastGround.spills(level, pos);
    }
}
