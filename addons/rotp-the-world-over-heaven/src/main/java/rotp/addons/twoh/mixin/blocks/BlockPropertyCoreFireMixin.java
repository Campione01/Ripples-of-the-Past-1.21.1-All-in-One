package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.core.util.functions.JojoModUtil;

@Mixin(value = JojoModUtil.class, remap = false)
abstract class BlockPropertyCoreFireMixin {
    @Inject(method = "blockCatchFire", at = @At("HEAD"), cancellable = true)
    private static void twoh$preventStandIgnition(Level level, BlockPos pos, BlockState state, @Nullable Direction side,
            @Nullable LivingEntity igniter, CallbackInfo ci) {
        if (BlockOverwrites.fireproof(level, pos, state) || BlockOverwrites.unbreakable(level, pos, state)) {
            ci.cancel();
        }
    }
}
