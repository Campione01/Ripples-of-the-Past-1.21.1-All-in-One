package rotp.addons.twoh.overwrite.conversion.body.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.overwrite.conversion.body.BodyFooting;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;

@Mixin(ServerPlayer.class)
abstract class WalkingBodyServerPlayerMixin {
    @ModifyExpressionValue(method = "doCheckFallDamage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState twoh$landOnWalkingBlock(BlockState block) {
        return BodyFooting.under((ServerPlayer) (Object) this, block);
    }

    @WrapMethod(method = "doTick")
    private void twoh$tickOnWalkingBlock(Operation<Void> original) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        WalkingBody body = player.onGround() ? BodyFooting.seenUnder(player) : null;
        if (body == null) original.call();
        else BodyFooting.step(player, body, original::call);
    }
}
