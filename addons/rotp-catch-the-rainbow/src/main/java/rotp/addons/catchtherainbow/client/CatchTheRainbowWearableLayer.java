package rotp.addons.catchtherainbow.client;

import rotp.core.api.client.render.BodyJoints;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import javax.annotation.Nullable;

import rotp.addons.catchtherainbow.CatchTheRainbowAddon;
import rotp.addons.catchtherainbow.entity.CatchTheRainbowEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

public final class CatchTheRainbowWearableLayer
        extends RenderLayer<
                AbstractClientPlayer,
                PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation TEXTURE =
            CatchTheRainbowAddon.id(
                    "textures/models/armor/"
                            + "catch_the_rainbow_mask_item_layer_1.png");

    private final CatchTheRainbowMaskModel maskModel;

    public CatchTheRainbowWearableLayer(
            RenderLayerParent<
                    AbstractClientPlayer,
                    PlayerModel<AbstractClientPlayer>> parent,
            CatchTheRainbowMaskModel maskModel) {
        super(parent);
        this.maskModel = maskModel;
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch) {
        if (!ClientGlobals.canSeeStands || !hasMaskOn(player)) {
            return;
        }
        CatchTheRainbowEntity controller =
                CatchTheRainbowAddon.controller(player);
        if (controller == null || controller.clientStuff == null) {
            return;
        }
        float lifecycleAlpha =
                controller.clientStuff.getAlpha(
                        controller, partialTick);
        StandVisualContext visualContext =
                StandVisualContext.world(
                        controller, lifecycleAlpha);
        if (visualContext.effectiveAlpha() <= 0.0F) {
            return;
        }

        PlayerModel<AbstractClientPlayer> parent =
                getParentModel();
        MultiBufferSource alphaBuffer =
                AlphaMultiBufferSource.wrap(
                        buffer,
                        visualContext.effectiveAlpha());
        int overlay = LivingEntityRenderer.getOverlayCoords(
                player, 0.0F);
        StandSkin look =
                StandSkinsLoader.getInstance().getSkin(controller);
        ModelPart ownMask = ownMask(look);
        if (ownMask != null) {
            ownMask.copyFrom(parent.head);
            poseStack.pushPose();
            BodyJoints.toChest(parent, poseStack);
            ownMask.render(
                    poseStack,
                    alphaBuffer.getBuffer(
                            ModRenderTypes.standTranslucentCull(
                                    look.getStandTexture(TEXTURE))),
                    packedLight,
                    overlay,
                    0xFFFFFFFF);
            poseStack.popPose();
            return;
        }
        maskModel.setAllVisible(false);
        maskModel.head.visible = true;
        maskModel.head.copyFrom(parent.head);
        maskModel.young = parent.young;
        maskModel.crouching = parent.crouching;
        maskModel.riding = parent.riding;
        maskModel.attackTime = parent.attackTime;

        VertexConsumer vertices = alphaBuffer.getBuffer(
                ModRenderTypes.standTranslucentCull(TEXTURE));
        poseStack.pushPose();
        BodyJoints.toChest(parent, poseStack);
        maskModel.renderToBuffer(
                poseStack,
                vertices,
                packedLight,
                overlay,
                0xFFFFFFFF);
        poseStack.popPose();
    }

    /** Client thread. True when this player's own head carries the mask of this Stand, which render draws there. */
    static boolean isWorn(
            AbstractClientPlayer player, CatchTheRainbowEntity stand) {
        return hasMaskOn(player)
                && CatchTheRainbowAddon.controller(player) == stand;
    }

    /** Client thread. True when the mask on this wearer is a look's own, drawn by this layer alone and not as armour. */
    static boolean drawsOwnMask(LivingEntity wearer) {
        if (!(wearer instanceof AbstractClientPlayer player)) {
            return false;
        }
        CatchTheRainbowEntity controller =
                CatchTheRainbowAddon.controller(player);
        return controller != null
                && ownMask(StandSkinsLoader.getInstance()
                        .getSkin(controller)) != null;
    }

    private static boolean hasMaskOn(AbstractClientPlayer player) {
        return player.getItemBySlot(EquipmentSlot.HEAD)
                .is(CatchTheRainbowAddon.MASK_ITEM.get());
    }

    /** The head of a look with its own geometry, or null when the donor mask is to be drawn. */
    @Nullable
    private static ModelPart ownMask(@Nullable StandSkin look) {
        if (look == null || CatchTheRainbowRenderer.wearsDonorBody(
                look.getStandModelDef())) {
            return null;
        }
        CatchTheRainbowModel model = look.getModel(
                CatchTheRainbowRenderer.STAND_ID,
                definition -> new CatchTheRainbowModel(
                        definition.bakeRoot()));
        return model != null ? model.head : null;
    }
}
