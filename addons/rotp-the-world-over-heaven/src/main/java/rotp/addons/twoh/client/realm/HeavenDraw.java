package rotp.addons.twoh.client.realm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Quads for the realm's light sprites, in camera-relative coordinates: additive (RenderType.eyes), the light scaling the
 * colour; or, while {@link #queued(boolean)} is on, alpha-blended in the core's translucent queue, the light as alpha.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenDraw {
    static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;

    private static boolean queued;

    private HeavenDraw() {}

    /** Switches the vertices to the queue's form; returns the form before, to be put back. */
    static boolean queued(boolean on) {
        boolean was = queued;
        queued = on;
        return was;
    }

    static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int rgb,
                       float light) {
        int r;
        int g;
        int b;
        int a;
        if (queued) {
            r = (rgb >> 16) & 255;
            g = (rgb >> 8) & 255;
            b = rgb & 255;
            a = Math.round(Math.max(0.0F, Math.min(1.0F, light)) * 255.0F);
        } else {
            r = Math.round(((rgb >> 16) & 255) * light);
            g = Math.round(((rgb >> 8) & 255) * light);
            b = Math.round((rgb & 255) * light);
            a = 255;
        }
        out.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /** A flat square on the ground, turned by {@code angle} about its centre; both faces drawn. */
    static void groundSquare(VertexConsumer out, PoseStack.Pose pose, float cx, float y, float cz, float half, float angle,
                             int rgb, float light) {
        float c = (float) Math.cos(angle) * half;
        float s = (float) Math.sin(angle) * half;
        float ax = cx - c + s;
        float az = cz - s - c;
        float bx = cx + c + s;
        float bz = cz + s - c;
        float dx = cx + c - s;
        float dz = cz + s + c;
        float ex = cx - c - s;
        float ez = cz - s + c;
        vertex(out, pose, ax, y, az, 0, 0, rgb, light);
        vertex(out, pose, ex, y, ez, 0, 1, rgb, light);
        vertex(out, pose, dx, y, dz, 1, 1, rgb, light);
        vertex(out, pose, bx, y, bz, 1, 0, rgb, light);
        vertex(out, pose, ax, y, az, 0, 0, rgb, light);
        vertex(out, pose, bx, y, bz, 1, 0, rgb, light);
        vertex(out, pose, dx, y, dz, 1, 1, rgb, light);
        vertex(out, pose, ex, y, ez, 0, 1, rgb, light);
    }

    /**
     * An upright strip from (x, y0, z) to height {@code height}, {@code width} wide, turned about the vertical axis to face
     * a camera at the origin. v = 0 at the top.
     */
    static void column(VertexConsumer out, PoseStack.Pose pose, float x, float y0, float z, float width, float height,
                       int rgb, float light) {
        float len = (float) Math.sqrt(x * x + z * z);
        float rx = len < 1.0E-4F ? 1.0F : -z / len;
        float rz = len < 1.0E-4F ? 0.0F : x / len;
        float hx = rx * width * 0.5F;
        float hz = rz * width * 0.5F;
        float y1 = y0 + height;
        vertex(out, pose, x - hx, y1, z - hz, 0, 0, rgb, light);
        vertex(out, pose, x - hx, y0, z - hz, 0, 1, rgb, light);
        vertex(out, pose, x + hx, y0, z + hz, 1, 1, rgb, light);
        vertex(out, pose, x + hx, y1, z + hz, 1, 0, rgb, light);
    }

    /** An upright wall segment between two ground points, both faces; v = 0 at the top. */
    static void wall(VertexConsumer out, PoseStack.Pose pose, float x0, float yb0, float z0, float x1, float yb1, float z1,
                     float height, int rgb, float light) {
        vertex(out, pose, x0, yb0 + height, z0, 0, 0, rgb, light);
        vertex(out, pose, x0, yb0, z0, 0, 1, rgb, light);
        vertex(out, pose, x1, yb1, z1, 1, 1, rgb, light);
        vertex(out, pose, x1, yb1 + height, z1, 1, 0, rgb, light);
        vertex(out, pose, x1, yb1 + height, z1, 1, 0, rgb, light);
        vertex(out, pose, x1, yb1, z1, 1, 1, rgb, light);
        vertex(out, pose, x0, yb0, z0, 0, 1, rgb, light);
        vertex(out, pose, x0, yb0 + height, z0, 0, 0, rgb, light);
    }

    /** A square mote turned to the camera at the origin, {@code half} to each side. */
    static void mote(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float half, int rgb, float light) {
        column(out, pose, x, y - half, z, half * 2.0F, half * 2.0F, rgb, light);
    }
}
