package rotp.addons.whitealbum.client;

import rotp.core.client.firstperson.FirstPersonModelLayer;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

public final class WhiteAlbumShieldLayer<
        T extends LivingEntity,
        M extends HumanoidModel<T>> extends RenderLayer<T, M>
        implements FirstPersonModelLayer {
    private final WhiteAlbumWearableModel<T> shieldModel;

    public WhiteAlbumShieldLayer(
            RenderLayerParent<T, M> parent,
            WhiteAlbumWearableModel<T> shieldModel) {
        super(parent);
        this.shieldModel = shieldModel;
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            T entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch) {
        WhiteAlbumVisuals.RenderState state =
                WhiteAlbumVisuals.resolveWearable(
                        entity, partialTick);
        if (state == null
                || !state.controller().isStandBlocking()) {
            return;
        }
        WhiteAlbumVisuals.prepareThirdPerson(
                shieldModel,
                getParentModel());
        WhiteAlbumVisuals.renderModel(
                poseStack,
                buffer,
                packedLight,
                entity,
                state.controller(),
                shieldModel,
                WhiteAlbumVisuals.resolveTexture(
                        state.controller(), WhiteAlbumVisuals.SHIELD_DEFAULT),
                state.context());
    }

    @Override
    public void renderHandFirstPerson(
            HumanoidArm side,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int light,
            LivingEntity entity,
            LivingEntityRenderer<?, ?> entityRenderer,
            float partialTick) {
        WhiteAlbumVisuals.RenderState state =
                WhiteAlbumVisuals.resolveWearable(
                        entity, partialTick);
        if (state == null
                || !state.controller().isStandBlocking()) {
            return;
        }
        WhiteAlbumVisuals.renderFirstPersonArm(
                side,
                poseStack,
                buffer,
                light,
                entity,
                entityRenderer,
                shieldModel,
                WhiteAlbumVisuals.resolveTexture(
                        state.controller(), WhiteAlbumVisuals.SHIELD_DEFAULT),
                state.context());
    }
}
