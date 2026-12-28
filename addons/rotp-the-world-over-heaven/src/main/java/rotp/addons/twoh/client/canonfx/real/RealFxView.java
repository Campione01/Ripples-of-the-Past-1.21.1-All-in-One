package rotp.addons.twoh.client.canonfx.real;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * One frame's camera for the realistic FX (CANON-FX.md 12.3): the frame's size, the camera-relative view-projection and
 * its inverse, where the camera is, its axes, the projection's P11, the part of the depth copies a pack's upscaler
 * filled, the clock, and the sky's light at the effects.
 */
@OnlyIn(Dist.CLIENT)
public record RealFxView(int width, int height, Matrix4f viewProj, Matrix4f invViewProj, double camX, double camY,
                         double camZ, Vector3f fwd, Vector3f right, Vector3f up, float p11, float depthScaleX,
                         float depthScaleY, float time, Vector3f sunDir, Vector3f sunColor, Vector3f ambient) {

    /** One frame pixel at one block: 2 / (P11 x height). */
    public float pixelAngle() {
        return 2.0F / (p11 * height);
    }

    /**
     * The camera-relative point that is seen there and lies so many blocks ahead.
     *
     * @param x from the middle of the frame to the right, in halves of its width; {@code y}: up, in halves of its height
     */
    public Vector3f through(float x, float y, float ahead) {
        Vector4f far = invViewProj.transform(new Vector4f(x, y, 0.5F, 1.0F));
        Vector3f way = new Vector3f(far.x, far.y, far.z).div(far.w);
        return way.mul(ahead / way.dot(fwd));
    }

    /** A camera-relative point in frame pixels (GL: y up) and its view depth; null behind the camera. */
    @Nullable
    public float[] project(float x, float y, float z) {
        Vector4f c = viewProj.transform(new Vector4f(x, y, z, 1.0F));
        if (c.w <= 1.0E-4F) {
            return null;
        }
        return new float[] {(c.x / c.w * 0.5F + 0.5F) * width, (c.y / c.w * 0.5F + 0.5F) * height,
                x * fwd.x + y * fwd.y + z * fwd.z};
    }

    /**
     * The frame rectangle (x0, y0, x1, y1) a camera-relative sphere covers, a quarter larger for the projection's
     * stretch off the axis; the whole frame when the camera is in it or near it; null when it is behind the camera.
     */
    @Nullable
    public float[] sphereRect(float x, float y, float z, float r) {
        float d = (float) Math.sqrt(x * x + y * y + z * z);
        float zc = x * fwd.x + y * fwd.y + z * fwd.z;
        if (d <= r * 1.05F || zc <= r) {
            return zc + r <= 0.0F ? null : new float[] {0, 0, width, height};
        }
        float[] p = project(x, y, z);
        if (p == null) {
            return new float[] {0, 0, width, height};
        }
        float rp = r / ((zc - r) * pixelAngle()) * 1.25F + 2.0F;
        return new float[] {p[0] - rp, p[1] - rp, p[0] + rp, p[1] + rp};
    }

    /**
     * The frame rectangle of a camera-relative box; the whole frame when only some of its corners are behind the camera, null
     * when all of them are.
     */
    @Nullable
    public float[] boxRect(float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] out = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        int behind = 0;
        for (int i = 0; i < 8; i++) {
            float[] p = project((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
            if (p == null) {
                behind++;
                continue;
            }
            out[0] = Math.min(out[0], p[0]);
            out[1] = Math.min(out[1], p[1]);
            out[2] = Math.max(out[2], p[0]);
            out[3] = Math.max(out[3], p[1]);
        }
        if (behind > 0) {
            return behind == 8 ? null : new float[] {0, 0, width, height};
        }
        out[0] -= 2;
        out[1] -= 2;
        out[2] += 2;
        out[3] += 2;
        return out;
    }
}
