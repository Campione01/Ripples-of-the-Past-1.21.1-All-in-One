package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

/** The blocks whose own tick can take them away. Seen from outside that is like a removal by somebody whom nobody names. */
@Mixin({ FireBlock.class, SnowLayerBlock.class, IceBlock.class })
abstract class VesselPerishMixin {
    @WrapMethod(method = { "tick", "randomTick" })
    private void twoh$perish(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, Operation<Void> original) {
        VesselBlockTrail.whilePerishing(level, pos, () -> original.call(state, level, pos, random));
    }
}
