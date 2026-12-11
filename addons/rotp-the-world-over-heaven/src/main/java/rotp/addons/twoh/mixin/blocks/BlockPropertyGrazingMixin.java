package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(EatBlockGoal.class)
abstract class BlockPropertyGrazingMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;destroyBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean twoh$keepProtectedGrass(Level level, BlockPos pos, boolean drop) {
        return !BlockOverwrites.unbreakable(level, pos) && level.destroyBlock(pos, drop);
    }
}
