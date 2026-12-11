package rotp.addons.tusk.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.tusk.client.execution.ExactExecutionSkin;

/** A held item of a scene body follows its exact forearm (the split joint exists only in the drawn mesh). */
@Mixin(ItemInHandLayer.class)
public abstract class ExactExecutionHandMixin {
    @WrapOperation(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void rotp_t$sceneHand(ArmedModel model, HumanoidArm arm, PoseStack pose, Operation<Void> original) {
        if (!ExactExecutionSkin.hand(model, arm, pose)) {
            original.call(model, arm, pose);
        }
    }
}
