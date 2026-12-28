package rotp.addons.planetwaves.client;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.planetwaves.entity.MeteoriteEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class MeteoriteRenderer
        extends EntityRenderer<MeteoriteEntity> {
    private static final ItemStack FIRE_CHARGE =
            new ItemStack(Items.FIRE_CHARGE);

    private final ItemRenderer itemRenderer;

    public MeteoriteRenderer(
            EntityRendererProvider.Context context) {
        super(context);
        itemRenderer = context.getItemRenderer();
    }

    @Override
    public ResourceLocation getTextureLocation(
            MeteoriteEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(
            MeteoriteEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight) {
        poseStack.pushPose();
        poseStack.translate(
                0.0D, entity.getBbHeight() * 0.5D, 0.0D);
        poseStack.mulPose(
                entityRenderDispatcher.cameraOrientation());
        float size = entity.getMeteorSize();
        poseStack.scale(size, size, size);
        itemRenderer.renderStatic(
                FIRE_CHARGE,
                ItemDisplayContext.GROUND,
                packedLight,
                OverlayTexture.NO_OVERLAY,
                poseStack,
                buffer,
                entity.level(),
                entity.getId());
        poseStack.popPose();
        super.render(
                entity,
                entityYaw,
                partialTick,
                poseStack,
                buffer,
                packedLight);
    }
}
