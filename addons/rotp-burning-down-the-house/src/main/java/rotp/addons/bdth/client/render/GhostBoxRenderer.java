package rotp.addons.bdth.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import rotp.addons.bdth.ghost.GhostShape;

/** Draws a ghost shape's boxes as flat-shaded translucent quads, glow boxes at full brightness. */
public final class GhostBoxRenderer {
    private static final int FULL_BRIGHT = LightTexture.pack(15, 15);

    private GhostBoxRenderer() {}

    public static void render(PoseStack matrix, VertexConsumer buffer, GhostShape shape, int light, float alpha, float glowBoost) {
        for (GhostShape.Box box : shape.getBoxes()) {
            int boxLight = box.glow ? FULL_BRIGHT : light;
            float boost = box.glow ? 1.0F : glowBoost;
            drawBox(matrix.last(), buffer, box, boxLight, alpha, boost);
        }
    }

    private static void drawBox(PoseStack.Pose pose, VertexConsumer buffer, GhostShape.Box b, int light, float alpha, float boost) {
        quad(pose, buffer, b, light, alpha, boost, 1.0F, 0.0F, 1.0F, 0.0F,
                b.x0, b.y1, b.z0, b.x0, b.y1, b.z1, b.x1, b.y1, b.z1, b.x1, b.y1, b.z0);
        quad(pose, buffer, b, light, alpha, boost, 0.5F, 0.0F, -1.0F, 0.0F,
                b.x0, b.y0, b.z1, b.x0, b.y0, b.z0, b.x1, b.y0, b.z0, b.x1, b.y0, b.z1);
        quad(pose, buffer, b, light, alpha, boost, 0.8F, 0.0F, 0.0F, -1.0F,
                b.x1, b.y0, b.z0, b.x0, b.y0, b.z0, b.x0, b.y1, b.z0, b.x1, b.y1, b.z0);
        quad(pose, buffer, b, light, alpha, boost, 0.8F, 0.0F, 0.0F, 1.0F,
                b.x0, b.y0, b.z1, b.x1, b.y0, b.z1, b.x1, b.y1, b.z1, b.x0, b.y1, b.z1);
        quad(pose, buffer, b, light, alpha, boost, 0.6F, -1.0F, 0.0F, 0.0F,
                b.x0, b.y0, b.z0, b.x0, b.y0, b.z1, b.x0, b.y1, b.z1, b.x0, b.y1, b.z0);
        quad(pose, buffer, b, light, alpha, boost, 0.6F, 1.0F, 0.0F, 0.0F,
                b.x1, b.y0, b.z1, b.x1, b.y0, b.z0, b.x1, b.y1, b.z0, b.x1, b.y1, b.z1);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer buffer, GhostShape.Box box, int light, float alpha, float boost,
            float shade, float nx, float ny, float nz,
            float x1, float y1, float z1, float x2, float y2, float z2,
            float x3, float y3, float z3, float x4, float y4, float z4) {
        float s = Math.min(shade * boost, 1.4F);
        int r = Math.min(255, (int) (box.r * s));
        int g = Math.min(255, (int) (box.g * s));
        int bl = Math.min(255, (int) (box.b * s));
        int a = (int) (alpha * 255.0F);
        vertex(pose, buffer, x1, y1, z1, r, g, bl, a, light, nx, ny, nz);
        vertex(pose, buffer, x2, y2, z2, r, g, bl, a, light, nx, ny, nz);
        vertex(pose, buffer, x3, y3, z3, r, g, bl, a, light, nx, ny, nz);
        vertex(pose, buffer, x4, y4, z4, r, g, bl, a, light, nx, ny, nz);
    }

    static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, int r, int g, int b, int a, int light,
            float nx, float ny, float nz) {
        buffer.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }
}
