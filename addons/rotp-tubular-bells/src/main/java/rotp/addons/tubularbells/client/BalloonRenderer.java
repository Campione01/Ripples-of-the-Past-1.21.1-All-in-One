package rotp.addons.tubularbells.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.tubularbells.BalloonEntity;
import rotp.addons.tubularbells.BalloonForm;
import rotp.addons.tubularbells.TubularBellsAddon;

@EventBusSubscriber(modid = TubularBellsAddon.MOD_ID, value = Dist.CLIENT)
public final class BalloonRenderer extends EntityRenderer<BalloonEntity> {
    private static final ResourceLocation TEXTURE = TubularBellsAddon.id("textures/entity/metal_balloon.png");
    private static final float UNIT = 1.0F / 32.0F;

    public BalloonRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TubularBellsAddon.BALLOON.get(), BalloonRenderer::new);
    }

    @Override
    public void render(BalloonEntity entity, float yaw, float partialTick, PoseStack poses,
            MultiBufferSource buffers, int light) {
        if (!entity.isInvisible()) {
            poses.pushPose();
            try {
                BalloonForm form = entity.form();
                float time = entity.tickCount + partialTick + (entity.getId() & 15) * 1.7F;
                poses.translate(0, entity.getBbHeight() * 0.5, 0);
                poses.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
                poses.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partialTick, entity.xRotO, entity.getXRot())));
                boolean reverting = entity.reverting();
                poses.scale(UNIT, UNIT, UNIT);
                if (reverting) {
                    // Rebuild directly from the synchronized countdown, even for a late observer.
                    float snap = Mth.clamp((entity.revertTicks() - partialTick) / 5.0F, 0, 1);
                    poses.scale(1, 1 + 0.25F * snap * snap, 1);
                } else {
                    animate(poses, form, time);
                }
                BalloonModel.forState(form, reverting, entity.material()).draw(poses,
                        buffers.getBuffer(RenderType.entityCutout(TEXTURE)), light, time);
            } finally {
                poses.popPose();
            }
        }
        super.render(entity, yaw, partialTick, poses, buffers, light);
    }

    private static void animate(PoseStack poses, BalloonForm form, float time) {
        float breath = Mth.sin(time * 0.19F);
        switch (form) {
            case DOG, SWAN -> {
                poses.translate(0, 0.48F * breath, 0);
                poses.mulPose(Axis.ZP.rotationDegrees(3 * Mth.sin(time * 0.13F)));
            }
            case SPIKE -> {
                poses.mulPose(Axis.YP.rotationDegrees(time * 2.5F));
                poses.mulPose(Axis.ZP.rotationDegrees(5 * breath));
            }
            case PLATE -> {
                poses.translate(0, 0.35F * breath, 0);
                poses.mulPose(Axis.XP.rotationDegrees(1.5F * Mth.sin(time * 0.14F)));
            }
            case CUSHION -> poses.scale(1, 1, 1 + 0.045F * breath);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(BalloonEntity entity) {
        return TEXTURE;
    }
}
