package rotp.addons.tusk.client.act1;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.tusk.TuskAddon;

public final class Act2DrillAura {
    private static final ResourceLocation[] FRAMES = new ResourceLocation[11];
    private final ModelPart root;

    static {
        for (int i = 0; i < FRAMES.length; i++) {
            FRAMES[i] = TuskAddon.id("textures/reference/drill_spin_" + (i + 1) + ".png");
        }
    }

    public Act2DrillAura() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("bb_main",
                CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -6.0F, -3.0F, 6.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 24.0F, 0.0F));
        root = LayerDefinition.create(mesh, 32, 32).bakeRoot();
    }

    public void render(PoseStack stack, MultiBufferSource buffers, float ticks) {
        root.render(stack, buffers.getBuffer(RenderType.entityTranslucent(FRAMES[Math.floorMod((int) ticks, 11)])),
                0xF000F0, OverlayTexture.NO_OVERLAY, NailColors.BLUE);
    }
}
