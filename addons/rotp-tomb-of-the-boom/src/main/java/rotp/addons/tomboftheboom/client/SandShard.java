package rotp.addons.tomboftheboom.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;

/** Four stepped, square sections. Local +Z points from the embedded root to the needle tip. */
final class SandShard {
    static final ResourceLocation TEXTURE = TombOfTheBoomAddon.id("textures/entity/spike.png");
    static final RenderType MATERIAL = RenderType.entityCutout(TEXTURE);
    private final ModelPart shaft;
    private final ModelPart dryTip;
    private final ModelPart bloodTip;

    SandShard() {
        // Two texels per unit. The last two boxes have distinct dry and stained UV islands.
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("iron_spike", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3, -3, 0, 6, 6, 4)
                .texOffs(0, 10).addBox(-2.5F, -2.5F, 4, 5, 5, 4), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("tip", tip(0), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("blood_tip", tip(16), PartPose.ZERO);
        ModelPart model = LayerDefinition.create(mesh, 32, 32).bakeRoot();
        shaft = model.getChild("iron_spike");
        dryTip = model.getChild("tip");
        bloodTip = model.getChild("blood_tip");
    }

    private static CubeListBuilder tip(int u) {
        return CubeListBuilder.create()
                .texOffs(u, 19).addBox(-1.5F, -1.5F, 8, 3, 3, 4)
                .texOffs(u, 26).addBox(-1, -1, 12, 2, 2, 4);
    }

    void render(PoseStack poses, VertexConsumer vertices, int light) {
        render(poses, vertices, light, false);
    }

    void render(PoseStack poses, VertexConsumer vertices, int light, boolean bloodLaced) {
        poses.pushPose();
        poses.mulPose(Axis.ZP.rotationDegrees(45.0F));
        poses.scale(0.5F, 0.5F, 0.5F);
        shaft.render(poses, vertices, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
        (bloodLaced ? bloodTip : dryTip).render(poses, vertices, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
        poses.popPose();
    }
}
