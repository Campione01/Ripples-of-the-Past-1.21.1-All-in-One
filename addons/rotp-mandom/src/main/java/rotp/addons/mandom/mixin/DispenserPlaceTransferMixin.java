package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.mandom.MandomTransfers;

// A dispenser places minecarts and boats from its own slots.
@Mixin(DispenserBlock.class)
abstract class DispenserPlaceTransferMixin {
    @WrapMethod(method = "dispenseFrom")
    private void rotpMandom$dispense(ServerLevel level, BlockState state, BlockPos pos, Operation<Void> original) {
        MandomTransfers.placing(level.getBlockEntity(pos), () -> original.call(level, state, pos));
    }
}
