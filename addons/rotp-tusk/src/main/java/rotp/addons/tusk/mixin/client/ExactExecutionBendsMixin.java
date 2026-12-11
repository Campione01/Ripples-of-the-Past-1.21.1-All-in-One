package rotp.addons.tusk.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.tusk.client.execution.ExactExecutionSkin;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.playerbend.PlayerModelBends;

/**
 * The core's bent-limb draw shares AgeableListModel.renderToBuffer's HEAD with ExactExecutionBodyMixin and cancels it
 * when the core humanoid animation plays. Whichever runs first, an armed scene body is drawn exactly once, in the
 * scene's pose: here when the core's callback runs first, at the model's HEAD otherwise.
 */
@Mixin(PlayerModelBends.class)
public abstract class ExactExecutionBendsMixin {
    @Inject(method = "renderWithBends", at = @At("HEAD"), cancellable = true)
    private static void rotp_t$exactInsteadOfBends(HumanoidModel<?> model, IPlayerBendModel bends, PoseStack pose,
            VertexConsumer out, int light, int overlay, int color, CallbackInfo ci) {
        if (ExactExecutionSkin.drawArmed(model, pose, out, light, overlay, color)) {
            ci.cancel();
        }
    }
}
