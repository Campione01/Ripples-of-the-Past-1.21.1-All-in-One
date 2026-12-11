package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.BreakDoorGoal;
import net.minecraft.world.entity.ai.goal.RemoveBlockGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin({BreakDoorGoal.class, RemoveBlockGoal.class})
abstract class BlockPropertyMobBreakMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean twoh$keepMobTarget(Level level, BlockPos pos, boolean move) {
        return !BlockOverwrites.unbreakable(level, pos) && level.removeBlock(pos, move);
    }
}
