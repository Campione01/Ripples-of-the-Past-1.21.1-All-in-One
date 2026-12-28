package rotp.addons.thefool.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.thefool.entity.SandSpikeEntity;

/** The donor's spike: five stacked sand boxes, 12 to 2.4 wide, rising over 8 ticks and sinking from tick 18 to 24. */
public final class SandSpikeRenderer extends EntityRenderer<SandSpikeEntity> {
    private static final ResourceLocation TEX = ResourceLocation.withDefaultNamespace("textures/block/sand.png");
    private final ModelPart layers;

    public SandSpikeRenderer(EntityRendererProvider.Context context) {
        super(context);
        MeshDefinition mesh = new MeshDefinition();
        for (int i = 0; i < 5; i++) {
            float size = 12.0F - i * 2.4F;
            mesh.getRoot().addOrReplaceChild("layer" + i, CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-size / 2.0F, -(i + 1) * 5.0F, -size / 2.0F, size, 5.0F, size), PartPose.ZERO);
        }
        layers = LayerDefinition.create(mesh, 16, 16).bakeRoot();
    }

    @Override
    public void render(SandSpikeEntity e, float yaw, float partialTick, PoseStack ms, MultiBufferSource buf, int light) {
        float rise = Math.min((e.tickCount + partialTick) / SandSpikeEntity.WARMUP, 1.0F);
        if (e.tickCount > 18) {
            rise *= Math.max((SandSpikeEntity.LIFETIME - e.tickCount) / 6.0F, 0.0F);
        }
        ms.pushPose();
        ms.scale(e.getSize(), -e.getSize(), -e.getSize());
        ms.translate(0.0, -0.02 - (1.0F - rise) * 1.4, 0.0);
        VertexConsumer vb = buf.getBuffer(RenderType.entityCutoutNoCull(TEX));
        layers.render(ms, vb, light, OverlayTexture.NO_OVERLAY);
        ms.popPose();
        super.render(e, yaw, partialTick, ms, buf, light);
    }

    @Override
    public ResourceLocation getTextureLocation(SandSpikeEntity entity) {
        return TEX;
    }
}
