package rotp.addons.twoh.client.overwrite.fx;

import java.util.Arrays;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.FxDraw;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * One frame of glowing squares (the revive's drops), flat and full-bright, in two layers drawn in order: every halo, then the
 * bodies. Each layer goes to the core's Stand translucency queue as its own type (CANON-FX 15). The queue composites them in
 * that order without depth writes, even if a shader pack draws entity alpha opaque.
 */
final class FxBatch {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    private static final int HALO = 0, BODY = 1;

    private final float[][] corners = new float[2][];
    private final int[][] colours = new int[2][];
    private final int[] count = new int[2];
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private Vec3 cam = Vec3.ZERO;
    /** Blocks per screen pixel at one block from the camera, so a halo never thins below about a pixel. */
    private float pixelAtOne = 0.001F;
    /** Made at the first flush, on the render thread; kept for the session as the game's own buffers are. */
    @Nullable
    private MultiBufferSource.BufferSource own;

    FxBatch() {
        for (int l = 0; l < corners.length; l++) {
            corners[l] = new float[64 * 12];
            colours[l] = new int[64];
        }
    }

    void begin(Camera camera) {
        Arrays.fill(count, 0);
        cam = camera.getPosition();
        Quaternionf rotation = camera.rotation();
        right.set(1, 0, 0).rotate(rotation);
        up.set(0, 1, 0).rotate(rotation);
        Minecraft mc = Minecraft.getInstance();
        int height = Math.max(240, mc.getWindow().getHeight());
        double fov = Math.toRadians(Math.max(30, mc.options.fov().get()));
        pixelAtOne = (float) (Math.tan(fov / 2) / (height / 2.0));
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.round(FxMath.clamp01(alpha) * 255);
        return a << 24 | rgb & 0xFFFFFF;
    }

    private void put(int layer, float[] q, int colour) {
        int n = count[layer];
        if ((n + 1) * 12 > corners[layer].length) {
            corners[layer] = Arrays.copyOf(corners[layer], corners[layer].length * 2);
            colours[layer] = Arrays.copyOf(colours[layer], colours[layer].length * 2);
        }
        System.arraycopy(q, 0, corners[layer], n * 12, 12);
        colours[layer][n] = colour;
        count[layer] = n + 1;
    }

    private final float[] quad = new float[12];

    private void facing(int layer, double x, double y, double z, float half, int colour) {
        float cx = (float) (x - cam.x), cy = (float) (y - cam.y), cz = (float) (z - cam.z);
        float rx = right.x * half, ry = right.y * half, rz = right.z * half;
        float ux = up.x * half, uy = up.y * half, uz = up.z * half;
        quad[0] = cx - rx + ux; quad[1] = cy - ry + uy; quad[2] = cz - rz + uz;
        quad[3] = cx - rx - ux; quad[4] = cy - ry - uy; quad[5] = cz - rz - uz;
        quad[6] = cx + rx - ux; quad[7] = cy + ry - uy; quad[8] = cz + rz - uz;
        quad[9] = cx + rx + ux; quad[10] = cy + ry + uy; quad[11] = cz + rz + uz;
        put(layer, quad, colour);
    }

    private float rimWidth(double x, double y, double z) {
        double d = Math.sqrt((x - cam.x) * (x - cam.x) + (y - cam.y) * (y - cam.y) + (z - cam.z) * (z - cam.z));
        return Math.max(FxMath.PX * 0.5F, (float) (d * pixelAtOne * 1.2));
    }

    /**
     * A glowing square (the revive's, owner 2026-12-17), {@code size} blocks across and turned to the camera: round it a halo
     * of half a sixteenth and a fainter one out to a sixteenth and a quarter, the way pixel art draws light.
     */
    void glowSquare(double x, double y, double z, float size, int rgb, int halo, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        float e = rimWidth(x, y, z);
        facing(HALO, x, y, z, size / 2 + Math.max(e, FxMath.PX * 1.25F), argb(halo, alpha * 0.25F));
        facing(HALO, x, y, z, size / 2 + Math.max(e, FxMath.PX * 0.5F), argb(halo, alpha * 0.5F));
        facing(BODY, x, y, z, size / 2, argb(rgb, alpha));
    }

    /**
     * Draws the frame: halos, then bodies, each layer at once through this batch's own immediate source. The frame's source
     * is not used for them: a batching one (Iris puts one in even without a shader pack) ignores endBatch(type) and later
     * draws the types it got outside an entity in the reverse of their first use, which laid every rim over the bodies
     * (RA-43 e: the revive ring read dark brown).
     */
    void flush(PoseStack poseStack) {
        if (count[HALO] + count[BODY] == 0) {
            return;
        }
        if (own == null) {
            own = MultiBufferSource.immediate(new ByteBufferBuilder(64 * 1024));
        }
        PoseStack.Pose pose = poseStack.last();
        // one queue type per layer keeps the layers in order (a type's own quads are sorted back to front)
        for (int layer = HALO; layer <= BODY; layer++) {
            if (count[layer] == 0) {
                continue;
            }
            RenderType type = FxDraw.translucentType(WHITE);
            VertexConsumer out = own.getBuffer(type);
            float[] c = corners[layer];
            for (int i = 0; i < count[layer]; i++) {
                int colour = colours[layer][i];
                for (int v = 0; v < 4; v++) {
                    int o = i * 12 + v * 3;
                    out.addVertex(pose, c[o], c[o + 1], c[o + 2]).setColor(colour).setUv(0.5F, 0.5F)
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
                }
            }
            own.endBatch(type);
        }
    }
}
