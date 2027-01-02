package rotp.addons.twoh.client.canonfx.bend;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** The view of the frame being drawn, kept from its entities until the bending joins the picture. Places are camera-relative. */
@OnlyIn(Dist.CLIENT)
final class BendView {
    private static final float NEAREST_BLOCKS = 0.05F;
    private static final Matrix4f PROJECTED = new Matrix4f();
    private static float verticalScale;
    private static Vec3 eye = Vec3.ZERO;

    /** A place on the screen. {@code x, y}: 0 to 1 from the lower left corner; {@code ahead}: in blocks. */
    record Spot(float x, float y, float ahead) {
        float pixelX(int width) {
            return x * width;
        }

        float pixelY(int height) {
            return y * height;
        }

        /** A block there, on the plane that faces the eye. */
        float blockPixels(int height) {
            return verticalScale / ahead * 0.5F * height;
        }

        boolean isAhead() {
            return ahead >= NEAREST_BLOCKS;
        }
    }

    private BendView() {}

    static void catchFrame(RenderLevelStageEvent event) {
        eye = event.getCamera().getPosition();
        event.getProjectionMatrix().mul(event.getModelViewMatrix(), PROJECTED);
        verticalScale = event.getProjectionMatrix().m11();
    }

    static Vec3 eye() {
        return eye;
    }

    /** A block's pixels one block before the eye. */
    static float blockPixelsAhead() {
        return verticalScale * 0.5F * Minecraft.getInstance().getMainRenderTarget().viewHeight;
    }

    static Vector3f fromEye(Vec3 place) {
        return place.subtract(eye).toVector3f();
    }

    static Spot spot(Vector3f place) {
        Vector4f clip = PROJECTED.transform(new Vector4f(place, 1.0F));
        return new Spot(clip.x / clip.w * 0.5F + 0.5F, clip.y / clip.w * 0.5F + 0.5F, clip.w);
    }

    static void set(ShaderInstance shader) {
        BendField.Rays rays = rays();
        set(shader, "uEye", rays.eye());
        set(shader, "uAhead", rays.ahead());
        set(shader, "uAcross", rays.across());
        set(shader, "uUpwards", rays.upwards());
    }

    /** Exact for any perspective, the bobbing of the view in it. */
    static BendField.Rays rays() {
        Matrix4f back = new Matrix4f(PROJECTED).invert();
        // all rays meet where the projection has no distance
        Vector4f open = back.transform(new Vector4f(0.0F, 0.0F, 1.0F, 0.0F));
        Vector3f from = new Vector3f(open.x, open.y, open.z).div(open.w);
        Vector3f middle = near(back, 0.0F, 0.0F).sub(from);
        Vector3f across = near(back, 1.0F, 0.0F).sub(from).sub(middle);
        Vector3f up = near(back, 0.0F, 1.0F).sub(from).sub(middle);
        float ahead = Math.abs(new Vector3f(across).cross(up).normalize().dot(middle));
        return new BendField.Rays(from, middle.div(ahead), across.div(ahead), up.div(ahead));
    }

    private static Vector3f near(Matrix4f back, float x, float y) {
        Vector4f at = back.transform(new Vector4f(x, y, -1.0F, 1.0F));
        return new Vector3f(at.x, at.y, at.z).div(at.w);
    }

    static void set(ShaderInstance shader, String name, float value) {
        shader.safeGetUniform(name).set(value);
    }

    static void set(ShaderInstance shader, String name, float first, float second) {
        shader.safeGetUniform(name).set(first, second);
    }

    static void set(ShaderInstance shader, String name, Vector3f value) {
        shader.safeGetUniform(name).set(value.x, value.y, value.z);
    }
}
