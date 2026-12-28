package rotp.addons.twoh.overwrite.conversion.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(Level.class)
abstract class VesselBlockDestroyMixin {
    @WrapMethod(method = "destroyBlock")
    private boolean twoh$whileBroken(BlockPos pos, boolean drop, @Nullable Entity breaker, int recursion, Operation<Boolean> original) {
        return VesselBlockTrail.whileBroken((Level) (Object) this, pos, breaker, () -> original.call(pos, drop, breaker, recursion));
    }
}
