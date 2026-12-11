package rotp.addons.softandwet.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.entity.GoBeyondEntity;
import rotp.core.client.ClientGlobals;

/**
 * Go Beyond (DESIGN.md 2.5, 6.1): the bubble itself is not seen. Where it flies the air bends: every 2 ticks a faint
 * broken ring widens and fades at its place, in the world's own light (beside the server's small clouds); for its
 * first six ticks the yellow star it leaves from (the star birthmark on the user's shoulder) flashes and fades.
 */
public final class GoBeyondRenderer extends EntityRenderer<GoBeyondEntity> {
    private static final int W = 80;
    private static final int H = 16;
    private static final float PUFF_SIZE = 0.7F;
    private static final float PUFF_TICKS = 2F;
    private static final float STAR_TICKS = 6F;

    public GoBeyondRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(GoBeyondEntity entity) {
        return SwSprites.GO_BEYOND;
    }

    @Override
    public boolean shouldRender(GoBeyondEntity entity, Frustum frustum, double x, double y, double z) {
        return ClientGlobals.canSeeStands && super.shouldRender(entity, frustum, x, y, z);
    }

    @Override
    public void render(GoBeyondEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light) {
        float lift = entity.getBbHeight() / 2F;
        Vec3 now = entity.getPosition(partialTick).add(0, lift, 0);
        float age = entity.tickCount + partialTick;
        int frame = Math.min(3, (int) (age % PUFF_TICKS / PUFF_TICKS * 4));
        pose.pushPose();
        pose.translate(0, lift, 0);
        pose.pushPose();
        SwSprites.faceCamera(pose, entityRenderDispatcher, now, 0);
        SwSprites.cell(pose, SwTranslucent.buffer(buffers, SwSprites.fill(SwSprites.GO_BEYOND)), PUFF_SIZE, frame, 0, 16,
                W, H, 0xFFFFFFFF, light);
        pose.popPose();
        if (age < STAR_TICKS) {
            float fade = 1F - age / STAR_TICKS;
            int alpha = Math.max(0, Math.min(255, (int) (fade * 255)));
            pose.pushPose();
            SwSprites.faceCamera(pose, entityRenderDispatcher, now, SwSprites.LAYER_STEP);
            SwSprites.cell(pose, SwTranslucent.buffer(buffers, SwSprites.fill(SwSprites.GO_BEYOND)),
                    0.45F + 0.35F * (1 - fade), 4, 0, 16, W, H, alpha << 24 | 0xFFFFFF, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }
}
