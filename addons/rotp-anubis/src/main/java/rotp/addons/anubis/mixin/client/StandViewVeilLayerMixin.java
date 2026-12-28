package rotp.addons.anubis.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.anubis.client.render.RestingArm;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** While a Stand begins or ends to fade in the view, this layer poses its model anew as well, and a glow may be drawn after it. */
@Mixin(targets = "rotp.core.client.entityrender.stand.StandViewVeilLayer")
abstract class StandViewVeilLayerMixin extends RenderLayer<StandEntity, EntityModel<StandEntity>> {
    private StandViewVeilLayerMixin(RenderLayerParent<StandEntity, EntityModel<StandEntity>> renderer) {
        super(renderer);
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILrotp/core/powersystem/standpower/entity/StandEntity;FFFFFF)V",
            at = @At("TAIL"))
    private void anubis$putArmBack(PoseStack stack, MultiBufferSource buffers, int light, StandEntity stand, float limbSwing,
            float limbSwingAmount, float partialTick, float ageInTicks, float headYaw, float headPitch, CallbackInfo ci) {
        RestingArm.putBack(getParentModel());
    }
}
