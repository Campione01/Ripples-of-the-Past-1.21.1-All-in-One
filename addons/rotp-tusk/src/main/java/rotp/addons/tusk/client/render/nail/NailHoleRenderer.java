package rotp.addons.tusk.client.render.nail;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.hole.Act3HoleClient;
import rotp.addons.tusk.entity.NailHoleEntity;

/** The hole itself is drawn by its nail_hole and hole_vortex particles; this draws the selection frame (0.8.0). */
public final class NailHoleRenderer extends EntityRenderer<NailHoleEntity> {
    private static final ResourceLocation OUTLINE = TuskAddon.id("textures/reference/tusk_hole_outline.png");
    private static final ResourceLocation[] TEXTURES = new ResourceLocation[4];
    private final ModelPart outline;

    static {
        for (int i = 0; i < TEXTURES.length; i++) {
            TEXTURES[i] = TuskAddon.id("textures/reference/tusk_hole_" + (i + 1) + ".png");
        }
    }

    public NailHoleRenderer(EntityRendererProvider.Context context) {
        super(context);
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition hat = root.addOrReplaceChild("hat",
                CubeListBuilder.create().texOffs(0, 6).addBox(-3.0F, -2.0F, -1.0F, 6.0F, 2.0F, 2.0F),
                PartPose.offset(0.0F, 24.0F, 0.0F));
        hat.addOrReplaceChild("cube_r1", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-2.0F, -2.0F, -2.0F, 4.0F, 2.0F, 4.0F)
                .texOffs(0, 10).addBox(-3.0F, -2.0F, -1.0F, 6.0F, 2.0F, 2.0F),
                PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.5708F, 0.0F));
        outline = LayerDefinition.create(mesh, 16, 16).bakeRoot().getChild("hat");
    }

    @Override
    public ResourceLocation getTextureLocation(NailHoleEntity hole) {
        return TEXTURES[hole.tickCount / 2 % 4];
    }

    @Override
    public void render(NailHoleEntity hole, float yaw, float partial, PoseStack stack, MultiBufferSource buffers,
            int light) {
        if (Act3HoleClient.selected(hole)) {
            stack.pushPose();
            stack.mulPose(hole.getSurfaceNormal().getRotation());
            float width = hole.visualWidth(partial);
            stack.scale(width, 0.3F, width);
            stack.translate(0.0, -1.34, 0.0);
            // 0.8.0 draws the frame fully transparent: it only gives the entity a box for the glowing outline.
            outline.render(stack, buffers.getBuffer(RenderType.entityTranslucentCull(OUTLINE)), light,
                    OverlayTexture.NO_OVERLAY, 0x00FFFFFF);
            stack.popPose();
        }
        super.render(hole, yaw, partial, stack, buffers, light);
    }
}
