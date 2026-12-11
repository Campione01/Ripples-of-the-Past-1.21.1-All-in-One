package rotp.addons.twoh.client.canonfx.wind;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * The classic mini tornado's quads lit by the world (the coordinator, 2026-11-26: the white-grey motes and the ground
 * ring are not full bright; they darken with the light where they are, so at night they do not read as glowing). They go
 * into the same translucent queue as every classic effect ({@link FxDraw.Ctx#translucent()}, whose entity shader takes
 * the light map), but where {@link FxDraw#vertex} writes full bright each vertex here carries the packed block and sky
 * light of the block it is in; the normal is up, as FxDraw's.
 */
@OnlyIn(Dist.CLIENT)
public final class MiniTornadoLit {
    private MiniTornadoLit() {}

    /** The packed block and sky light at a world point (the block it is in). */
    public static int light(BlockAndTintGetter level, double x, double y, double z) {
        return LevelRenderer.getLightColor(level, BlockPos.containing(x, y, z));
    }

    public static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int argb,
                              int light) {
        out.addVertex(pose, x, y, z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /** A square turned to the camera at a world point, {@code half} blocks to each side, lit where it is. */
    public static void squareAt(VertexConsumer out, FxDraw.Ctx ctx, BlockAndTintGetter level, double wx, double wy, double wz,
                                float half, int argb) {
        int light = light(level, wx, wy, wz);
        float x = ctx.rx(wx);
        float y = ctx.ry(wy);
        float z = ctx.rz(wz);
        float lx = ctx.left().x() * half;
        float ly = ctx.left().y() * half;
        float lz = ctx.left().z() * half;
        float ux = ctx.up().x() * half;
        float uy = ctx.up().y() * half;
        float uz = ctx.up().z() * half;
        PoseStack.Pose pose = ctx.pose();
        vertex(out, pose, x + lx + ux, y + ly + uy, z + lz + uz, 0, 0, argb, light);
        vertex(out, pose, x + lx - ux, y + ly - uy, z + lz - uz, 0, 1, argb, light);
        vertex(out, pose, x - lx - ux, y - ly - uy, z - lz - uz, 1, 1, argb, light);
        vertex(out, pose, x - lx + ux, y - ly + uy, z - lz + uz, 1, 0, argb, light);
    }

    /**
     * The texels of the world's 1/16 grid on the plane {@code y} whose centres lie between {@code rIn} and {@code rOut}
     * from (cx, cz), one flat run per texel row and side facing up (as FxDraw.groundAnnulus), each run lit by the block
     * just above the plane at its middle.
     */
    public static int groundAnnulus(VertexConsumer out, FxDraw.Ctx ctx, BlockAndTintGetter level, double cx, double y,
                                    double cz, float rIn, float rOut, int argb) {
        if (rOut <= 0.0F || rOut <= rIn) {
            return 0;
        }
        int quads = 0;
        int rowLo = (int) Math.floor((cz - rOut) * 16.0) - 1;
        int rowHi = (int) Math.ceil((cz + rOut) * 16.0) + 1;
        for (int row = rowLo; row <= rowHi; row++) {
            double zc = (row + 0.5) / 16.0 - cz;
            double outer = rOut * (double) rOut - zc * zc;
            if (outer < 0.0) {
                continue;
            }
            double inner = rIn * (double) rIn - zc * zc;
            double xo = Math.sqrt(outer);
            double z0 = row / 16.0;
            double z1 = z0 + FxDraw.PX;
            if (inner <= 0.0) {
                quads += run(out, ctx, level, cx - xo, cx + xo, z0, z1, y, argb);
            } else {
                double xi = Math.sqrt(inner);
                quads += run(out, ctx, level, cx - xo, cx - xi, z0, z1, y, argb);
                quads += run(out, ctx, level, cx + xi, cx + xo, z0, z1, y, argb);
            }
        }
        return quads;
    }

    private static int run(VertexConsumer out, FxDraw.Ctx ctx, BlockAndTintGetter level, double xa, double xb, double z0,
                           double z1, double y, int argb) {
        int c0 = (int) Math.ceil(xa * 16.0 - 0.5);
        int c1 = (int) Math.floor(xb * 16.0 - 0.5);
        if (c1 < c0) {
            return 0;
        }
        int light = light(level, (c0 + c1 + 1) / 32.0, y + 0.01, (z0 + z1) * 0.5);
        float x0 = ctx.rx(c0 / 16.0);
        float x1 = ctx.rx((c1 + 1) / 16.0);
        float yy = ctx.ry(y);
        float za = ctx.rz(z0);
        float zb = ctx.rz(z1);
        PoseStack.Pose pose = ctx.pose();
        vertex(out, pose, x0, yy, za, 0, 0, argb, light);
        vertex(out, pose, x0, yy, zb, 0, 1, argb, light);
        vertex(out, pose, x1, yy, zb, 1, 1, argb, light);
        vertex(out, pose, x1, yy, za, 1, 0, argb, light);
        return 1;
    }
}
