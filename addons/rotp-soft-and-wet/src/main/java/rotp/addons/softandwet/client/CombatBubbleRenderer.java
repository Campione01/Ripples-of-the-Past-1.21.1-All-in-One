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
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.client.film.FilmBubbles;
import rotp.addons.softandwet.client.film.FilmPass;
import rotp.addons.softandwet.entity.CombatBubbleEntity;

/**
 * Shooting mode's bubbles (DESIGN.md 6.1). Explosive bubble: 0.4 blocks, its glint turning through four frames;
 * one fired during the explosive spin (it flies faster than an ordinary shot can) wears two purple turning arcs.
 * Charged bomb: 0.7 blocks, a spiked bubble with a glowing core in two pulsing frames. Item bubble (and a projectile the
 * water shield caught): 0.6 blocks, the bubble with the item turning inside. While the realistic films run (FilmPass)
 * each is a soap film instead (FilmBubbles): the bomb's spikes and glowing core, a spin shot's faint purple swirl.
 */
public final class CombatBubbleRenderer extends EntityRenderer<CombatBubbleEntity> {
    private static final int W = 128;
    private static final int H = 32;
    /** Ordinary shots fly at 0.9 blocks a tick and spin shots at 1.2 (SoftAndWetTuning); the client sees the speed. */
    private static final double SPIN_SPEED_SQR = Math.pow((SoftAndWetTuning.EXPLOSIVE_BUBBLE_SPEED
            + SoftAndWetTuning.SPIN_BUBBLE_SPEED) / 2, 2);
    private final ItemRenderer items;

    public CombatBubbleRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemRenderer();
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(CombatBubbleEntity entity) {
        return SwSprites.COMBAT;
    }

    @Override
    public boolean shouldRender(CombatBubbleEntity entity, Frustum frustum, double x, double y, double z) {
        return !entity.isInvisibleTo(Minecraft.getInstance().player) && super.shouldRender(entity, frustum, x, y, z);
    }

    @Override
    public void render(CombatBubbleEntity bubble, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light) {
        float lift = bubble.getBbHeight() / 2F;
        Vec3 centre = bubble.getPosition(partialTick).add(0, lift, 0);
        float age = bubble.tickCount + partialTick;
        pose.pushPose();
        pose.translate(0, lift, 0);
        if (FilmPass.active()) {
            ItemStack held = bubble.getType() == SoftAndWetAddon.ITEM_BUBBLE.get() ? bubble.getCarriedItem()
                    : ItemStack.EMPTY;
            if (!held.isEmpty()) {
                pose.pushPose();
                pose.scale(0.42F, 0.42F, 0.42F);
                pose.translate(0, -0.15, 0);
                pose.mulPose(Axis.YP.rotationDegrees(age * 3F));
                items.renderStatic(held, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                        bubble.level(), bubble.getId());
                pose.popPose();
            }
            FilmBubbles.combat(bubble, centre, light, bubble.getDeltaMovement().lengthSqr() > SPIN_SPEED_SQR,
                    SoftAndWetClientInput.precisePopTarget() == bubble.getId());
            pose.popPose();
            super.render(bubble, yaw, partialTick, pose, buffers, light);
            return;
        }
        if (bubble.getType() == SoftAndWetAddon.EXPLOSIVE_BUBBLE.get()) {
            int frame = ((int) age / 2) & 3;
            float size = 0.4F / 0.72F;
            SwSprites.bubble(pose, buffers, entityRenderDispatcher, centre, SwSprites.COMBAT, W, H, size,
                    frame, 0, 4, 0, light, 0F);
            if (bubble.getDeltaMovement().lengthSqr() > SPIN_SPEED_SQR) {
                pose.pushPose();
                SwSprites.faceCamera(pose, entityRenderDispatcher, centre, SwSprites.LAYER_STEP * 3);
                SwSprites.cell(pose, buffers.getBuffer(SwSprites.rim(SwSprites.COMBAT)), size, frame, 1, 16, W, H,
                        0xFFFFFFFF, LightTexture.FULL_BRIGHT);
                pose.popPose();
            }
        } else if (bubble.getType() == SoftAndWetAddon.CHARGED_BOMB_BUBBLE.get()) {
            int frame = ((int) age / 4) & 1;
            float size = 0.7F / 0.7F;
            SwSprites.bubble(pose, buffers, entityRenderDispatcher, centre, SwSprites.COMBAT, W, H, size,
                    6 + frame, 0, 5, 0, light, 0F);
        } else {
            ItemStack stack = bubble.getCarriedItem();
            if (!stack.isEmpty()) {
                pose.pushPose();
                pose.scale(0.42F, 0.42F, 0.42F);
                pose.translate(0, -0.15, 0);
                pose.mulPose(Axis.YP.rotationDegrees(age * 3F));
                items.renderStatic(stack, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                        bubble.level(), bubble.getId());
                pose.popPose();
            }
            SwSprites.bubble(pose, buffers, entityRenderDispatcher, centre, SwSprites.COMBAT, W, H, 0.6F / 0.88F,
                    4, 1, 5, 1, light, stack.isEmpty() ? 0F : 0.2F);
        }
        if (SoftAndWetClientInput.precisePopTarget() == bubble.getId()) {
            pose.pushPose();
            SwSprites.faceCamera(pose, entityRenderDispatcher, centre, SwSprites.LAYER_STEP * 4);
            float ring = bubble.getType() == SoftAndWetAddon.ITEM_BUBBLE.get() ? 0.6F / 0.80F : 0.5F;
            SwSprites.cell(pose, buffers.getBuffer(SwSprites.rim(SwSprites.PLUNDER)), ring, 4, 0, 16, 128, 32,
                    0xFFFFFFFF, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        pose.popPose();
        super.render(bubble, yaw, partialTick, pose, buffers, light);
    }
}
