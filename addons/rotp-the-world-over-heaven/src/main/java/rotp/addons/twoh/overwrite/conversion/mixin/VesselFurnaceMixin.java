package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents;

@Mixin(AbstractFurnaceBlockEntity.class)
abstract class VesselFurnaceMixin {
    @WrapMethod(method = "serverTick")
    private static void twoh$whileBurning(Level level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity furnace,
            Operation<Void> original) {
        if (level instanceof ServerLevel server) {
            ConversionEvents.whileBurning(server, furnace, () -> original.call(level, pos, state, furnace));
        }
        else {
            original.call(level, pos, state, furnace);
        }
    }
}
