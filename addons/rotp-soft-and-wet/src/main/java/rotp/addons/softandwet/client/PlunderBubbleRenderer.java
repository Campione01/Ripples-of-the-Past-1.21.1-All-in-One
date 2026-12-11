package rotp.addons.softandwet.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.client.film.FilmBubbles;
import rotp.addons.softandwet.client.film.FilmPass;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.plunder.PlunderContents.Liquid;
import rotp.addons.softandwet.plunder.PlunderKind;

/**
 * A plunder bubble (DESIGN.md 6.1). Flying: the star bubble with its smaller twin, 0.5 blocks, growing in over 4 ticks.
 * Carrying: 0.6 blocks, no star, and what it holds inside: the kind's mark (an eye, a slipping sole, a note, a drop,
 * air, fire, heat, a swirl in the gas's colour), the item itself turning slowly, or the water or lava it carries.
 * The bubble the local player's held precise pop would pop is ringed in white.
 * Seen only by those who see Stands (EntityStandVisibility). While the realistic films run (FilmPass) the bubble is a
 * soap film instead (FilmBubbles), what it holds a faint sign inside; the item it carries is still drawn here.
 */
public final class PlunderBubbleRenderer extends EntityRenderer<PlunderBubbleEntity> {
    private static final int W = 128;
    private static final int H = 32;
    private final ItemRenderer items;

    public PlunderBubbleRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemRenderer();
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(PlunderBubbleEntity entity) {
        return SwSprites.PLUNDER;
    }

    @Override
    public boolean shouldRender(PlunderBubbleEntity entity, Frustum frustum, double x, double y, double z) {
        return !entity.isInvisibleTo(Minecraft.getInstance().player) && super.shouldRender(entity, frustum, x, y, z);
    }

    @Override
    public void render(PlunderBubbleEntity bubble, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light) {
        boolean carrying = bubble.isCarrying();
        float grow = Math.min(1F, (bubble.tickCount + partialTick) / 4F);
        float size = (carrying ? 0.6F : 0.5F) / 0.86F * (carrying ? 1F : 0.35F + 0.65F * grow);
        float lift = bubble.getBbHeight() / 2F;
        Vec3 centre = bubble.getPosition(partialTick).add(0, lift, 0);
        pose.pushPose();
        pose.translate(0, lift, 0);
        if (carrying) {
            ItemStack stack = bubble.getCarriedItem();
            if (!stack.isEmpty()) {
                pose.pushPose();
                pose.scale(0.42F, 0.42F, 0.42F);
                pose.translate(0, -0.15, 0);
                pose.mulPose(Axis.YP.rotationDegrees((bubble.tickCount + partialTick) * 3F));
                items.renderStatic(stack, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                        bubble.level(), bubble.getId());
                pose.popPose();
            }
        }
        if (FilmPass.active()) {
            FilmBubbles.plunder(bubble, centre, partialTick, light,
                    SoftAndWetClientInput.precisePopTarget() == bubble.getId());
            pose.popPose();
            super.render(bubble, yaw, partialTick, pose, buffers, light);
            return;
        }
        float front = carrying && !bubble.getCarriedItem().isEmpty() ? size * 0.3F : 0F;
        SwSprites.bubble(pose, buffers, entityRenderDispatcher, centre, SwSprites.PLUNDER, W, H, size,
                carrying ? 2 : 0, 0, carrying ? 3 : 1, 0, light, front);
        if (carrying) {
            drawContents(bubble, pose, buffers, centre, size, light);
        }
        if (SoftAndWetClientInput.precisePopTarget() == bubble.getId()) {
            pose.pushPose();
            SwSprites.faceCamera(pose, entityRenderDispatcher, centre, front + SwSprites.LAYER_STEP * 3);
            SwSprites.cell(pose, buffers.getBuffer(SwSprites.rim(SwSprites.PLUNDER)), size, 4, 0, 16, W, H,
                    0xFFFFFFFF, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        pose.popPose();
        super.render(bubble, yaw, partialTick, pose, buffers, light);
    }

    private void drawContents(PlunderBubbleEntity bubble, PoseStack pose, MultiBufferSource buffers, Vec3 centre,
            float size, int light) {
        PlunderKind kind = bubble.getPlunderKind();
        Liquid liquid = bubble.getCarriedLiquid();
        if (kind == PlunderKind.MOISTURE && liquid != Liquid.NONE) {
            pose.pushPose();
            SwSprites.faceCamera(pose, entityRenderDispatcher, centre, SwSprites.LAYER_STEP);
            int lavaLight = liquid == Liquid.LAVA ? LightTexture.FULL_BRIGHT : light;
            SwSprites.cell(pose, SwTranslucent.buffer(buffers, SwSprites.fill(SwSprites.PLUNDER)), size,
                    liquid == Liquid.LAVA ? 6 : 5, 0, 16, W, H, 0xFFFFFFFF, lavaLight);
            pose.popPose();
            return;
        }
        int glyph = glyphOf(bubble, kind);
        if (glyph < 0) {
            return;
        }
        int colour = 0xFFFFFFFF;
        if (kind == PlunderKind.GAS && bubble.getGasColor() != 0) {
            colour = 0xFF000000 | bubble.getGasColor();
        }
        boolean glows = kind == PlunderKind.HEAT || kind == PlunderKind.OXYGEN && bubble.carriesFire();
        pose.pushPose();
        SwSprites.faceCamera(pose, entityRenderDispatcher, centre, SwSprites.LAYER_STEP);
        SwSprites.cell(pose, buffers.getBuffer(SwSprites.rim(SwSprites.PLUNDER)), size, glyph, 1, 16, W, H, colour,
                glows ? LightTexture.FULL_BRIGHT : SwSprites.rimLight(light));
        pose.popPose();
    }

    /** The column of the kind's mark in row 1 of the sheet, or -1 when the item itself is drawn. */
    static int glyphOf(PlunderBubbleEntity bubble, PlunderKind kind) {
        return switch (kind) {
            case SIGHT -> 0;
            case FRICTION -> 1;
            case SOUND -> 2;
            case ITEMS -> -1;
            case MOISTURE -> 3;
            case OXYGEN -> bubble.carriesFire() ? 5 : 4;
            case HEAT -> 6;
            case GAS -> 7;
        };
    }
}
