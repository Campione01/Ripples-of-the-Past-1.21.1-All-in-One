package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;

@Mixin(LavaFluid.class)
public abstract class TwohLavaFireMixin {
    // NeoForge posts FluidPlaceBlockEvent here but only uses its replacement state.
    @WrapOperation(method = "randomTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"),
            require = 2)
    private boolean twoh$denyLavaIgnition(Level level, BlockPos pos, BlockState state,
                                         Operation<Boolean> original,
                                         @Local(argsOnly = true) BlockPos lavaPos) {
        if (state.getBlock() instanceof BaseFireBlock && (TwohWorldRuleHooks.deniesFireSpread(level, pos)
                || TwohWorldRuleHooks.deniesFireSpread(level, lavaPos))) {
            return false;
        }
        return original.call(level, pos, state);
    }
}
