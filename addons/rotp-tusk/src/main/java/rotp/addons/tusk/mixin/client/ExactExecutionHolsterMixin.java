package rotp.addons.tusk.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.tusk.client.execution.ExactExecutionSkin;

/**
 * The balls in the holster of rotp-sbr-extras (optional) hang on the clothes' trunk, but are drawn after the clothes, at
 * the pose the trunk has outside the scene. The first turn in their draw is that of the trunk.
 */
@Pseudo
@Mixin(targets = "rotp.addons.sbrextras.client.wardrobe.HolsterRenderer", remap = false)
public abstract class ExactExecutionHolsterMixin {
    // require 0: another version of that add-on leaves the balls where they were, it does not stop the game
    @WrapOperation(method = "draw", require = 0, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/model/geom/ModelPart;translateAndRotate(Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private static void rotp_t$sceneTrunk(ModelPart trunk, PoseStack pose, Operation<Void> original) {
        if (!ExactExecutionSkin.torso(trunk, pose)) {
            original.call(trunk, pose);
        }
    }
}
