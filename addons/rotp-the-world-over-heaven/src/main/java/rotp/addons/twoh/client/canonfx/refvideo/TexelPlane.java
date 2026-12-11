package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.Arrays;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * Texels of 1/16 block on a plane turned to the viewer (the classic reference-video effects): texel (i, j) covers
 * [i, i + 1) x [j, j + 1) sixteenths right and up of the plane's origin. Each row's run of one colour is one quad, so a
 * crack of a hundred texels is a few dozen quads, and every edge is a pixel edge.
 */
@OnlyIn(Dist.CLIENT)
public final class TexelPlane {
    private static final float PX = 1.0F / 16.0F;

    private TexelPlane() {}

    /** The camera's right vector (the context keeps its left). */
    public static Vector3f right(FxDraw.Ctx ctx) {
        return new Vector3f(ctx.left()).negate();
    }

    /**
     * Draws the texels at the world point {@code origin} with alpha 1 (opaque, or full light on an additive type);
     * returns the number of quads.
     */
    public static int draw(VertexConsumer out, FxDraw.Ctx ctx, Vec3 origin, Long2IntMap texels) {
        if (texels.isEmpty()) {
            return 0;
        }
        Vector3f r = right(ctx);
        Vector3f u = new Vector3f(ctx.up());
        float ox = ctx.rx(origin.x);
        float oy = ctx.ry(origin.y);
        float oz = ctx.rz(origin.z);
        long[] keys = texels.keySet().toLongArray();
        // rows (j) then columns (i), so equal neighbours in a row merge into one run; i biased so it sorts signed
        long[] order = new long[keys.length];
        for (int k = 0; k < keys.length; k++) {
            int i = MarkCracks.unpackI(keys[k]);
            int j = MarkCracks.unpackJ(keys[k]);
            order[k] = (long) j << 32 | (i + 0x80000000L);
        }
        Arrays.sort(order);
        int quads = 0;
        int k = 0;
        while (k < order.length) {
            int j = (int) (order[k] >> 32);
            int i0 = (int) ((order[k] & 0xFFFFFFFFL) - 0x80000000L);
            int colour = texels.get(MarkCracks.pack(i0, j));
            int i1 = i0;
            int n = k + 1;
            while (n < order.length && (int) (order[n] >> 32) == j
                    && (int) ((order[n] & 0xFFFFFFFFL) - 0x80000000L) == i1 + 1
                    && texels.get(MarkCracks.pack(i1 + 1, j)) == colour) {
                i1++;
                n++;
            }
            quad(out, ctx, ox, oy, oz, r, u, i0 * PX, (i1 + 1) * PX, j * PX, (j + 1) * PX, 0xFF000000 | colour);
            quads++;
            k = n;
        }
        return quads;
    }

    private static void quad(VertexConsumer out, FxDraw.Ctx ctx, float ox, float oy, float oz, Vector3f r, Vector3f u,
                             float x0, float x1, float y0, float y1, int argb) {
        // corners counter-clockwise as seen from the camera, as FxDraw.square
        corner(out, ctx, ox, oy, oz, r, u, x0, y1, 0, 0, argb);
        corner(out, ctx, ox, oy, oz, r, u, x0, y0, 0, 1, argb);
        corner(out, ctx, ox, oy, oz, r, u, x1, y0, 1, 1, argb);
        corner(out, ctx, ox, oy, oz, r, u, x1, y1, 1, 0, argb);
    }

    /** As FxDraw.vertex (full bright, no overlay), without loading FxDraw's textures. */
    private static void corner(VertexConsumer out, FxDraw.Ctx ctx, float ox, float oy, float oz, Vector3f r, Vector3f u,
                               float x, float y, float tu, float tv, int argb) {
        out.addVertex(ctx.pose(), ox + r.x() * x + u.x() * y, oy + r.y() * x + u.y() * y, oz + r.z() * x + u.z() * y)
                .setColor(argb).setUv(tu, tv).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(ctx.pose(), 0, 1, 0);
    }
}
