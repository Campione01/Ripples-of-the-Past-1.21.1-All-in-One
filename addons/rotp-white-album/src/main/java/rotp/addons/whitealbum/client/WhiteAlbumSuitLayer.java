package rotp.addons.whitealbum.client;

import java.util.List;

import rotp.core.client.firstperson.FirstPersonModelLayer;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.whitealbum.WhiteAlbumRaisedPart;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

public final class WhiteAlbumSuitLayer<
        T extends LivingEntity,
        M extends HumanoidModel<T>> extends RenderLayer<T, M>
        implements FirstPersonModelLayer {
    private final WhiteAlbumWearableModel<T> suitModel;
    private final WhiteAlbumRaisedModel<T> raisedModel;
    private final ResourceLocation texture;

    public WhiteAlbumSuitLayer(
            RenderLayerParent<T, M> parent,
            WhiteAlbumWearableModel<T> suitModel,
            boolean slim) {
        super(parent);
        this.suitModel = suitModel;
        this.raisedModel = new WhiteAlbumRaisedModel<>(slim);
        this.texture = slim
                ? WhiteAlbumVisuals.SUIT_SLIM
                : WhiteAlbumVisuals.SUIT_DEFAULT;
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
                WhiteAlbumVisuals.resolve(
                        entity, partialTick);
        if (state == null) {
            return;
        }
        WhiteAlbumVisuals.prepareThirdPerson(
                suitModel,
                getParentModel());
        if (WhiteAlbumRaisedPart.isArmored(entity, EquipmentSlot.LEGS)) {
            // Leggings lie 0.4 off the leg, the suit's outer trousers 0.45: they would come through.
            suitModel.rightPants.visible = false;
            suitModel.leftPants.visible = false;
        }
        ResourceLocation sheet = WhiteAlbumVisuals.resolveTexture(
                state.controller(), texture);
        WhiteAlbumVisuals.renderModel(
                poseStack,
                buffer,
                packedLight,
                entity,
                state.controller(),
                suitModel,
                sheet,
                state.context());
        WhiteAlbumVisuals.prepareThirdPerson(
                raisedModel,
                getParentModel());
        WhiteAlbumVisuals.renderRaised(
                poseStack,
                buffer,
                packedLight,
                entity,
                raisedModel,
                sheet,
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
        WhiteAlbumFirstPersonSleeve.show();
        WhiteAlbumVisuals.RenderState state =
                WhiteAlbumVisuals.resolveSuitArm(
                        entity, partialTick);
        if (state == null) {
            return;
        }
        ResourceLocation sheet = WhiteAlbumVisuals.resolveTexture(
                state.controller(), texture);
        for (PlayerModel<?> model : List.of(suitModel, raisedModel)) {
            WhiteAlbumVisuals.renderFirstPersonArm(
                    side,
                    poseStack,
                    buffer,
                    light,
                    entity,
                    entityRenderer,
                    model,
                    sheet,
                    state.context());
        }
    }
}
