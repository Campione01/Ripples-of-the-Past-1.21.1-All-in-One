package rotp.addons.chocolatedisco.hazard;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayerLocation;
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
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

public final class HazardClient {
    private static final ModelLayerLocation NAIL_LAYER =
            new ModelLayerLocation(HazardDrop.IRON_NAIL.getId(), "main");

    private HazardClient() {}

    public static void register(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterLayerDefinitions event) ->
                event.registerLayerDefinition(NAIL_LAYER, HazardClient::nailLayer));
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(HazardDrop.IRON_NAIL.get(), NailRenderer::new));
    }

    private static LayerDefinition nailLayer() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-1.5F, -1.5F, -3.5F, 3, 3, 1), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("shaft", CubeListBuilder.create().texOffs(0, 4)
                .addBox(-0.5F, -0.5F, -2.5F, 1, 1, 5), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("point", CubeListBuilder.create().texOffs(2, 11)
                .addBox(-0.25F, -0.25F, 2.5F, 0.5F, 0.5F, 1), PartPose.ZERO);
        return LayerDefinition.create(mesh, 16, 16);
    }

    private static final class NailRenderer extends EntityRenderer<IronNail> {
        private static final ResourceLocation IRON =
                ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");
        private final ModelPart model;

        private NailRenderer(EntityRendererProvider.Context context) {
            super(context);
            model = context.bakeLayer(NAIL_LAYER);
        }

        @Override
        public ResourceLocation getTextureLocation(IronNail nail) {
            return IRON;
        }

        @Override
        public void render(IronNail nail, float yaw, float partialTick, PoseStack pose,
                MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.translate(0, nail.getBbHeight() * 0.5F, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, nail.yRotO, nail.getYRot())));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.rotLerp(partialTick, nail.xRotO, nail.getXRot())));
            var vertices = buffers.getBuffer(RenderType.entityCutout(IRON));
            model.getChild("head").render(pose, vertices, light, OverlayTexture.NO_OVERLAY, 0xFF91A1BE);
            model.getChild("shaft").render(pose, vertices, light, OverlayTexture.NO_OVERLAY, 0xFFCEDFF5);
            model.getChild("point").render(pose, vertices, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            pose.popPose();
            super.render(nail, yaw, partialTick, pose, buffers, light);
        }
    }
}
