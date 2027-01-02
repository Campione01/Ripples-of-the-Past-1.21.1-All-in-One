package rotp.addons.softandwet.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.client.film.FilmBubbles;
import rotp.addons.softandwet.client.film.FilmPass;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;
import rotp.core.client.ClientGlobals;
import rotp.core.client.util.functions.ClientUtil;

/**
 * The encasement bubble (DESIGN.md 6.1): a 32x32 bubble that, once someone is inside, grows to hold them whole and
 * follows their body's centre; alone it waits at its placed size. A slow wobble keeps it from looking like a disc.
 * Seen, like the other bubbles, only by those who see Stands. While the realistic films run (FilmPass) it is a
 * life-size soap film round them instead (FilmBubbles): a sagging film with a thicker rim that bends what is inside.
 */
public final class EncasementBubbleRenderer extends EntityRenderer<EncasementBubbleEntity> {
    private static final int W = 64;
    private static final int H = 32;

    public EncasementBubbleRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(EncasementBubbleEntity entity) {
        return SwSprites.ENCASEMENT;
    }

    @Override
    public boolean shouldRender(EncasementBubbleEntity entity, Frustum frustum, double x, double y, double z) {
        return ClientGlobals.canSeeStands && super.shouldRender(entity, frustum, x, y, z);
    }

    @Override
    public void render(EncasementBubbleEntity bubble, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light) {
        LivingEntity occupant = bubble.getOccupant();
        Vec3 own = bubble.getPosition(partialTick);
        Vec3 centre;
        float size;
        if (occupant != null && occupant.isAlive()) {
            centre = occupant.getPosition(ClientUtil.partialTick(occupant)).add(0, occupant.getBbHeight() / 2, 0);
            size = (Math.max(occupant.getBbWidth() * 1.25F, occupant.getBbHeight()) + 0.25F) / 0.98F;
        } else {
            centre = own.add(0, bubble.getBbHeight() / 2, 0);
            size = bubble.getBbHeight() / 0.98F;
        }
        if (FilmPass.active()) {
            FilmBubbles.encasement(bubble, centre, size * 0.98F, light, occupant != null && occupant.isAlive(),
                    SoftAndWetClientInput.precisePopTarget() == bubble.getId());
            super.render(bubble, yaw, partialTick, pose, buffers, light);
            return;
        }
        float t = bubble.tickCount + partialTick;
        float wobbleX = 1F + 0.025F * Mth.sin(t * 0.21F);
        float wobbleY = 1F + 0.025F * Mth.cos(t * 0.17F);
        Vec3 offset = centre.subtract(own);
        pose.pushPose();
        pose.translate(offset.x, offset.y, offset.z);
        float front = occupant != null ? size * 0.42F : 0F;
        pose.pushPose();
        SwSprites.faceCamera(pose, entityRenderDispatcher, centre, front);
        pose.scale(wobbleX, wobbleY, 1F);
        SwSprites.quad(pose, SwTranslucent.buffer(buffers, SwSprites.fill(SwSprites.ENCASEMENT)), size / 2, size / 2,
                32F / W, 0, 64F / W, 32F / H, 0xFFFFFFFF, light);
        pose.popPose();
        pose.pushPose();
        SwSprites.faceCamera(pose, entityRenderDispatcher, centre, front + SwSprites.LAYER_STEP * 2);
        pose.scale(wobbleX, wobbleY, 1F);
        SwSprites.quad(pose, buffers.getBuffer(SwSprites.rim(SwSprites.ENCASEMENT)), size / 2, size / 2,
                0, 0, 32F / W, 32F / H, 0xFFFFFFFF, SwSprites.rimLight(light));
        pose.popPose();
        if (SoftAndWetClientInput.precisePopTarget() == bubble.getId()) {
            pose.pushPose();
            SwSprites.faceCamera(pose, entityRenderDispatcher, centre, front + SwSprites.LAYER_STEP * 3);
            SwSprites.cell(pose, buffers.getBuffer(SwSprites.rim(SwSprites.PLUNDER)), size * 1.04F, 4, 0, 16, 128, 32,
                    0xFFFFFFFF, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        pose.popPose();
        super.render(bubble, yaw, partialTick, pose, buffers, light);
    }
}
