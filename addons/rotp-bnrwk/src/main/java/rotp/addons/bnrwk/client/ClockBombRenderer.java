package rotp.addons.bnrwk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.bnrwk.BnrwkAddon;
import rotp.addons.bnrwk.entity.ClockBombEntity;

/** The donor's ClockBombRenderer: centred on the pin, turned to its face, spinning in flight. */
public final class ClockBombRenderer extends EntityRenderer<ClockBombEntity> {
    private static final ResourceLocation TEXTURE = BnrwkAddon.id("textures/entity/clock_bomb.png");
    private final ClockBombModel model;

    public ClockBombRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
        this.model = new ClockBombModel(context.bakeLayer(ClockBombModel.LAYER));
    }

    @Override
    public void render(ClockBombEntity bomb, float yaw, float partialTick, PoseStack ms, MultiBufferSource buffer, int light) {
        ms.pushPose();
        ms.translate(0.0, bomb.getBbHeight() * 0.5, 0.0);
        switch (bomb.getFacing()) {
            case DOWN -> ms.mulPose(Axis.XP.rotationDegrees(180.0F));
            case NORTH -> ms.mulPose(Axis.XP.rotationDegrees(-90.0F));
            case SOUTH -> ms.mulPose(Axis.XP.rotationDegrees(90.0F));
            case EAST -> ms.mulPose(Axis.ZP.rotationDegrees(-90.0F));
            case WEST -> ms.mulPose(Axis.ZP.rotationDegrees(90.0F));
            default -> {}
        }
        float time = bomb.tickCount + partialTick;
        if (bomb.getState() == ClockBombEntity.STATE_FLYING) {
            ms.mulPose(Axis.YP.rotationDegrees(time * 40.0F));
            ms.mulPose(Axis.XP.rotationDegrees(time * 25.0F));
        }
        float scale = bomb.isSmall() ? 0.6F : 1.0F;
        ms.scale(-scale, -scale, scale);
        model.setBombPose(bomb.getSpringProgress(partialTick), time);
        VertexConsumer vb = buffer.getBuffer(model.renderType(TEXTURE));
        model.renderToBuffer(ms, vb, light, OverlayTexture.NO_OVERLAY, -1);
        ms.popPose();
        super.render(bomb, yaw, partialTick, ms, buffer, light);
    }

    @Override
    public ResourceLocation getTextureLocation(ClockBombEntity bomb) {
        return TEXTURE;
    }
}
