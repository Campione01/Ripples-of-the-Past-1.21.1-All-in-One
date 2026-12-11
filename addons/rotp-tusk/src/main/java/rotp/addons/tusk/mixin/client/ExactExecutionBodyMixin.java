package rotp.addons.tusk.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.Model;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.tusk.client.execution.ExactExecutionSkin;

/** The humanoid body's own draw: the scene body armed by ExactExecutionSkinMixin is drawn limb by limb here. */
@Mixin(AgeableListModel.class)
public abstract class ExactExecutionBodyMixin {
    @Inject(method = "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            at = @At("HEAD"), cancellable = true)
    private void rotp_t$exactBody(PoseStack pose, VertexConsumer out, int light, int overlay, int color,
            CallbackInfo ci) {
        if (ExactExecutionSkin.drawArmed((Model) (Object) this, pose, out, light, overlay, color)) {
            ci.cancel();
        }
    }
}
