package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(value = EatBlockGoal.class, targets = {
        "net.minecraft.world.entity.animal.Rabbit$RaidGardenGoal",
        "net.minecraft.world.entity.monster.Silverfish$SilverfishWakeUpFriendsGoal"
})
abstract class BlockPropertyMobReplacementMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean twoh$keepProtectedMobTarget(Level level, BlockPos pos, BlockState state, int flags) {
        return !BlockOverwrites.unbreakable(level, pos) && level.setBlock(pos, state, flags);
    }
}
