package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.refvideo.TexelPlane;

/**
 * What the pixel pictures of one frame share: the camera, the clock, the sheet they lie on and the thread that paints them.
 *
 * @param right   the camera's axes, unit vectors in the world, as are {@code up} and {@code forward}
 * @param screen  from what is seen on the screen, -1 to 1, back to camera-relative positions
 * @param now     the canon FX's clock, in ticks, with the partial tick
 * @param pixelAngle how large a pixel of the screen is one block away, in blocks
 * @param sight   what the camera has in its picture
 */
@OnlyIn(Dist.CLIENT)
record PixelFrame(FxDraw.Ctx ctx, ClientLevel level, Vector3f right, Vector3f up, Vector3f forward, Matrix4f screen, float partial,
                  double now, float pixelAngle, PixelSheet sheet, PixelWorker worker, PixelPlane plane, Frustum sight) {
    static PixelFrame of(FxDraw.Ctx ctx, ClientLevel level, Matrix4f view, Matrix4f projection, float partial, double now, PixelSheet sheet,
                         PixelWorker worker) {
        Vector3f right = TexelPlane.right(ctx);
        Vector3f up = new Vector3f(ctx.up());
        Frustum sight = new Frustum(view, projection);
        sight.prepare(ctx.camera().x, ctx.camera().y, ctx.camera().z);
        return new PixelFrame(ctx, level, right, up, new Vector3f(up).cross(right).normalize(),
                new Matrix4f(projection).mul(view).invert(), partial, now,
                2.0F / (projection.m11() * Math.max(Minecraft.getInstance().getMainRenderTarget().height, 1)), sheet, worker, new PixelPlane(),
                sight);
    }

    Vector3f relative(Vec3 at) {
        return new Vector3f(ctx.rx(at.x), ctx.ry(at.y), ctx.rz(at.z));
    }

    /** Lays a picture on a plane that faces the camera, its middle at {@code at}, camera-relative. */
    void lay(PixelSheet.Place place, PixelPicture picture, Vector3f at, float cell) {
        PixelSheet.lay(PixelSheet.buffer(ctx.buffers()), plane.set(ctx.pose(), at, right, up, cell), place, picture);
    }
}
