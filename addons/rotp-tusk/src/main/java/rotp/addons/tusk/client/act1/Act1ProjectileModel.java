package rotp.addons.tusk.client.act1;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

public final class Act1ProjectileModel {
    public static LayerDefinition createLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition nail1 = partdefinition.addOrReplaceChild(
            "nail1",
            CubeListBuilder.create().texOffs(-2, 2).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)),
            PartPose.offset(0.0F, 24.0F, 0.0F)
        );
        PartDefinition nail2 = partdefinition.addOrReplaceChild(
            "nail2",
            CubeListBuilder.create().texOffs(-2, 0).addBox(-1.0F, -0.5F, -1.0F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)),
            PartPose.offset(0.0F, 24.0F, 0.0F)
        );
        PartDefinition act_2 = partdefinition.addOrReplaceChild("act_2", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
        PartDefinition nail2_2 = act_2.addOrReplaceChild("nail2_2", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, -0.5F, -0.5F, 0.0F, 1.5708F, 0.0F));
        PartDefinition cube_r2 = nail2_2.addOrReplaceChild(
            "cube_r2",
            CubeListBuilder.create().texOffs(-3, 4).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)),
            PartPose.offsetAndRotation(-0.5F, 0.0F, 0.0F, 0.0F, 0.0F, -1.5708F)
        );
        PartDefinition nail2_3 = act_2.addOrReplaceChild("nail2_3", CubeListBuilder.create(), PartPose.offset(0.0F, -0.5F, 1.5F));
        PartDefinition cube_r3 = nail2_3.addOrReplaceChild(
            "cube_r3",
            CubeListBuilder.create().texOffs(-3, 10).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)),
            PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, -1.5708F, 0.0F, -1.5708F)
        );
        return LayerDefinition.create(meshdefinition, 16, 16);
    }
}
