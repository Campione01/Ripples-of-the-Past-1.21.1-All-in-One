package rotp.addons.twoh.client.overwrite.body.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

import rotp.addons.twoh.client.overwrite.body.WalkingBodyClient;

/** Whoever is a settled block himself has it around him and not in his way. */
@Mixin(ClientLevel.class)
abstract class SettledSelfMixin {
    @WrapMethod(method = "setServerVerifiedBlockState")
    private void twoh$isNotInItsOwnBlock(BlockPos pos, BlockState state, int flags, Operation<Void> original) {
        original.call(pos, WalkingBodyClient.aroundItself((ClientLevel) (Object) this, pos, state), flags);
    }
}
