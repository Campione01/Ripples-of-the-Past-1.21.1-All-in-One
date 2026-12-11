package rotp.addons.bnrwk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.RenderType;
import rotp.addons.bnrwk.BnrwkAddon;
import rotp.addons.bnrwk.entity.ClockBombEntity;

/** The donor's 32x32 ClockBombModel: pin, face and the hand on the face. */
public final class ClockBombModel extends EntityModel<ClockBombEntity> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(BnrwkAddon.id("clock_bomb"), "main");

    private final ModelPart pin;
    private final ModelPart face;
    private final ModelPart hand;

    public ClockBombModel(ModelPart root) {
        super(RenderType::entityCutoutNoCull);
        this.pin = root.getChild("pin");
        this.face = root.getChild("face");
        this.hand = face.getChild("hand");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("pin", CubeListBuilder.create().texOffs(0, 8)
                .addBox(-0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F), PartPose.ZERO);
        PartDefinition face = root.addOrReplaceChild("face", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-3.0F, -1.0F, -3.0F, 6.0F, 1.0F, 6.0F), PartPose.ZERO);
        face.addOrReplaceChild("hand", CubeListBuilder.create().texOffs(0, 16)
                .addBox(-0.5F, -0.3F, -2.5F, 1.0F, 0.3F, 3.0F), PartPose.offset(0.0F, -1.0F, 0.0F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public void setBombPose(float spring, float time) {
        pin.visible = spring > 0.02F;
        pin.y = (1.0F - spring) * 5.0F;
        face.y = -5.0F * spring;
        hand.yRot = time * (0.15F + 0.6F * spring);
    }

    @Override
    public void setupAnim(ClockBombEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch) {}

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int light, int overlay, int color) {
        pin.render(poseStack, buffer, light, overlay, color);
        face.render(poseStack, buffer, light, overlay, color);
    }
}
