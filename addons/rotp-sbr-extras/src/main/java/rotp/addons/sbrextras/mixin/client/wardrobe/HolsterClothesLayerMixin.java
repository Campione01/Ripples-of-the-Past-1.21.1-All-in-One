package rotp.addons.sbrextras.mixin.client.wardrobe;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.sbrextras.client.wardrobe.HolsterRenderer;
import rotp.addons.sbrextras.wardrobe.SpinHolsterBridge;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesLayer;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesModel;

@Mixin(value = HumanoidClothesLayer.class, remap = false)
abstract class HolsterClothesLayerMixin {
    // The core has already applied armor priority, slot visibility and the player's animation.
    @WrapOperation(method = "render(Lnet/minecraft/client/model/HumanoidModel;Lnet/minecraft/world/entity/LivingEntity;"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(value = "INVOKE", target = "Lrotp/core/mechanics/clothes/client/layer/HumanoidClothesModel;"
                    + "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
    private static void sbrExtras$holster(HumanoidClothesModel model, PoseStack pose, VertexConsumer vertices,
            int light, int overlay, Operation<Void> draw, @Local(argsOnly = true) LivingEntity wearer,
            @Local(argsOnly = true) MultiBufferSource buffers) {
        if (!(wearer instanceof Player player) || !model.body.visible || !model.body.hasChild("slot1_body")) {
            draw.call(model, pose, vertices, light, overlay);
            return;
        }
        var shirt = model.body.getChild("slot1_body");
        if (!shirt.visible || !shirt.hasChild("gyro_belt")) {
            draw.call(model, pose, vertices, light, overlay);
            return;
        }
        var belt = shirt.getChild("gyro_belt");
        var view = SpinHolsterBridge.forRender(player);
        boolean visible = belt.visible;
        try {
            if (view.worn()) belt.visible = false;
            draw.call(model, pose, vertices, light, overlay);
        } finally {
            // Core clothes models are reused across players and previews.
            belt.visible = visible;
        }
        if (visible && !view.balls().equals(SpinHolsterBridge.Balls.EMPTY)) {
            HolsterRenderer.draw(view.balls(), model, shirt, pose, buffers, light, overlay);
        }
    }
}
