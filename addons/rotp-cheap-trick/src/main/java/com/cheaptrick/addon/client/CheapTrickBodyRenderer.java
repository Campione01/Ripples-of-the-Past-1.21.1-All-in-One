package com.cheaptrick.addon.client;

import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.net.ClientState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.client.entityrender.entities.SimpleEntityModel;
import rotp.core.client.standskin.StandSkin;

/** Cheap Trick off every back. On one it is drawn by {@link CheapTrickLayer}, in its host's pose. */
public final class CheapTrickBodyRenderer extends EntityRenderer<CheapTrickEntity> {
    private static final float FLIGHT_LEAN_DEGREES = 40;

    private final CheapTrickModel donorModel;

    public CheapTrickBodyRenderer(EntityRendererProvider.Context context) {
        super(context);
        donorModel = new CheapTrickModel(context.bakeLayer(CheapTrickModel.LAYER_LOCATION));
    }

    @Override
    public void render(CheapTrickEntity body, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
            int packedLight) {
        if (ClientState.isCarried() || !CheapTrickConfig.visualModel() || isAtTheCamera(body, partialTick)) {
            return;
        }
        float age = body.tickCount + partialTick;
        StandSkin skin = CheapTrickLayer.carriedSkin();
        SimpleEntityModel<LivingEntity> model = CheapTrickLayer.modelOf(skin);
        var vertices = buffer.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(body)));
        int overlay = LivingEntityRenderer.getOverlayCoords(body, 0);
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partialTick, body.yBodyRotO, body.yBodyRot)));
        poseStack.rotateAround(Axis.XP.rotationDegrees(-FLIGHT_LEAN_DEGREES * body.lean(partialTick)), 0, BackSeat.HEIGHT / 2, 0);
        // As on the back of a player who is not there, whose feet are that far below the body's underside.
        poseStack.scale(-1, -1, 1);
        poseStack.translate(0, BackSeat.ABOVE_FEET - CheapTrickLayer.FEET, -BackSeat.BEHIND_PLAYER);
        if (model != null) {
            CheapTrickLayer.pose(model, skin, age, 0, 0);
            model.renderToBuffer(poseStack, vertices, packedLight, overlay);
        }
        else {
            poseStack.scale(CheapTrickLayer.DONOR_SCALE, CheapTrickLayer.DONOR_SCALE, CheapTrickLayer.DONOR_SCALE);
            donorModel.animate(age);
            donorModel.renderToBuffer(poseStack, vertices, packedLight, overlay);
        }
        poseStack.popPose();
    }

    /** In their own first person its host has not seen it on their back, and does not see it pass their eyes on its way off. */
    private static boolean isAtTheCamera(CheapTrickEntity body, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.options.getCameraType().isFirstPerson() && minecraft.getCameraEntity() instanceof LivingEntity viewer
                && body.isAtTheEyesOf(viewer, partialTick);
    }

    @Override
    public ResourceLocation getTextureLocation(CheapTrickEntity body) {
        StandSkin skin = CheapTrickLayer.carriedSkin();
        return CheapTrickLayer.modelOf(skin) != null ? skin.getTexture(CheapTrickLayer.TEXTURE) : CheapTrickLayer.TEXTURE;
    }
}
