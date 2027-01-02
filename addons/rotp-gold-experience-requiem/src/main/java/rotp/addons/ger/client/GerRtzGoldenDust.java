package rotp.addons.ger.client;

import java.util.Random;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import rotp.core.client.rendertype.ModRenderTypes;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** The fine dust that the golden band of an ordinary Return to Zero carries along ({@link GerRtzGoldenBand}); gone with it. */
@OnlyIn(Dist.CLIENT)
final class GerRtzGoldenDust {
    private static final int GRAINS = 170;
    private static final long SEED = 11L;
    private static final float HALF_BLOCKS = 0.014F;
    /** A grain never gets smaller than this on the screen, by the distance: it would flicker. It has less light for it. */
    private static final float LEAST_HALF_BY_DISTANCE = 0.0009F;
    private static final float NEAREST_BLOCKS = 0.6F;
    private static final float FARTHEST_RADIUS_BLOCKS = 45.0F;
    private static final float MOST_LIGHT = 0.5F;
    private static final float NIGHT_SHARE = 0.55F;
    private static final int RED = 255;
    private static final int GREEN = 168;
    private static final int BLUE = 69;

    private GerRtzGoldenDust() {}

    /** With the storm's grains, while the level's particles are drawn. */
    static void render(RenderLevelStageEvent event) {
        Vec3 feet = GerRtzGoldenPostEffect.beganAt();
        if (feet == null || GerRtzClientState.activeMode() != Mode.NORMAL) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        float age = GerRtzClientState.elapsedTicks() + partialTick;
        float radius = GerRtzGoldenBand.radiusBlocks(age);
        Minecraft minecraft = Minecraft.getInstance();
        float day = GerRtzGoldenPostEffect.day(minecraft.level, partialTick);
        float light = MOST_LIGHT * GerRtzGoldenBand.light(age) * (1.0F - radius / FARTHEST_RADIUS_BLOCKS)
                * (NIGHT_SHARE + (1.0F - NIGHT_SHARE) * day);
        if (light <= 0.0F) {
            return;
        }
        Camera camera = event.getCamera();
        Vec3 from = feet.subtract(camera.getPosition());
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType type = ModRenderTypes.standGlow(GerRtzRenderTypes.curtainFilm(), false, false);
        VertexConsumer vertices = buffers.getBuffer(type);
        Random random = new Random(SEED);
        for (int i = 0; i < GRAINS; i++) {
            double turn = random.nextDouble() * 2.0 * Math.PI;
            double away = radius * (1.0 - 0.55 * Math.pow(random.nextDouble(), 1.5));
            double high = random.nextDouble();
            float share = 0.25F + 0.75F * random.nextFloat();
            Vector3f at = new Vector3f(
                    (float) (from.x + away * Math.cos(turn)),
                    (float) (from.y + 0.05 + high * high * (0.7 + 0.03 * radius)),
                    (float) (from.z + away * Math.sin(turn)));
            float distance = at.length();
            if (distance < NEAREST_BLOCKS) {
                continue;
            }
            float half = Math.max(HALF_BLOCKS, LEAST_HALF_BY_DISTANCE * distance);
            float thinned = HALF_BLOCKS / half;
            grain(vertices, pose, at, camera.getLeftVector(), camera.getUpVector(), half, Math.round(255.0F * light * share * thinned));
        }
        buffers.endBatch(type);
    }

    private static void grain(
            VertexConsumer vertices, PoseStack.Pose pose, Vector3f at, Vector3f left, Vector3f up, float half, int alpha) {
        // On its point: a square of one or two pixels reads as a pixel, not as a grain.
        for (int corner = 0; corner < 4; corner++) {
            float x = corner == 0 ? half : corner == 2 ? -half : 0.0F;
            float y = corner == 1 ? half : corner == 3 ? -half : 0.0F;
            vertices.addVertex(pose,
                            at.x + left.x() * x + up.x() * y,
                            at.y + left.y() * x + up.y() * y,
                            at.z + left.z() * x + up.z() * y)
                    .setColor(RED, GREEN, BLUE, alpha);
        }
    }
}
