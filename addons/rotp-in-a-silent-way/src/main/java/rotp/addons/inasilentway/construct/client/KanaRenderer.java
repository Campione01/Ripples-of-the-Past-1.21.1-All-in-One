package rotp.addons.inasilentway.construct.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundKind;
import rotp.addons.inasilentway.construct.ConstructAbilities;
import rotp.addons.inasilentway.construct.KanaConstruct;
import rotp.addons.inasilentway.construct.SoundHomunculus;

@EventBusSubscriber(modid = InASilentWayAddon.MOD_ID, value = Dist.CLIENT)
public final class KanaRenderer extends EntityRenderer<KanaConstruct> {
    public static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            InASilentWayAddon.MOD_ID, "textures/entity/kana_sfx.png");

    private KanaRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ConstructAbilities.KANA.get(), KanaRenderer::new);
        event.registerEntityRenderer(ConstructAbilities.CHASER.get(), ChaserRenderer::new);
    }

    /** The glyph is centred at the caller's origin in XY, with depth size/16 along Z. */
    public static void draw(PoseStack pose, MultiBufferSource buffers, int light, SoundKind kind, float size) {
        pose.pushPose();
        KanaMesh mesh = KanaMesh.forGlyph(kind.glyph());
        pose.scale(size / mesh.width, size / mesh.height, size / 16.0F);
        mesh.draw(pose.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, kind.color());
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(KanaConstruct entity) {
        return TEXTURE;
    }

    @Override
    public void render(KanaConstruct entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers,
            int light) {
        if (entity.clientCantSeeThisStand()) return;
        pose.pushPose();
        if (entity.isPlatform()) {
            pose.translate(0, KanaConstruct.THICKNESS * entity.scale() / 2, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
        } else {
            pose.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
            pose.mulPose(Axis.XP.rotationDegrees(entity.getXRot()));
        }
        draw(pose, buffers, light, SoundKind.WHOOSH, KanaConstruct.SIZE * entity.scale());
        pose.popPose();
        super.render(entity, yaw, partial, pose, buffers, light);
    }

    private static final class ChaserRenderer extends EntityRenderer<SoundHomunculus> {
        ChaserRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public ResourceLocation getTextureLocation(SoundHomunculus entity) {
            return TEXTURE;
        }

        @Override
        public void render(SoundHomunculus entity, float yaw, float partial, PoseStack pose,
                MultiBufferSource buffers, int light) {
            if (entity.clientCantSeeThisStand()) return;
            pose.pushPose();
            pose.translate(0.0D, entity.getBbHeight() / 2, 0.0D);
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            pose.mulPose(Axis.XP.rotationDegrees(entity.getXRot()));
            draw(pose, buffers, light, entity.sound(), 0.6F);
            // Smaller trailing letters articulate the body along the flight axis.
            pose.translate(0.0D, -0.06D, -0.23D);
            draw(pose, buffers, light, entity.sound(), 0.34F);
            pose.translate(0.0D, -0.03D, -0.18D);
            draw(pose, buffers, light, entity.sound(), 0.20F);
            pose.popPose();
            super.render(entity, yaw, partial, pose, buffers, light);
        }
    }
}
