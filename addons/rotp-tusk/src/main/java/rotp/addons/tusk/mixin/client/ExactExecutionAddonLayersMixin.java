package rotp.addons.tusk.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.tusk.client.execution.ExactExecutionSkin;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;

/** The core's second way to draw on a body, after the renderer's own layers: it goes along with a scene as they do. */
@Mixin(value = LivingEntityRenderLayerExtensions.class, remap = false)
public abstract class ExactExecutionAddonLayersMixin {
    @WrapMethod(method = "renderAfterVanillaLayers")
    private static void rotp_t$sceneAddonLayers(LivingEntity entity, EntityModel<?> model, PoseStack pose,
            MultiBufferSource buffers, int light, float partial, Operation<Void> original) {
        int depth = pose.poseStack.size();
        if (!ExactExecutionSkin.enterLayer(model, null, pose)) {
            original.call(entity, model, pose, buffers, light, partial);
            return;
        }
        try {
            original.call(entity, model, pose, buffers, light, partial);
        } finally {
            ExactExecutionSkin.leaveLayer(pose, depth);
        }
    }
}
