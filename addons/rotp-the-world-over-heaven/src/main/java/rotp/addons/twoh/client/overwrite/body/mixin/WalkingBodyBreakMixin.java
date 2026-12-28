package rotp.addons.twoh.client.overwrite.body.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

import rotp.addons.twoh.client.overwrite.body.BodyParticles;

@Mixin(ClientLevel.class)
abstract class WalkingBodyBreakMixin {
    @WrapMethod(method = "addDestroyBlockEffect")
    private void twoh$breakWalkingBlock(BlockPos pos, BlockState state, Operation<Void> original) {
        BodyParticles.splinter((ClientLevel) (Object) this, pos, state, () -> original.call(pos, state));
    }
}
