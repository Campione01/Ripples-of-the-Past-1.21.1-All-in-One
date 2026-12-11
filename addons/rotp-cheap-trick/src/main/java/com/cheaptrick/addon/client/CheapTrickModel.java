package com.cheaptrick.addon.client;

import com.cheaptrick.addon.CheapTrickAddon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

public final class CheapTrickModel extends Model {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(CheapTrickAddon.MOD_ID, "cheap_trick"), "main");

    private final ModelPart root;
    private final ModelPart head;

    public CheapTrickModel(ModelPart root) {
        super(RenderType::entityCutoutNoCull);
        this.root = root;
        this.head = root.getChild("head");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(12, 11).addBox(-3.0F, 3.0F, 2.0F, 6.0F, 8.0F, 3.0F, new CubeDeformation(0.0F))
                .texOffs(30, 11).addBox(-2.5F, 11.0F, 2.0F, 5.0F, 2.0F, 3.0F, new CubeDeformation(0.0F))
                .texOffs(0, 22).addBox(-3.5F, 10.5F, 2.0F, 7.0F, 2.0F, 5.0F, new CubeDeformation(0.0F))
                .texOffs(58, 29).addBox(3.0F, 3.0F, 4.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(24, 22).addBox(-3.0F, 12.0F, 6.3F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(24, 22).addBox(-1.0F, 12.0F, 6.3F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(24, 22).addBox(1.0F, 12.0F, 6.3F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(24, 22).addBox(2.0F, 12.0F, 6.3F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(24, 22).addBox(-3.5F, 12.0F, 2.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(24, 22).addBox(-3.5F, 12.0F, 4.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(24, 22).addBox(2.5F, 12.0F, 2.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(24, 22).addBox(2.5F, 12.0F, 4.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)),
                PartPose.offset(6.57F, -6.14F, 1.43F));

        // The donor's arm segments are siblings under the body, not a nested chain.
        body.addOrReplaceChild("armR", upperArm(), PartPose.offsetAndRotation(1.43F, 8.71F, 3.57F, -0.06F, 0.0F, -2.21F));
        body.addOrReplaceChild("armRFore", foreArm(), PartPose.offsetAndRotation(5.42F, 5.72F, 3.29F, -0.39F, 0.0F, 2.81F));
        addFingers(body.addOrReplaceChild("armRHand", hand(),
                PartPose.offsetAndRotation(4.21F, 2.22F, 1.77F, -1.21F, 0.0F, -0.0F)), "armRF");

        body.addOrReplaceChild("armL", upperArm(), PartPose.offsetAndRotation(-2.86F, 8.71F, 3.57F, 0.0F, 0.0F, 1.68F));
        body.addOrReplaceChild("armLFore", foreArm(), PartPose.offsetAndRotation(-7.83F, 8.19F, 3.57F, -0.15F, 0.0F, 1.72F));
        addFingers(body.addOrReplaceChild("armLHand", hand(),
                PartPose.offsetAndRotation(-11.74F, 7.61F, 2.99F, -0.35F, 0.0F, 2.68F)), "armLF");

        addLeg(body, "legR", PartPose.offsetAndRotation(2.2F, 12.0F, 3.8F, 0.0F, 0.0F, 0.15F));
        addLeg(body, "legL", PartPose.offsetAndRotation(-2.2F, 12.0F, 3.8F, 0.0F, 0.0F, -0.15F));

        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3.0F, -3.0F, -2.5F, 6.0F, 6.0F, 5.0F, new CubeDeformation(0.8F))
                .texOffs(22, 0).addBox(-3.0F, 0.0F, -4.5F, 6.0F, 3.0F, 2.0F, new CubeDeformation(0.8F))
                .texOffs(38, 0).addBox(3.0F, -0.5F, -2.0F, 1.0F, 3.0F, 3.0F, new CubeDeformation(0.8F))
                .texOffs(46, 0).addBox(-1.5F, -3.6F, -1.5F, 3.0F, 1.0F, 3.0F, new CubeDeformation(0.5F)),
                PartPose.offsetAndRotation(7.71F, -6.86F, 6.0F, 0.0F, 0.0F, 0.3F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    private static CubeListBuilder upperArm() {
        return CubeListBuilder.create()
                .texOffs(44, 22).addBox(-1.5F, -1.5F, -1.5F, 3.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
                .texOffs(28, 22).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 5.0F, 2.0F, new CubeDeformation(0.0F));
    }

    private static CubeListBuilder foreArm() {
        return CubeListBuilder.create()
                .texOffs(44, 22).addBox(-1.5F, -1.5F, -1.5F, 3.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
                .texOffs(36, 22).addBox(-1.0F, 1.0F, -1.0F, 2.0F, 4.0F, 2.0F, new CubeDeformation(0.0F));
    }

    private static CubeListBuilder hand() {
        return CubeListBuilder.create()
                .texOffs(20, 29).addBox(-1.5F, -1.0F, -1.5F, 3.0F, 1.0F, 3.0F, new CubeDeformation(0.0F))
                .texOffs(0, 29).addBox(-2.0F, 0.0F, -1.0F, 4.0F, 2.0F, 2.0F, new CubeDeformation(0.0F));
    }

    private static void addFingers(PartDefinition hand, String prefix) {
        hand.addOrReplaceChild(prefix + "0", finger(), PartPose.offsetAndRotation(-1.5F, 2.0F, 0.0F, 0.0F, 0.0F, 0.3F));
        hand.addOrReplaceChild(prefix + "1", finger(), PartPose.offsetAndRotation(-0.5F, 2.0F, 0.0F, 0.0F, 0.0F, 0.1F));
        hand.addOrReplaceChild(prefix + "2", finger(), PartPose.offsetAndRotation(0.5F, 2.0F, 0.0F, 0.0F, 0.0F, -0.1F));
        hand.addOrReplaceChild(prefix + "3", finger(), PartPose.offsetAndRotation(1.5F, 2.0F, 0.0F, 0.0F, 0.0F, -0.3F));
    }

    private static CubeListBuilder finger() {
        return CubeListBuilder.create()
                .texOffs(12, 29).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F))
                .texOffs(16, 29).addBox(-0.5F, 3.0F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(0.3F));
    }

    private static void addLeg(PartDefinition body, String name, PartPose pose) {
        PartDefinition leg = body.addOrReplaceChild(name, CubeListBuilder.create()
                .texOffs(32, 29).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 4.0F, 2.0F, new CubeDeformation(0.0F)), pose);
        PartDefinition shin = leg.addOrReplaceChild(name + "Shin", CubeListBuilder.create()
                .texOffs(44, 22).addBox(-1.5F, -1.5F, -1.5F, 3.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
                .texOffs(40, 29).addBox(-1.0F, 0.5F, -1.0F, 2.0F, 4.0F, 2.0F, new CubeDeformation(0.0F)),
                PartPose.offset(0.0F, 4.0F, 0.0F));
        shin.addOrReplaceChild(name + "Foot", CubeListBuilder.create()
                .texOffs(48, 29).addBox(-1.0F, -1.0F, 0.0F, 2.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)),
                PartPose.offset(0.0F, 4.0F, 0.0F));
    }

    public void animate(float ageInTicks) {
        this.head.xRot = (float) Math.sin(ageInTicks * 0.08F) * 0.04F;
        this.head.zRot = (float) Math.sin(ageInTicks * 0.05F + 1.0F) * 0.03F;
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay, int color) {
        this.root.render(poseStack, buffer, packedLight, packedOverlay, color);
    }
}
