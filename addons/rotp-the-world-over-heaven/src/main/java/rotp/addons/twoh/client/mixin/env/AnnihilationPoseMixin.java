package rotp.addons.twoh.client.mixin.env;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.client.overwrite.fx.EraseFx;

@Mixin(LivingEntityRenderer.class)
abstract class AnnihilationPoseMixin {
    /** Use the last walk sample even on a just-removed target. Never change its health or removal flag. */
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isAlive()Z"))
    private boolean twoh$captureStride(LivingEntity body, Operation<Boolean> original) {
        return EraseFx.capturing(body) || original.call(body);
    }

    /** Spectator invisibility must not discard the skin while recording the displaced player's model. */
    @Inject(method = "isBodyVisible", at = @At("HEAD"), cancellable = true)
    private void twoh$captureSkin(LivingEntity body, CallbackInfoReturnable<Boolean> ci) {
        if (EraseFx.capturingSpectator(body)) {
            ci.setReturnValue(true);
        }
    }
}
