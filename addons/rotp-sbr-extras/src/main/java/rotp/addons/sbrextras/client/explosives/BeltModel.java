package rotp.addons.sbrextras.client.explosives;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.sbrextras.ExtrasAddon;

/** A waist-centred ring. The wearer supplies its torso transform and scale. */
public final class BeltModel {
    public static final ResourceLocation TEXTURE = ExtrasAddon.id("textures/item/layer/kamikaze_belt.png");

    private BeltModel() {}

    public static ModelPart create() {
        MeshDefinition mesh = new MeshDefinition();
        // One texel per unit. Four thin strips leave the waist open.
        CubeListBuilder belt = CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4.75F, -1, -2.75F, 9.5F, 2, 0.5F)
                .texOffs(0, 0).addBox(-4.75F, -1, 2.25F, 9.5F, 2, 0.5F)
                .texOffs(21, 0).addBox(-4.75F, -1, -2.25F, 0.5F, 2, 4.5F)
                .texOffs(21, 0).addBox(4.25F, -1, -2.25F, 0.5F, 2, 4.5F)
                .texOffs(0, 4).addBox(-4.2F, -2, -3.5F, 3, 4, 1)
                .texOffs(0, 4).addBox(1.2F, -2, -3.5F, 3, 4, 1)
                .texOffs(0, 4).addBox(-4.2F, -2, 2.5F, 3, 4, 1)
                .texOffs(0, 4).addBox(1.2F, -2, 2.5F, 3, 4, 1)
                .texOffs(10, 4).addBox(-1, -1.25F, -3.35F, 2, 2.5F, 0.85F);
        mesh.getRoot().addOrReplaceChild("belt", belt, PartPose.ZERO);
        return LayerDefinition.create(mesh, 32, 16).bakeRoot().getChild("belt");
    }
}
