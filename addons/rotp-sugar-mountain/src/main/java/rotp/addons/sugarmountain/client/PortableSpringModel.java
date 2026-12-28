package rotp.addons.sugarmountain.client;

import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import rotp.addons.sugarmountain.SugarMountainAddon;

final class PortableSpringModel {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(SugarMountainAddon.id("portable_spring"), "main");

    private PortableSpringModel() {}

    static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("bed", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-5.0F, -1.0F, -5.0F, 10.0F, 1.0F, 10.0F)
                .texOffs(0, 11).addBox(-7.0F, -2.0F, -7.0F, 14.0F, 2.0F, 2.0F)
                .texOffs(32, 11).addBox(-7.0F, -2.0F, 5.0F, 14.0F, 2.0F, 2.0F)
                .texOffs(0, 15).addBox(-7.0F, -2.0F, -5.0F, 2.0F, 2.0F, 10.0F)
                .texOffs(24, 15).addBox(5.0F, -2.0F, -5.0F, 2.0F, 2.0F, 10.0F)
                .texOffs(48, 15).addBox(-1.0F, -10.0F, 2.0F, 2.0F, 8.0F, 2.0F)
                .texOffs(0, 27).addBox(-3.0F, -8.0F, 2.15F, 7.0F, 1.0F, 1.0F)
                .texOffs(16, 27).addBox(-3.0F, -2.0F, 2.0F, 6.0F, 1.0F, 2.0F)
                .texOffs(32, 27).addBox(-0.5F, -2.0F, -1.0F, 1.0F, 1.0F, 3.0F),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        root.addOrReplaceChild("leaves", CubeListBuilder.create()
                .texOffs(40, 27).addBox(-4.5F, -2.5F, -1.6F, 3.0F, 3.0F, 3.0F)
                .texOffs(52, 27).addBox(1.5F, -4.0F, -1.5F, 3.0F, 3.0F, 3.0F)
                .texOffs(0, 33).addBox(-2.5F, -5.5F, -2.5F, 5.0F, 3.0F, 5.0F)
                .texOffs(20, 33).addBox(2.7F, -1.4F, -1.25F, 1.0F, 2.0F, 1.0F),
                PartPose.offset(0.0F, -7.0F, 3.0F));
        root.addOrReplaceChild("ripple", CubeListBuilder.create()
                .texOffs(24, 33).addBox(-3.0F, 0.0F, -3.0F, 3.0F, 1.0F, 1.0F)
                .texOffs(32, 33).addBox(1.0F, 0.0F, -2.0F, 2.0F, 1.0F, 1.0F),
                PartPose.offset(0.0F, -1.1F, 0.0F));
        return LayerDefinition.create(mesh, 64, 64);
    }
}
