package rotp.addons.catchtherainbow.client;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.entityrender.stand.HumanoidPart;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.catchtherainbow.CatchTheRainbowAddon;
import rotp.addons.catchtherainbow.entity.CatchTheRainbowEntity;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public final class CatchTheRainbowRenderer extends StandEntityRenderer<
        CatchTheRainbowEntity,
        StandEntityRenderState,
        CatchTheRainbowModel> {
    static final ResourceLocation STAND_ID =
            CatchTheRainbowAddon.id("catch_the_rainbow");
    private static final ResourceLocation ORIGINAL_LOOK =
            CatchTheRainbowAddon.id("catch_the_rainbow_original");
    private static final float MENU_MIDDLE_BLOCKS = 1.15F;
    private static final float HEAD_MIDDLE_BLOCKS = 28.0F / 16.0F;
    private static final float MENU_SCALE = 2.2F;

    public CatchTheRainbowRenderer(
            EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public CatchTheRainbowModel createStandModel(
            LayerDefinition definition) {
        return new CatchTheRainbowModel(
                (wearsDonorBody(definition)
                        ? CatchTheRainbowModel.createBodyLayer()
                        : definition).bakeRoot());
    }

    /**
     * Client thread. True for the geometry of the look (Original): it is
     * drawn as the donor body and donor mask.
     */
    static boolean wearsDonorBody(@Nullable LayerDefinition definition) {
        StandSkin original = StandSkinsLoader.getInstance()
                .getSkinById(ORIGINAL_LOOK);
        return original == null
                || definition == original.getStandModelDef();
    }

    /**
     * A player's own head carries the mask and bends with them. The entity
     * always stands upright, its mask would hang in the air above a player
     * who crouches or swims; only the aura still takes its outline from it.
     */
    @Override
    public void extractRenderState(
            CatchTheRainbowEntity entity,
            StandEntityRenderState renderState,
            float partialTick) {
        super.extractRenderState(entity, renderState, partialTick);
        if (!EntityMaskPostEffect.isCapturePass()
                && entity.getUser() instanceof AbstractClientPlayer player
                && CatchTheRainbowWearableLayer.isWorn(player, entity)) {
            renderState.visibleParts = HumanoidPart.NONE;
            renderState.resetObstruction();
        }
    }

    /** The menus show the mask large in the middle of their box, not small where a head would be. */
    @Override
    public void renderForStandSkinUI(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            Consumer<StandEntityRenderState> extractRenderState) {
        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, MENU_MIDDLE_BLOCKS, 0.0F);
            poseStack.scale(MENU_SCALE, MENU_SCALE, MENU_SCALE);
            poseStack.translate(0.0F, -HEAD_MIDDLE_BLOCKS, 0.0F);
            super.renderForStandSkinUI(
                    poseStack, bufferSource, extractRenderState);
        }
        finally {
            poseStack.popPose();
        }
    }
}
