package rotp.addons.tusk.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.tusk.client.execution.ExactExecutionSkin;

/**
 * 0.8.0 ExactExecutionArmorMixin: armour, its trims and glint follow the exact limbs of a scene. NeoForge gives each of
 * the three methods a second overload taking a Model; only those draw, the vanilla ones delegate to them. A bare name
 * selects only the first overload in the class, the delegating one, so each method is named with its descriptor.
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class ExactExecutionArmorMixin {
    @WrapOperation(method = "renderModel(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "ILnet/minecraft/client/model/Model;ILnet/minecraft/resources/ResourceLocation;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void rotp_t$sceneArmor(Model model, PoseStack pose, VertexConsumer out, int light, int overlay, int color,
            Operation<Void> original) {
        if (!ExactExecutionSkin.render(model, pose, out, light, overlay, color)) {
            original.call(model, pose, out, light, overlay, color);
        }
    }

    @WrapOperation(method = {
            "renderTrim(Lnet/minecraft/core/Holder;Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/item/armortrim/ArmorTrim;"
                    + "Lnet/minecraft/client/model/Model;Z)V",
            "renderGlint(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
                    + "ILnet/minecraft/client/model/Model;)V"},
            require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
    private void rotp_t$sceneArmorOverlay(Model model, PoseStack pose, VertexConsumer out, int light, int overlay,
            Operation<Void> original) {
        if (!ExactExecutionSkin.render(model, pose, out, light, overlay, -1)) {
            original.call(model, pose, out, light, overlay);
        }
    }
}
