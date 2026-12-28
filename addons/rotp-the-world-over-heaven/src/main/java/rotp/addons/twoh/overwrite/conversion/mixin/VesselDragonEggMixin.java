package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(DragonEggBlock.class)
abstract class VesselDragonEggMixin {
    @WrapOperation(method = "teleport", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean twoh$jumpAway(Level level, BlockPos to, BlockState egg, int flags, Operation<Boolean> original,
            @Local(argsOnly = true) BlockPos from) {
        boolean set = original.call(level, to, egg, flags);
        if (set) VesselBlockTrail.moved(level, from, to, egg);
        return set;
    }
}
