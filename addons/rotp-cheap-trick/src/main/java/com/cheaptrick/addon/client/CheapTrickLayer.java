package com.cheaptrick.addon.client;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.net.ClientState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.client.render.BodyJoints;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityrender.HiddenModelPartsUtil;
import rotp.core.client.entityrender.entities.SimpleEntityModel;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Cheap Trick on its host's back: the skin's model (the EchoesTeam 1.21.1 model on the default skin) in the host's body frame,
 * where its author placed it behind a player standing at the origin, with the skin's idle. A skin without a model of its
 * own falls back to the 1.16 donor's model.
 */
public final class CheapTrickLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    static final ResourceLocation STAND = CheapTrickAddon.id("cheap_trick");
    private static final ResourceLocation TEXTURE = CheapTrickAddon.id("textures/entity/cheap_trick.png");
    private static final ActionAnimIdentifier IDLE = ActionAnimIdentifier.getOrCreate("idle", true);
    private static final float DONOR_SCALE = 0.7F;
    private static final float ARMOR_STANDOFF = 0.0625F;
    private static final float PLAYER_HEIGHT = 1.8F;
    /** Half a player's body depth: the back the author's model sits on. */
    private static final float PLAYER_BACK = 2.0F / 16;
    /** The baked model's origin is a player's feet, 24 units under the model's zero. */
    private static final float FEET = 1.5F;

    private final CheapTrickModel donorModel;

    public CheapTrickLayer(RenderLayerParent<T, M> renderer,
            CheapTrickModel donorModel) {
        super(renderer);
        this.donorModel = donorModel;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, T host,
            float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
            float headPitch) {
        if (!CheapTrickConfig.visualModel() || !ClientState.isCarrier(host.getUUID())
                || host.isInvisible() || host.isSpectator()) {
            return;
        }
        StandSkin skin = skinOf(host);
        SimpleEntityModel<LivingEntity> model = skin != null ? skin.getModel(STAND, CheapTrickLayer::bake) : null;
        poseStack.pushPose();
        try {
            if (model != null) {
                place(poseStack, host, 1.0F);
                pose(model, skin, ageInTicks, netHeadYaw, headPitch);
                ResourceLocation texture = skin.getTexture(TEXTURE);
                model.renderToBuffer(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(texture)), packedLight,
                        OverlayTexture.NO_OVERLAY);
            }
            else {
                renderDonor(poseStack, buffer, packedLight, host, ageInTicks);
            }
        }
        finally {
            poseStack.popPose();
        }
    }

    @Nullable
    private static StandSkin skinOf(LivingEntity host) {
        StandSkinsLoader loader = StandSkinsLoader.getInstance();
        if (loader == null) {
            return null;
        }
        // A carrier whose Stand slot holds the mirror shows the skin picked for it; anyone else, the default skin.
        StandSkin skin = host instanceof Player ? loader.getSkin(StandPower.get(host)) : null;
        return skin != null && STAND.equals(skin.standTypeId) ? skin : loader.getDefaultSkin(STAND);
    }

    private static SimpleEntityModel<LivingEntity> bake(LayerDefinition layer) {
        var model = new SimpleEntityModel<LivingEntity>(layer.bakeRoot());
        ((Model_1_21_2plus) model).jojo_ripples$initRoot(model.root());
        HiddenModelPartsUtil.initHiddenParts(model);
        return model;
    }

    private static void pose(SimpleEntityModel<LivingEntity> model, StandSkin skin, float ageInTicks, float netHeadYaw,
            float headPitch) {
        // A skin caches its baked model across hosts. Reset every joint and all clip-only parts before reuse.
        ((Model_1_21_2plus) model).jojo_ripples$allParts().forEach(ModelPart::resetPose);
        HiddenModelPartsUtil.reset(model);
        RotpAnimDefinition idle = skin.getStandAnimation(set -> set.getNamedAnim(IDLE));
        if (idle != null) {
            var frame = idle.calcAnimPose(AnimMolangVariables.set(headPitch, netHeadYaw, 0), null,
                    idle.getAnimTime(ageInTicks), 1);
            RotpAnimDefinition.animate(model, frame);
        }
    }

    /**
     * Into the host's body frame: a humanoid's body part (so it bends with a crouch), held off a chest plate; any other
     * host scaled to a player of its height with the author's back on its own.
     */
    private void place(PoseStack poseStack, T host, float modelScale) {
        if (getParentModel() instanceof HumanoidModel<?> humanoid) {
            BodyJoints.toChest(humanoid, poseStack);
            humanoid.body.translateAndRotate(poseStack);
            float standoff = host.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? 0.0F : ARMOR_STANDOFF;
            poseStack.translate(0.0, 0.0, standoff);
        }
        else {
            // LivingEntityRenderer has already applied body yaw and the entity's scale.
            float height = host.getBbHeight() / host.getScale();
            float scale = height / PLAYER_HEIGHT;
            float rear = host.getBbWidth() / host.getScale() / 2;
            poseStack.translate(0, FEET - FEET * scale, rear - PLAYER_BACK * modelScale * scale);
            poseStack.scale(scale, scale, scale);
        }
    }

    private void renderDonor(PoseStack poseStack, MultiBufferSource buffer, int packedLight, T host, float ageInTicks) {
        if (getParentModel() instanceof HumanoidModel<?>) {
            place(poseStack, host, DONOR_SCALE);
        }
        else {
            // The donor's model hangs from the neck, not from the feet.
            float height = host.getBbHeight() / host.getScale();
            float scale = height / PLAYER_HEIGHT;
            float rear = host.getBbWidth() / host.getScale() / 2;
            poseStack.translate(0, FEET - height * 0.8F, rear - PLAYER_BACK * DONOR_SCALE * scale);
            poseStack.scale(scale, scale, scale);
        }
        poseStack.scale(DONOR_SCALE, DONOR_SCALE, DONOR_SCALE);
        this.donorModel.animate(ageInTicks);
        VertexConsumer vertices = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        this.donorModel.renderToBuffer(poseStack, vertices, packedLight, OverlayTexture.NO_OVERLAY);
    }
}
