package rotp.addons.inasilentway.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundMark;
import rotp.addons.inasilentway.construct.client.KanaRenderer;

@EventBusSubscriber(modid = InASilentWayAddon.MOD_ID, value = Dist.CLIENT)
public final class SilentWayClient {
    private SilentWayClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(InASilentWayAddon.BODY.get(), SilentWayStandRenderer::new);
        event.registerEntityRenderer(InASilentWayAddon.MARK.get(), MarkRenderer::new);
    }

    private static final class MarkRenderer extends EntityRenderer<SoundMark> {
        MarkRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public void render(SoundMark mark, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            if (mark.clientCantSeeThisStand()) return;
            pose.pushPose();
            pose.translate(0, 0.25, 0);
            pose.mulPose(entityRenderDispatcher.cameraOrientation());
            KanaRenderer.draw(pose, buffers, light, mark.sound(), 0.46F);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(SoundMark mark) {
            return KanaRenderer.TEXTURE;
        }
    }
}
