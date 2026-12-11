package rotp.addons.twoh.client.overwrite.fx;

import java.util.Arrays;

import rotp.addons.twoh.client.canonfx.FxDraw;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * One frame of the overwrite's world effects as flat, full-bright squares (gate sheets 01-06): every square of the
 * frame goes into one of four layers drawn in order, so a chain of overlapping squares reads as one ribbon with one dark
 * outline: light columns first, then every dark rim, then the bodies, then the small cores. Each layer goes to the
 * core's Stand translucency queue as its own type (CANON-FX 15: a shader pack's entity program draws entity alpha
 * opaque), and the queue composites them in that order, without depth write.
 */
final class FxBatch {
    static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    static final int EDGE = 0x42240A;

    /**
     * Flat colour quads (the effects' squares, the Aura Armor shell, the revive's overlays) on the core's Stand
     * translucency queue: a new type each call, composited in the order the types are used.
     */
    static RenderType glass() {
        return FxDraw.translucentType(WHITE);
    }

    /** The erase's negative flash: white quads that invert what is under them. */
    static final RenderType INVERT = RenderType.create("rotp_twoh_overwrite_fx_invert",
            DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(WHITE, false, false))
                    .setTransparencyState(new RenderStateShard.TransparencyStateShard("rotp_twoh_invert", () -> {
                        RenderSystem.enableBlend();
                        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR,
                                GlStateManager.DestFactor.ZERO, GlStateManager.SourceFactor.ZERO,
                                GlStateManager.DestFactor.ONE);
                    }, () -> {
                        RenderSystem.disableBlend();
                        RenderSystem.defaultBlendFunc();
                    }))
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .createCompositeState(false));

    private static final int COLUMN = 0, RIM = 1, BODY = 2, CORE = 3;

    private final float[][] corners = new float[4][];
    private final int[][] colours = new int[4][];
    private final int[] count = new int[4];
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private Vec3 cam = Vec3.ZERO;
    /** Blocks per screen pixel at one block from the camera, so a rim never thins below about a pixel. */
    private float pixelAtOne = 0.001F;
    private int budget = 6000;

    FxBatch() {
        for (int l = 0; l < 4; l++) {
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
        budget = 6000;
    }

    Vec3 camera() {
        return cam;
    }

    /** Fewer squares rather than a stall: once a frame has drawn this many, later effects skip squares. */
    boolean room() {
        return budget > 0;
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

    /** A square turned to the camera, {@code size} blocks across, with a dark rim of half a sixteenth. */
    void square(double x, double y, double z, float size, int rgb, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        budget--;
        facing(RIM, x, y, z, size / 2 + rimWidth(x, y, z), argb(EDGE, alpha * 0.9F));
        facing(BODY, x, y, z, size / 2, argb(rgb, alpha));
    }

    /** A square with a smaller core of another colour (the link's dashes, a ring's lead dots). */
    void square(double x, double y, double z, float size, int rgb, float alpha, int coreRgb, float coreSize) {
        if (alpha <= 0.01F) {
            return;
        }
        square(x, y, z, size, rgb, alpha);
        facing(CORE, x, y, z, coreSize / 2, argb(coreRgb, alpha));
    }

    /** A square without a rim, drawn over the bodies (eyes, sparks inside a shape). */
    void core(double x, double y, double z, float size, int rgb, float alpha) {
        if (alpha > 0.01F) {
            facing(CORE, x, y, z, size / 2, argb(rgb, alpha));
        }
    }

    /** A four-pointed pixel star: a core and four arms of {@code size}, one dark outline. */
    void star(double x, double y, double z, float size, int coreRgb, int armRgb, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        float e = rimWidth(x, y, z);
        for (int k = 0; k < 5; k++) {
            float dx = k == 1 ? size : k == 2 ? -size : 0;
            float dy = k == 3 ? size : k == 4 ? -size : 0;
            double px = x + right.x * dx + up.x * dy, py = y + right.y * dx + up.y * dy, pz = z + right.z * dx + up.z * dy;
            facing(RIM, px, py, pz, size / 2 + e, argb(EDGE, alpha * 0.9F));
            facing(k == 0 ? CORE : BODY, px, py, pz, size / 2, argb(k == 0 ? coreRgb : armRgb, alpha));
        }
    }

    /**
     * An upright strip from {@code y0} to {@code y1}, {@code width} across and {@code side} off the axis, turned about
     * the vertical toward the camera; {@code toward} moves it that far toward the camera (a wash over a body instead of
     * behind it).
     */
    void column(double x, double y0, double z, double y1, float width, float side, int rgb, float alpha,
            float toward) {
        if (alpha <= 0.01F) {
            return;
        }
        float cx = (float) (x - cam.x), cz = (float) (z - cam.z);
        float len = (float) Math.sqrt(cx * cx + cz * cz);
        float rx = len < 1e-4F ? 1 : -cz / len, rz = len < 1e-4F ? 0 : cx / len;
        if (len > 1e-4F && toward != 0) {
            cx -= cx / len * toward;
            cz -= cz / len * toward;
        }
        cx += rx * side;
        cz += rz * side;
        float hx = rx * width / 2, hz = rz * width / 2;
        float b = (float) (y0 - cam.y), t = (float) (y1 - cam.y);
        quad[0] = cx - hx; quad[1] = t; quad[2] = cz - hz;
        quad[3] = cx - hx; quad[4] = b; quad[5] = cz - hz;
        quad[6] = cx + hx; quad[7] = b; quad[8] = cz + hz;
        quad[9] = cx + hx; quad[10] = t; quad[11] = cz + hz;
        put(COLUMN, quad, argb(rgb, alpha));
    }

    /** Draws the frame: columns, rims, bodies, cores, in that order. */
    void flush(PoseStack poseStack, MultiBufferSource.BufferSource buffers) {
        int total = count[0] + count[1] + count[2] + count[3];
        if (total == 0) {
            return;
        }
        PoseStack.Pose pose = poseStack.last();
        // one queue type per layer keeps the layers in order (a type's own quads are sorted back to front)
        for (int layer = 0; layer < 4; layer++) {
            if (count[layer] == 0) {
                continue;
            }
            RenderType type = glass();
            VertexConsumer out = buffers.getBuffer(type);
            float[] c = corners[layer];
            for (int i = 0; i < count[layer]; i++) {
                int colour = colours[layer][i];
                for (int v = 0; v < 4; v++) {
                    int o = i * 12 + v * 3;
                    vertex(out, pose, c[o], c[o + 1], c[o + 2], colour);
                }
            }
            buffers.endBatch(type);
        }
    }

    static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, int argb) {
        out.addVertex(pose, x, y, z).setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24)
                .setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, 1, 0);
    }

    /** A vertex already in camera space (the shell and the body overlays). */
    static void vertex(VertexConsumer out, float x, float y, float z, int argb) {
        out.addVertex(x, y, z).setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24)
                .setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(0, 1, 0);
    }

    static int mix(int a, int b, float t) {
        t = FxMath.clamp01(t);
        int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
}
