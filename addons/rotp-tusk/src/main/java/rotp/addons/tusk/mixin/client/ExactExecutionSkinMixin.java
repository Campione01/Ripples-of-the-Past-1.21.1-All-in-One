package rotp.addons.tusk.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.tusk.client.LivingRenderTransforms;
import rotp.addons.tusk.client.execution.ExactExecutionSkin;

/**
 * 0.8.0 ExactExecutionSkinMixin: a scene context around each living entity render, its body drawn limb by limb. The
 * render runs in one pose scope closed in a finally, back to the depth it entered at (LivingRenderTransforms). The
 * body draw is only armed here and done by the model itself (ExactExecutionBodyMixin), so whatever order the mods'
 * wrappers of this call run in, the exact limbs are drawn inside all of them. Every layer after it is drawn in the
 * scene's pose, which the model gives back before the next one, also when a layer throws.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class ExactExecutionSkinMixin {
    private static final String RENDER =
            "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @WrapMethod(method = RENDER)
    private void rotp_t$scene(LivingEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers,
            int light, Operation<Void> original) {
        int depth = pose.poseStack.size();
        pose.pushPose();
        try {
            ExactExecutionSkin.begin(entity, partial, pose);
            try {
                LivingRenderTransforms.apply(entity, partial, pose);
                original.call(entity, yaw, partial, pose, buffers, light);
            } finally {
                ExactExecutionSkin.end();
            }
        } finally {
            LivingRenderTransforms.restore(pose, depth);
        }
    }

    @ModifyArg(method = RENDER, index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V"))
    private float rotp_t$sceneYaw(float yaw) {
        return ExactExecutionSkin.renderYaw(yaw);
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void rotp_t$sceneBody(EntityModel<?> model, PoseStack pose, VertexConsumer out, int light, int overlay,
            int color, Operation<Void> original) {
        if (!ExactExecutionSkin.arm(model)) {
            original.call(model, pose, out, light, overlay, color);
            return;
        }
        try {
            original.call(model, pose, out, light, overlay, color);
        } finally {
            ExactExecutionSkin.disarm();
        }
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private void rotp_t$sceneLayer(RenderLayer<?, ?> layer, PoseStack pose, MultiBufferSource buffers, int light,
            Entity entity, float limbSwing, float limbSwingAmount, float partial, float age, float headYaw,
            float headPitch, Operation<Void> original) {
        int depth = pose.poseStack.size();
        if (!ExactExecutionSkin.enterLayer(((LivingEntityRenderer<?, ?>) (Object) this).getModel(), layer, pose)) {
            original.call(layer, pose, buffers, light, entity, limbSwing, limbSwingAmount, partial, age, headYaw,
                    headPitch);
            return;
        }
        try {
            original.call(layer, pose, buffers, light, entity, limbSwing, limbSwingAmount, partial, age, headYaw,
                    headPitch);
        } finally {
            ExactExecutionSkin.leaveLayer(pose, depth);
        }
    }
}
