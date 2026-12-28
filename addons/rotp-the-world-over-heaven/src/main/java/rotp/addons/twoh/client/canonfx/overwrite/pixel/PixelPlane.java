package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * The plane a picture is laid on: its origin and its two directions, already in the coordinates the vertices are written in,
 * so that each corner costs a few additions and no matrix.
 */
final class PixelPlane {
    private final Vector3f origin = new Vector3f();
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private final Vector3f normal = new Vector3f();

    /**
     * @param at    the plane's origin, camera-relative; {@code right} and {@code up}: unit vectors
     * @param cell  the side of a cell in blocks
     */
    PixelPlane set(PoseStack.Pose pose, Vector3f at, Vector3f right, Vector3f up, float cell) {
        Matrix4f m = pose.pose();
        m.transformPosition(at, origin);
        m.transformDirection(right, this.right).mul(cell);
        m.transformDirection(up, this.up).mul(cell);
        // up, as every quad of the canon FX has it (FxDraw.vertex)
        pose.normal().transform(0.0F, 1.0F, 0.0F, normal);
        return this;
    }

    /**
     * Lays the picture's rectangles, full bright.
     *
     * @param u0 where the picture's lower left cell lies on the sheet, in texels, as is {@code v0}
     * @param texel one texel of the sheet across, of its whole width; {@code texelUp}: of its height
     */
    void lay(VertexConsumer out, PixelPicture picture, int u0, int v0, float texel, float texelUp) {
        short[] c = picture.corners;
        for (int o = 0, end = 4 * picture.rects; o < end; o += 4) {
            float x0 = c[o] - picture.left;
            float x1 = c[o + 2] - picture.left;
            float y0 = c[o + 1] - picture.below;
            float y1 = c[o + 3] - picture.below;
            float left = (u0 + c[o]) * texel;
            float far = (u0 + c[o + 2]) * texel;
            float low = (v0 + c[o + 1]) * texelUp;
            float high = (v0 + c[o + 3]) * texelUp;
            // counter-clockwise as seen from the camera, as TexelPlane's
            corner(out, x0, y1, left, high);
            corner(out, x0, y0, left, low);
            corner(out, x1, y0, far, low);
            corner(out, x1, y1, far, high);
        }
    }

    private void corner(VertexConsumer out, float x, float y, float u, float v) {
        out.addVertex(origin.x + right.x * x + up.x * y, origin.y + right.y * x + up.y * y, origin.z + right.z * x + up.z * y, -1, u, v,
                OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, normal.x, normal.y, normal.z);
    }
}
