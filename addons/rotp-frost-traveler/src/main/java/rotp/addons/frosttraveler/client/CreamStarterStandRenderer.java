package rotp.addons.frosttraveler.client;

import java.util.function.Consumer;

import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.standskin.StandSkin;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import rotp.addons.frosttraveler.entity.CreamStarterStandEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.item.ItemStack;

/**
 * The Stand is the can in its user's hand, its entity has nothing to show in the world.
 * The menus that show a look draw the can of that look instead.
 */
public final class CreamStarterStandRenderer
        extends StandEntityRenderer<
                CreamStarterStandEntity,
                StandEntityRenderState,
                StandEntityModel<
                        CreamStarterStandEntity,
                        StandEntityRenderState>> {
    private static final float MENU_MIDDLE_BLOCKS = 1.15F;
    private static final float CAN_MIDDLE_BLOCKS = 5.5F / 16.0F;
    private static final float MENU_SCALE = 2.2F;
    /** The front to the reader, the nozzle a little to the left. */
    private static final float MENU_TURN_DEGREES = 145.0F;

    public CreamStarterStandRenderer(
            EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void renderForStandSkinUI(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            Consumer<StandEntityRenderState> extractRenderState) {
        extractRenderState.accept(outOfLevelRenderState);
        StandSkin skin = outOfLevelRenderState.skin;
        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, MENU_MIDDLE_BLOCKS, 0.0F);
            poseStack.scale(MENU_SCALE, MENU_SCALE, MENU_SCALE);
            poseStack.mulPose(Axis.YP.rotationDegrees(MENU_TURN_DEGREES));
            poseStack.translate(-0.5F, -CAN_MIDDLE_BLOCKS, -0.5F);
            Minecraft.getInstance().getItemRenderer().renderModelLists(
                    CreamSprayerRenderer.modelOf(
                            skin != null ? skin.skinId.toString() : ""),
                    ItemStack.EMPTY,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    poseStack,
                    bufferSource.getBuffer(CreamVisuals.renderType(
                            TextureAtlas.LOCATION_BLOCKS)));
        }
        finally {
            poseStack.popPose();
        }
    }
}
