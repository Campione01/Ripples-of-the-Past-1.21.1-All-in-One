package rotp.addons.novemberrain.client;

import java.util.function.Consumer;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.novemberrain.NovemberRainStandEntity;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** The core's Stand renderer, with the model drawn smaller in the menus, where it would fill the page. */
public final class NovemberRainStandRenderer extends StandEntityRenderer<
        NovemberRainStandEntity,
        StandEntityRenderState,
        StandEntityModel<NovemberRainStandEntity, StandEntityRenderState>> {
    /**
     * The model stands 76.5 sixteenths tall against 32 for the usual humanoid, so the Stand info page's fixed preview
     * scale covers its stats table; this brings it to about the height the other Stands have there.
     */
    static final float MENU_FIT = 0.4F;

    public NovemberRainStandRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    /** The menus never call scale(). The pose's origin is at the Stand's feet here, so they stay in their place. */
    @Override
    public void renderForStandSkinUI(PoseStack poseStack, MultiBufferSource bufferSource,
            Consumer<StandEntityRenderState> extractRenderState) {
        poseStack.pushPose();
        try {
            poseStack.scale(MENU_FIT, MENU_FIT, MENU_FIT);
            super.renderForStandSkinUI(poseStack, bufferSource, extractRenderState);
        }
        finally {
            poseStack.popPose();
        }
    }
}
