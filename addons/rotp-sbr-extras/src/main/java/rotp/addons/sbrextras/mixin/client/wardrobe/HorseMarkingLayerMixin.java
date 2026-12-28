package rotp.addons.sbrextras.mixin.client.wardrobe;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HorseMarkingLayer;
import net.minecraft.world.entity.animal.horse.Horse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sbrextras.client.wardrobe.MountTackRenderer;

@Mixin(HorseMarkingLayer.class)
public abstract class HorseMarkingLayerMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "ILnet/minecraft/world/entity/animal/horse/Horse;FFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void rotp_sbr_extras$hideMarkings(PoseStack pose, MultiBufferSource buffers, int light, Horse horse,
            float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float yaw, float pitch,
            CallbackInfo ci) {
        if (MountTackRenderer.coat(horse) != null) {
            ci.cancel();
        }
    }
}
