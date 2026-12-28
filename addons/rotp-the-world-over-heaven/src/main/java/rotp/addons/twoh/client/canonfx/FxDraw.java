package rotp.addons.twoh.client.canonfx;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.client.rendertype.ModRenderTypes;

/**
 * Quads of the canon FX, in camera-relative coordinates: solid unlit geometry (the beacon beam's type, which shader packs
 * draw as emissive), translucent geometry in the core's Stand translucency queue, additive light
 * ({@link RenderType#eyes}), axis-aligned boxes, camera-facing squares and flat runs on the ground's 1/16 texel grid
 * (pixel rings and discs). The translucent parts do not use the beacon beam's translucent type: a shader pack's
 * beacon-beam program may alpha-test them away (iterationRP discards alpha below 0.9). The queue is composited after a
 * pack's final image, as the Stands are; its entity shader lights by the normal, so every vertex here faces up.
 */
@OnlyIn(Dist.CLIENT)
public final class FxDraw {
    public static final ResourceLocation SOLID = TheWorldOverHeavenAddon.id("textures/fx/canon/solid.png");
    public static final float PX = 1.0F / 16.0F;

    /** One frame's drawing context; {@code glass} is its translucent type (one queue batch per context). */
    public record Ctx(MultiBufferSource buffers, PoseStack.Pose pose, Vec3 camera, Vector3f left, Vector3f up,
                      RenderType glass) {
        public Ctx(MultiBufferSource buffers, PoseStack.Pose pose, Vec3 camera, Vector3f left, Vector3f up) {
            this(buffers, pose, camera, left, up, translucentType(SOLID));
        }

        public static Ctx of(MultiBufferSource buffers, PoseStack.Pose pose, Camera camera) {
            return new Ctx(buffers, pose, camera.getPosition(), new Vector3f(camera.getLeftVector()),
                    new Vector3f(camera.getUpVector()));
        }

        public VertexConsumer opaque() {
            return buffers.getBuffer(RenderType.beaconBeam(SOLID, false));
        }

        public VertexConsumer translucent() {
            return buffers.getBuffer(glass);
        }

        public VertexConsumer additive() {
            return buffers.getBuffer(RenderType.eyes(SOLID));
        }

        public float rx(double x) {
            return (float) (x - camera.x);
        }

        public float ry(double y) {
            return (float) (y - camera.y);
        }

        public float rz(double z) {
            return (float) (z - camera.z);
        }
    }

    private FxDraw() {}

    /**
     * The translucent type for a texture: the core's Stand translucency queue, unlit (the effects give off their own
     * light), no depth write and no culling, as the beacon beam's translucent type wrote no depth (callers emit only the
     * faces they want seen).
     */
    public static RenderType translucentType(ResourceLocation texture) {
        return ModRenderTypes.standEmissiveNoDepthWrite(texture);
    }

    /** The eye in the pose's local coordinates (the pose maps local coordinates to camera-relative ones). */
    public static Vector3f eye(PoseStack.Pose pose) {
        return pose.pose().invert(new Matrix4f()).transformPosition(new Vector3f());
    }

    /** Colour with alpha; additive quads take their brightness from the colour, so pass {@code premultiply}. */
    public static int argb(int rgb, float alpha) {
        int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
        return a << 24 | (rgb & 0xFFFFFF);
    }

    public static int premultiply(int rgb, float alpha) {
        float k = Math.max(0.0F, Math.min(1.0F, alpha));
        int r = Math.round(((rgb >> 16) & 255) * k);
        int g = Math.round(((rgb >> 8) & 255) * k);
        int b = Math.round((rgb & 255) * k);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /**
     * One vertex, full bright. The normal is written as up whatever is passed: the unlit types ignore it, and the
     * translucent queue's entity shader would otherwise darken side and bottom faces.
     */
    public static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int argb,
                              float nx, float ny, float nz) {
        out.addVertex(pose, x, y, z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /**
     * An axis-aligned box in the pose's local coordinates, six faces wound outward; only the faces turned to the eye are
     * emitted, so a type without culling (the translucent queue) draws what a culled one did.
     */
    public static void box(VertexConsumer out, PoseStack.Pose pose, float x0, float y0, float z0, float x1, float y1, float z1,
                           int argb) {
        Vector3f e = eye(pose);
        // +Y, -Y
        if (e.y > y1) quad(out, pose, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, argb, 0, 1, 0);
        if (e.y < y0) quad(out, pose, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, argb, 0, -1, 0);
        // -Z, +Z
        if (e.z < z0) quad(out, pose, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, argb, 0, 0, -1);
        if (e.z > z1) quad(out, pose, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, argb, 0, 0, 1);
        // -X, +X
        if (e.x < x0) quad(out, pose, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, argb, -1, 0, 0);
        if (e.x > x1) quad(out, pose, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, argb, 1, 0, 0);
    }

    public static void quad(VertexConsumer out, PoseStack.Pose pose, float ax, float ay, float az, float bx, float by, float bz,
                            float cx, float cy, float cz, float dx, float dy, float dz, int argb, float nx, float ny, float nz) {
        vertex(out, pose, ax, ay, az, 0, 0, argb, nx, ny, nz);
        vertex(out, pose, bx, by, bz, 0, 1, argb, nx, ny, nz);
        vertex(out, pose, cx, cy, cz, 1, 1, argb, nx, ny, nz);
        vertex(out, pose, dx, dy, dz, 1, 0, argb, nx, ny, nz);
    }

    /** A square turned to the camera, {@code half} blocks to each side, at a camera-relative point. */
    public static void square(VertexConsumer out, Ctx ctx, float x, float y, float z, float half, int argb) {
        float lx = ctx.left().x() * half;
        float ly = ctx.left().y() * half;
        float lz = ctx.left().z() * half;
        float ux = ctx.up().x() * half;
        float uy = ctx.up().y() * half;
        float uz = ctx.up().z() * half;
        PoseStack.Pose pose = ctx.pose();
        // left vector points left: the quad's corners counter-clockwise as seen from the camera
        vertex(out, pose, x + lx + ux, y + ly + uy, z + lz + uz, 0, 0, argb, 0, 1, 0);
        vertex(out, pose, x + lx - ux, y + ly - uy, z + lz - uz, 0, 1, argb, 0, 1, 0);
        vertex(out, pose, x - lx - ux, y - ly - uy, z - lz - uz, 1, 1, argb, 0, 1, 0);
        vertex(out, pose, x - lx + ux, y - ly + uy, z - lz + uz, 1, 0, argb, 0, 1, 0);
    }

    /** A square at a world point. */
    public static void squareAt(VertexConsumer out, Ctx ctx, double wx, double wy, double wz, float half, int argb) {
        square(out, ctx, ctx.rx(wx), ctx.ry(wy), ctx.rz(wz), half, argb);
    }

    /**
     * The texels of the world's 1/16 grid on the plane {@code y} whose centres lie between {@code rIn} and {@code rOut}
     * from the world point (cx, cz): one flat run per texel row and side, facing up. rIn 0 gives a disc.
     */
    public static int groundAnnulus(VertexConsumer out, Ctx ctx, double cx, double y, double cz, float rIn, float rOut,
                                    int argb) {
        if (rOut <= 0.0F || rOut <= rIn) {
            return 0;
        }
        int quads = 0;
        int rowLo = (int) Math.floor((cz - rOut) * 16.0) - 1;
        int rowHi = (int) Math.ceil((cz + rOut) * 16.0) + 1;
        float yy = ctx.ry(y);
        for (int row = rowLo; row <= rowHi; row++) {
            double zc = (row + 0.5) / 16.0 - cz;
            double outer = rOut * (double) rOut - zc * zc;
            if (outer < 0.0) {
                continue;
            }
            double inner = rIn * (double) rIn - zc * zc;
            double xo = Math.sqrt(outer);
            double z0 = row / 16.0;
            double z1 = z0 + PX;
            if (inner <= 0.0) {
                quads += run(out, ctx, cx - xo, cx + xo, z0, z1, yy, argb);
            } else {
                double xi = Math.sqrt(inner);
                quads += run(out, ctx, cx - xo, cx - xi, z0, z1, yy, argb);
                quads += run(out, ctx, cx + xi, cx + xo, z0, z1, yy, argb);
            }
        }
        return quads;
    }

    /** The texel columns whose centres lie in [xa, xb], as one flat quad. */
    private static int run(VertexConsumer out, Ctx ctx, double xa, double xb, double z0, double z1, float y, int argb) {
        int c0 = (int) Math.ceil(xa * 16.0 - 0.5);
        int c1 = (int) Math.floor(xb * 16.0 - 0.5);
        if (c1 < c0) {
            return 0;
        }
        float x0 = ctx.rx(c0 / 16.0);
        float x1 = ctx.rx((c1 + 1) / 16.0);
        float za = ctx.rz(z0);
        float zb = ctx.rz(z1);
        quad(out, ctx.pose(), x0, y, za, x0, y, zb, x1, y, zb, x1, y, za, argb, 0, 1, 0);
        return 1;
    }
}
