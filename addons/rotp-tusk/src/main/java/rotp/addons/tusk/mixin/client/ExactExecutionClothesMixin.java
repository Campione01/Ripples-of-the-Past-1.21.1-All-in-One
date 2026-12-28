package rotp.addons.tusk.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.tusk.client.execution.ExactExecutionSkin;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesLayer;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesModel;

/**
 * The core's clothes follow the exact limbs of a scene. The draw is only armed here, as the body's is, and always
 * handed on: others wrap this call too (the holster of rotp-sbr-extras hides its belt and draws the balls around it),
 * so whichever wrapper is outside, the clothes are drawn once, by the model itself, inside all of them.
 */
@Mixin(value = HumanoidClothesLayer.class, remap = false)
public abstract class ExactExecutionClothesMixin {
    @WrapOperation(method = "render(Lnet/minecraft/client/model/HumanoidModel;Lnet/minecraft/world/entity/LivingEntity;"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(value = "INVOKE", target = "Lrotp/core/mechanics/clothes/client/layer/HumanoidClothesModel;"
                    + "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
    private static void rotp_t$sceneClothes(HumanoidClothesModel model, PoseStack pose, VertexConsumer out, int light,
            int overlay, Operation<Void> original) {
        if (!ExactExecutionSkin.arm(model)) {
            original.call(model, pose, out, light, overlay);
            return;
        }
        try {
            original.call(model, pose, out, light, overlay);
        } finally {
            ExactExecutionSkin.disarm();
        }
    }
}
