package rotp.addons.sugarmountain.client;

import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import rotp.addons.sugarmountain.SugarMountainAddon;

final class GuardianModel {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(SugarMountainAddon.id("guardian"), "main");

    private GuardianModel() {}

    static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3.0F, -18.0F, -2.0F, 6.0F, 6.0F, 4.0F)
                .texOffs(20, 0).addBox(-3.5F, -13.0F, -2.5F, 7.0F, 2.0F, 5.0F)
                .texOffs(44, 0).addBox(-4.0F, -11.25F, -3.0F, 8.0F, 3.0F, 6.0F)
                .texOffs(72, 0).addBox(-4.0F, -8.25F, -3.0F, 8.0F, 1.0F, 6.0F)
                .texOffs(100, 0).addBox(-3.0F, -18.65F, -2.5F, 6.0F, 2.0F, 5.0F)
                .texOffs(0, 10).addBox(-2.0F, -17.95F, -2.69F, 4.0F, 5.0F, 1.0F),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(10, 10).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 6.0F, 3.0F)
                .texOffs(22, 10).addBox(-1.5F, 6.0F, -2.35F, 3.0F, 3.0F, 4.0F),
                PartPose.offset(-1.75F, -9.0F, 0.0F));
        PartDefinition right = root.addOrReplaceChild("right", CubeListBuilder.create()
                .texOffs(36, 10).addBox(-1.5F, -0.75F, -1.5F, 3.0F, 5.0F, 3.0F),
                PartPose.offset(-4.5F, -16.8F, 0.0F));
        right.addOrReplaceChild("forearm", CubeListBuilder.create()
                .texOffs(48, 10).addBox(-1.48F, -1.0F, -1.53F, 3.0F, 5.0F, 3.0F)
                .texOffs(60, 10).addBox(-1.0F, 3.5F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(0.0F, 4.0F, 0.0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(68, 10).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 6.0F, 3.0F)
                .texOffs(80, 10).addBox(-1.5F, 6.0F, -2.35F, 3.0F, 3.0F, 4.0F),
                PartPose.offset(1.75F, -9.0F, 0.0F));
        PartDefinition left = root.addOrReplaceChild("left", CubeListBuilder.create()
                .texOffs(94, 10).addBox(-1.5F, -0.75F, -1.5F, 3.0F, 5.0F, 3.0F),
                PartPose.offset(4.5F, -16.8F, 0.0F));
        left.addOrReplaceChild("forearm", CubeListBuilder.create()
                .texOffs(106, 10).addBox(-1.48F, -1.0F, -1.53F, 3.0F, 5.0F, 3.0F)
                .texOffs(118, 10).addBox(-1.0F, 3.5F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(0.0F, 4.0F, 0.0F));
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 19).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F)
                .texOffs(32, 19).addBox(-3.98F, -6.9F, 1.58F, 8.0F, 13.0F, 3.0F)
                .texOffs(54, 19).addBox(-5.12F, -7.5F, -4.24F, 2.0F, 7.0F, 7.0F)
                .texOffs(72, 19).addBox(3.12F, -7.5F, -4.24F, 2.0F, 7.0F, 7.0F)
                .texOffs(90, 19).addBox(-4.0F, -7.96F, -4.39F, 8.0F, 3.0F, 1.0F)
                .texOffs(0, 35).addBox(-4.51F, -9.5F, -4.65F, 9.0F, 3.0F, 9.0F)
                .texOffs(36, 35).addBox(-5.34F, -7.89F, -2.74F, 1.0F, 7.0F, 7.0F)
                .texOffs(52, 35).addBox(4.34F, -7.89F, -2.74F, 1.0F, 7.0F, 7.0F)
                .texOffs(68, 35).addBox(-4.5F, -8.58F, 3.07F, 9.0F, 9.0F, 2.0F),
                PartPose.offset(0.0F, -18.4F, 0.0F));
        return LayerDefinition.create(mesh, 128, 128);
    }
}
