package rotp.addons.killerqueen.client;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.entity.BubbleBombEntity;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public final class BubbleBombRenderer
        extends KillerQueenProjectileRenderer<BubbleBombEntity> {
    public static final ModelLayerLocation LAYER =
            new ModelLayerLocation(
                    KillerQueenAddon.id("bubble_bomb"), "main");
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(
                    "jojo_ripples",
                    "textures/entity/projectiles/hamon_bubble.png");

    public BubbleBombRenderer(
            EntityRendererProvider.Context context) {
        super(context, LAYER, TEXTURE, false);
    }

    // a bubble seen only while revealed stays drawn while its reveal fades out (BubbleBombVisibility.nextRevealFade)
    @Override
    protected boolean visibleToViewer(BubbleBombEntity bubble) {
        return bubble.viewerAlpha(Minecraft.getInstance().player, 1.0F) > 0.0F
                || bubble.viewerAlpha(Minecraft.getInstance().player, 0.0F) > 0.0F;
    }

    @Override
    protected void doRender(
            BubbleBombEntity bubble,
            KillerQueenProjectileModel<BubbleBombEntity> model,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight) {
        float fade = bubble.viewerAlpha(Minecraft.getInstance().player, partialTick);
        if (fade <= 0.0F) {
            return;
        }
        super.doRender(bubble, model, partialTick, poseStack,
                fade < 1.0F ? AlphaMultiBufferSource.wrap(buffer, fade) : buffer, packedLight);
    }

    @Override
    public boolean shouldRender(BubbleBombEntity bubble, Frustum frustum, double x, double y, double z) {
        // The dispatcher gate covers auxiliary rendering such as debug hitboxes as well as the model.
        return shouldRender(bubble) && super.shouldRender(bubble, frustum, x, y, z);
    }
}
