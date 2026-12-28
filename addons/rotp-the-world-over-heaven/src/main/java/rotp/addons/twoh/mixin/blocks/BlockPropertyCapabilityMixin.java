package rotp.addons.twoh.mixin.blocks;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.templates.EmptyFluidHandler;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(value = BlockCapability.class, remap = false)
abstract class BlockPropertyCapabilityMixin {
    // A pipe that is given nothing here takes the block's container itself, so a sealed store answers and is empty.
    @ModifyReturnValue(method = "getCapability", at = @At("RETURN"))
    private Object twoh$emptySealedStore(Object found, Level level, BlockPos pos, BlockState state, BlockEntity blockEntity,
            Object context) {
        Object self = this;
        if (self == Capabilities.ItemHandler.BLOCK) {
            return (found != null || blockEntity instanceof Container) && BlockOverwrites.contentsSealed(level, pos, state)
                    ? EmptyItemHandler.INSTANCE : found;
        }
        return self == Capabilities.FluidHandler.BLOCK && found != null && BlockOverwrites.contentsSealed(level, pos, state)
                ? EmptyFluidHandler.INSTANCE : found;
    }
}
