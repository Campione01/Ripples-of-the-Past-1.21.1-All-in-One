package rotp.addons.twoh.overwrite.conversion.body.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(FlowingFluid.class)
public interface FlowingFluidInvoker {
    @Invoker("canHoldFluid")
    boolean twoh$canHoldFluid(BlockGetter level, BlockPos pos, BlockState block, Fluid fluid);

    @Invoker("beforeDestroyingBlock")
    void twoh$beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState block);
}
