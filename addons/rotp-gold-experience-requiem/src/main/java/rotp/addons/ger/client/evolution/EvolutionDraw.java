package rotp.addons.ger.client.evolution;

import org.joml.Quaternionf;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/** Full-bright quads in the entity vertex format, for the evolution's sprites. */
final class EvolutionDraw {
    private EvolutionDraw() {}

    /** A pose at {@code (x, y, z)} of {@code base} turned to face the camera. */
    static PoseStack.Pose facingCamera(PoseStack.Pose base, float x, float y, float z, Quaternionf cameraOrientation) {
        PoseStack stack = new PoseStack();
        stack.last().pose().set(base.pose());
        stack.last().normal().set(base.normal());
        stack.translate(x, y, z);
        stack.mulPose(cameraOrientation);
        return stack.last();
    }

    /** A square sprite of half-size {@code half} centred on the pose's origin, in its XY plane. */
    static void sprite(VertexConsumer vertices, PoseStack.Pose pose, float half, float spin, int r, int g, int b,
            int a) {
        float c = Mth.cos(spin) * half;
        float s = Mth.sin(spin) * half;
        vertex(vertices, pose, -c + s, -s - c, 0.0F, 0.0F, 1.0F, r, g, b, a);
        vertex(vertices, pose, c + s, s - c, 0.0F, 1.0F, 1.0F, r, g, b, a);
        vertex(vertices, pose, c - s, s + c, 0.0F, 1.0F, 0.0F, r, g, b, a);
        vertex(vertices, pose, -c - s, -s + c, 0.0F, 0.0F, 0.0F, r, g, b, a);
    }

    /** A ray from the pose's origin outward at {@code angle} in its XY plane; the texture's bottom is the root. */
    static void ray(VertexConsumer vertices, PoseStack.Pose pose, float angle, float length, float width, int r, int g,
            int b) {
        float dx = Mth.cos(angle);
        float dy = Mth.sin(angle);
        float px = -dy * width / 2.0F;
        float py = dx * width / 2.0F;
        float tx = dx * length;
        float ty = dy * length;
        // counter-clockwise seen from the camera: the eyes type culls back faces
        vertex(vertices, pose, -px, -py, 0.0F, 0.0F, 1.0F, r, g, b, 255);
        vertex(vertices, pose, tx - px, ty - py, 0.0F, 0.0F, 0.0F, r, g, b, 255);
        vertex(vertices, pose, tx + px, ty + py, 0.0F, 1.0F, 0.0F, r, g, b, 255);
        vertex(vertices, pose, px, py, 0.0F, 1.0F, 1.0F, r, g, b, 255);
    }

    static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, float u, float v,
            int r, int g, int b, int a) {
        vertices.addVertex(pose, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0.0F, 0.0F, 1.0F);
    }
}
