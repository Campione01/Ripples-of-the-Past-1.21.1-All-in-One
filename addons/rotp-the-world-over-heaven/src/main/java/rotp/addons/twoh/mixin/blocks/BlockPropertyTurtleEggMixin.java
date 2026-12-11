package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(TurtleEggBlock.class)
abstract class BlockPropertyTurtleEggMixin {
    @Inject(method = "destroyEgg", at = @At("HEAD"), cancellable = true)
    private void twoh$protectTrampledEgg(Level level, BlockState state, BlockPos pos, Entity entity, int chance,
            CallbackInfo ci) {
        if (BlockOverwrites.unbreakable(level, pos, state)) {
            ci.cancel();
        }
    }
}
