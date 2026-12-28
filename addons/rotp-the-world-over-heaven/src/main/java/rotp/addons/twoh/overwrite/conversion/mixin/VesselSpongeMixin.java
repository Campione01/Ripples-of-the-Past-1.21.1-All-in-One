package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SpongeBlock;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(SpongeBlock.class)
abstract class VesselSpongeMixin {
    @WrapMethod(method = "tryAbsorbWater")
    private void twoh$whileSoaking(Level level, BlockPos pos, Operation<Void> original) {
        VesselBlockTrail.whileSoaking(level, () -> original.call(level, pos));
    }
}
