package rotp.addons.achtungbaby.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.achtungbaby.AchtungBabyService;
import rotp.addons.achtungbaby.client.TranslucentItemBuffer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    /** Owner, 2026-11-18: a hidden item shows half-transparent in the screens, so its owner can still find it. */
    private static final float ROTP_AB$GUI_ALPHA = 0.35F;

    // The render thread draws one item at a time; set while the translucent redraw below runs.
    private static boolean rotp_ab$drawingTranslucent;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void rotp_ab$hideTaggedItem(
            ItemStack stack,
            ItemDisplayContext displayContext,
            boolean leftHand,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            int packedOverlay,
            BakedModel model,
            CallbackInfo ci) {
        if (rotp_ab$drawingTranslucent || !AchtungBabyService.isInvisible(stack)) {
            return;
        }
        ci.cancel();
        if (displayContext == ItemDisplayContext.GUI) {
            rotp_ab$drawingTranslucent = true;
            try {
                ((ItemRenderer) (Object) this).render(stack, displayContext, leftHand, poseStack,
                        new TranslucentItemBuffer(buffer, ROTP_AB$GUI_ALPHA), packedLight, packedOverlay, model);
            }
            finally {
                rotp_ab$drawingTranslucent = false;
            }
        }
    }
}
