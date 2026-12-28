package rotp.addons.tubularbells.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** One closed box. A local coordinate and an atlas pixel both span 1/32 of a block. */
final class BalloonMesh {
    private static final float TEXEL = 1.0F / 128;
    // The bits of each corner index select positive X, Y and Z, in that order.
    // Top left, bottom left, bottom right, top right as viewed from outside.
    private static final int[][] CORNERS = {
        {2, 6, 7, 3}, {4, 0, 1, 5}, {7, 5, 1, 3},
        {6, 4, 5, 7}, {2, 0, 4, 6}, {3, 1, 0, 2}
    };

    private record Vertex(Vector3f point, float u, float v, Vector3f normal, boolean eye) {}

    private final Vertex[] vertices = new Vertex[24];

    static BalloonMesh box(BalloonUv skin, double cx, double cy, double cz,
            double pitch, double yaw, double roll) {
        return new BalloonMesh(skin, (float) cx, (float) cy, (float) cz,
                new Quaternionf().rotationXYZ((float) Math.toRadians(pitch),
                        (float) Math.toRadians(yaw), (float) Math.toRadians(roll)));
    }

    private BalloonMesh(BalloonUv skin, float x, float y, float z, Quaternionf turn) {
        Vector3f[] points = new Vector3f[8];
        for (int i = 0; i < points.length; i++) {
            points[i] = new Vector3f((i & 1) == 0 ? -skin.w : skin.w,
                    (i & 2) == 0 ? -skin.h : skin.h, (i & 4) == 0 ? -skin.d : skin.d)
                    .mul(0.5F).rotate(turn).add(x, y, z);
        }
        for (int face = 0; face < CORNERS.length; face++) {
            int[] indices = CORNERS[face];
            Vector3f first = points[indices[0]];
            Vector3f normal = new Vector3f(points[indices[1]]).sub(first)
                    .cross(new Vector3f(points[indices[3]]).sub(first)).normalize();
            int width = face == 2 || face == 4 ? skin.d : skin.w;
            int height = face < 2 ? skin.d : skin.h;
            for (int i = 0; i < 4; i++) {
                int u = skin.origin[face * 2] + (i >= 2 ? width : 0);
                int v = skin.origin[face * 2 + 1] + (i == 1 || i == 2 ? height : 0);
                vertices[face * 4 + i] = new Vertex(points[indices[i]], u * TEXEL, v * TEXEL,
                        normal, skin == BalloonUv.EYE && face == 3);
            }
        }
    }

    void draw(PoseStack.Pose pose, VertexConsumer out, int light) {
        for (Vertex vertex : vertices) {
            Vector3f p = vertex.point, n = vertex.normal;
            out.addVertex(pose, p.x, p.y, p.z).setColor(-1).setUv(vertex.u, vertex.v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(vertex.eye ? LightTexture.FULL_BRIGHT : light)
                    .setNormal(pose, n.x, n.y, n.z);
        }
    }
}
