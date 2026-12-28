package rotp.addons.tusk.client.breach;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.WorldRenderBuffers;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.client.fx.TuskRenderTypes;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.LoveTrainBreachTiming;

/**
 * 0.8.0 LoveTrainWallVisual, on a pixel grid: the curtain of light D4C's wall shows where Tusk ACT4 forces it, two
 * panels parted at the slit (its edges at ACT4's palms once the hands are in), gold bars and falling stripes in them,
 * the pink seam at the slit; and the anomaly, a gold orb with rays drawn back into the gap, until the push. Every
 * fade is in quarter steps.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class LoveTrainCurtain {
    static final float PANEL_WIDTH = 10.666667F;
    private static final float TOP = 8.933333F;
    private static final float BOTTOM = -0.8F;
    private static final float CELL = 0.125F;
    private static final int BARS = 56;
    private static final float HANDS_IN = 58.0F;
    private static final float SEAM = 50.0F;
    /** Render scale of the ACT4 skin (0.9375 x 0.7 / 0.6): the palms' model x becomes blocks. */
    private static final float ACT4_SCALE_X = 1.09375F;
    /**
     * |x| of ACT4's left and right palm in model blocks, from the slit (opening 0) to the open wall (1) in twentieths:
     * scratchpad retarget.py on our ACT4 rig, the 0.8.0 grip (LoveTrainGrip.reach) on our pivots.
     */
    private static final float[][] PALM_X = {
            {0.31928F, 0.29477F}, {0.34798F, 0.32511F}, {0.37728F, 0.35610F}, {0.40711F, 0.38768F},
            {0.43739F, 0.41975F}, {0.46804F, 0.45223F}, {0.49898F, 0.48505F}, {0.53013F, 0.51810F},
            {0.56140F, 0.55132F}, {0.59273F, 0.58462F}, {0.62401F, 0.61790F}, {0.65518F, 0.65108F},
            {0.68615F, 0.68407F}, {0.71684F, 0.71680F}, {0.74718F, 0.74918F}, {0.77707F, 0.78111F},
            {0.80645F, 0.81253F}, {0.83523F, 0.84334F}, {0.86334F, 0.87347F}, {0.89071F, 0.90285F},
            {0.91727F, 0.93139F}};

    private LoveTrainCurtain() {}

    /** Where the slit's edge on this side (1 the right palm, -1 the left) stands from the middle, in blocks. */
    public static float edge(int side, float age) {
        if (age < HANDS_IN) {
            return LoveTrainBreachTiming.gap(age) * 0.5F;
        }
        float w = Mth.clamp(LoveTrainBreachTiming.opening(age), 0.0F, 1.0F) * (PALM_X.length - 1);
        int i = Math.min(PALM_X.length - 2, (int) w);
        int column = side == 1 ? 1 : 0;
        return ACT4_SCALE_X * Mth.lerp(w - i, PALM_X[i][column], PALM_X[i + 1][column]);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || TuskSceneIndex.stands().isEmpty()) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = WorldRenderBuffers.ordered(mc.renderBuffers().bufferSource());
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (!TuskSceneIndex.live(stand) || !stand.isLoveTrainBreach()) {
                continue;
            }
            float age = stand.getNailAnimationTicks(partial);
            if (age < 0.0F || age >= LoveTrainBreachTiming.OPEN_CUE) {
                continue;
            }
            float yaw = stand.getBreachYaw();
            Vec3 center = stand.getBreachOrigin().add(Vec3.directionFromRotation(0.0F, yaw));
            if (center.distanceToSqr(camera) > 16384.0) {
                continue;
            }
            PoseStack stack = event.getPoseStack();
            stack.pushPose();
            stack.translate(center.x - camera.x, center.y - camera.y, center.z - camera.z);
            stack.mulPose(Axis.YP.rotationDegrees(-yaw));
            Matrix4f pose = stack.last().pose();
            RenderType glow = TuskRenderTypes.glow();
            wall(pose, buffers.getBuffer(glow), age);
            buffers.endBatch(glow);
            if (age >= LoveTrainBreachTiming.ANOMALY && age < LoveTrainBreachTiming.PUSH) {
                float yawRad = (float) Math.toRadians(yaw);
                Vector3f right = event.getCamera().rotation().transform(new Vector3f(1.0F, 0.0F, 0.0F)).rotateY(yawRad);
                Vector3f up = event.getCamera().rotation().transform(new Vector3f(0.0F, 1.0F, 0.0F)).rotateY(yawRad);
                RenderType flat = TuskRenderTypes.flat();
                anomaly(pose, buffers.getBuffer(flat), age, right, up);
                buffers.endBatch(flat);
            }
            stack.popPose();
        }
    }

    private static final Vector3f X = new Vector3f(1.0F, 0.0F, 0.0F);
    private static final Vector3f Y = new Vector3f(0.0F, 1.0F, 0.0F);

    static void wall(Matrix4f pose, VertexConsumer out, float age) {
        float width = PANEL_WIDTH * LoveTrainBreachTiming.spread(age);
        if (width < CELL) {
            return;
        }
        int columns = Mth.ceil(width / CELL);
        int rows = Mth.ceil((TOP - BOTTOM) / CELL);
        float flow = age * 1.3F;
        for (int side : new int[] {-1, 1}) {
            float edge = edge(side, age);
            float outer = edge + width;
            Vector3f base = new Vector3f(0.0F, 0.0F, 0.0F);
            Vector3f bars = new Vector3f(0.0F, 0.0F, 0.005F);
            Vector3f stripes = new Vector3f(0.0F, 0.0F, 0.008F);
            // the panel's ground: runs of cells of one tier per row
            for (int row = 0; row < rows; row++) {
                float y0 = BOTTOM + row * CELL;
                float y1 = Math.min(TOP, y0 + CELL);
                int runStart = 0;
                float runAlpha = fade(edge + 0.5F * CELL, y0 + 0.5F * CELL, outer);
                for (int column = 1; column <= columns; column++) {
                    float alpha = column < columns ? fade(edge + (column + 0.5F) * CELL, y0 + 0.5F * CELL, outer) : -1.0F;
                    if (alpha != runAlpha) {
                        float a = side * (edge + runStart * CELL);
                        float b = side * (edge + Math.min(width, column * CELL));
                        PixelFx.rect(pose, out, base, X, Y, Math.min(a, b), y0, Math.max(a, b), y1,
                                PixelFx.color(0xFF8808, 55.0F / 255.0F * runAlpha));
                        runStart = column;
                        runAlpha = alpha;
                    }
                }
            }
            // the bars, one cell wide, each with its stripe falling through it
            for (int i = 0; i < BARS; i++) {
                float u = (i + 0.5F) / BARS * width;
                int column = (int) (u / CELL);
                float a = side * (edge + column * CELL);
                float b = side * (edge + (column + 1) * CELL);
                float x0 = Math.min(a, b);
                float x1 = Math.max(a, b);
                float brightness = PixelFx.stepAlpha(0.65F + 0.35F * Mth.sin(flow * 0.4F + i * 1.37F));
                float stripe = ((flow * 0.17F + i * 0.71F) % 8.0F - 1.0F) * 1.3333334F;
                float xc = edge + (column + 0.5F) * CELL;
                for (int row = 0; row < rows; row++) {
                    float y0 = BOTTOM + row * CELL;
                    float yc = y0 + 0.5F * CELL;
                    float tier = fade(xc, yc, outer);
                    if (tier <= 0.0F) {
                        continue;
                    }
                    float y1 = Math.min(TOP, y0 + CELL);
                    PixelFx.rect(pose, out, bars, X, Y, x0, y0, x1, y1,
                            PixelFx.color(0xFFCE1B, 190.0F / 255.0F * brightness * tier));
                    if (yc >= stripe && yc < stripe + 1.5333333F) {
                        PixelFx.rect(pose, out, stripes, X, Y, x0, y0, x1, y1,
                                PixelFx.color(0xFFF695, 150.0F / 255.0F * tier));
                    }
                }
            }
            if (age >= SEAM) {
                seam(pose, out, side, edge, age);
            }
        }
    }

    private static void seam(Matrix4f pose, VertexConsumer out, int side, float edge, float age) {
        float x = side * edge;
        float low = snap(-0.45F);
        float high = snap(3.4F);
        PixelFx.rect(pose, out, new Vector3f(0.0F, 0.0F, 0.012F), X, Y, x - CELL, low, x + CELL, high,
                PixelFx.color(0xFF54BE, 78.0F / 255.0F));
        PixelFx.rect(pose, out, new Vector3f(0.0F, 0.0F, 0.018F), X, Y, x - 0.5F * CELL, low, x + 0.5F * CELL, high,
                PixelFx.color(0xFF97E8, 235.0F / 255.0F));
        Vector3f sparks = new Vector3f(0.0F, 0.0F, 0.025F);
        for (int i = 0; i < 9; i++) {
            float y = snap(-0.3F + i * 0.43F + 0.06F * Mth.sin(age * 0.9F + i * 3.2F));
            float reach = 0.13F + 0.08F * Mth.sin(i * 1.7F + age * 0.4F);
            int cells = Math.max(1, Math.round(reach / CELL));
            float from = side * (edge + 0.5F * CELL);
            float to = from + side * cells * CELL;
            PixelFx.rect(pose, out, sparks, X, Y, Math.min(from, to), y, Math.max(from, to), y + CELL,
                    PixelFx.color(0xFAB8E1, 225.0F / 255.0F));
        }
    }

    /** 0.8.0's soft edge at the panel's outer side and its top, as quarter tiers. */
    private static float fade(float distance, float y, float outer) {
        float side = Mth.clamp((outer - distance) / 1.4F, 0.0F, 1.0F);
        float top = Mth.clamp((TOP - y) / 1.6F, 0.0F, 1.0F);
        return PixelFx.stepAlpha(side * top);
    }

    private static float snap(float value) {
        return Math.round(value / CELL) * CELL;
    }

    private static Vector3f cone(float u, float theta) {
        float radius = 0.32F + 5.0F * (float) Math.sin(u * Math.PI * 0.46);
        return new Vector3f((float) Math.cos(theta) * radius, 1.4F + (float) Math.sin(theta) * radius, -0.15F - u * 5.5F);
    }

    private static float taper(float t) {
        return (float) Math.pow(Math.max(0.0, Math.sin(Math.PI * t)), 0.7);
    }

    static void anomaly(Matrix4f pose, VertexConsumer out, float age, Vector3f right, Vector3f up) {
        float t = age - LoveTrainBreachTiming.ANOMALY;
        float alpha = Math.min(1.0F, t / 2.0F) * Math.min(1.0F, (LoveTrainBreachTiming.PUSH - age) / 4.0F);
        float cell = PixelFx.gridFor(0.705F);
        // rays: squares along each of 28 spirals drawn back into the gap, their size whole cells
        for (int ray = 0; ray < 28; ray++) {
            float theta = ray * (float) Math.PI / 14.0F + 0.08F * Mth.sin(t * 0.18F + ray);
            float head = (t * 0.052F + ray * 0.173F) % 1.7F;
            for (int segment = 0; segment < 24; segment++) {
                float u = head - segment * 0.027F;
                if (u < 0.0F || u > 1.0F) {
                    continue;
                }
                Vector3f at = cone(u, theta);
                float w = taper(segment / 24.0F);
                float strength = alpha * (1.0F - 0.12F * u);
                square(pose, out, at, right, up, Math.max(1, Math.round(0.32F * w / cell)) * cell,
                        PixelFx.color(0xFFB104, 130.0F / 255.0F * strength));
                square(pose, out, at.add(0.0F, 0.0F, 0.01F), right, up, Math.max(1, Math.round(0.135F * w / cell)) * cell,
                        PixelFx.color(0xFFF746, strength));
            }
        }
        // the orb: four flat rings, gold to pale at the rim
        float radius = 0.68F + 0.025F * Mth.sin(t * 0.65F);
        Vector3f center = new Vector3f(0.0F, 1.4F, 0.025F);
        for (int band = 0; band < 4; band++) {
            float r = (band + 0.5F) / 4.0F;
            int green = (int) (145.0F + 110.0F * r * r);
            int blue = (int) (3.0F + 25.0F * r);
            int rgb = 0xFF0000 | green << 8 | blue;
            int argb = PixelFx.color(rgb, alpha * (band == 3 ? 0.75F : 1.0F));
            PixelFx.arc(pose, out, center, right, up, radius * r, radius / 8.0F, 0.0F, (float) (Math.PI * 2.0), cell, argb);
        }
    }

    private static void square(Matrix4f pose, VertexConsumer out, Vector3f at, Vector3f right, Vector3f up, float size,
            int argb) {
        float h = size * 0.5F;
        PixelFx.rect(pose, out, at, right, up, -h, -h, h, h, argb);
    }
}
