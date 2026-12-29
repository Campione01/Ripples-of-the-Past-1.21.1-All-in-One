package rotp.addons.twoh.client.fx;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * Draws AscensionRelics' things: the parts of the corpse as their items' own models, for both looks; with the canon FX's
 * quads the balls round them in see-through gold over added light and the press's star in added light, both as camera-facing
 * pixel sprites (one quad per run of equal texels), and the gold squares as added camera-facing squares.
 */
@OnlyIn(Dist.CLIENT)
public final class AscensionClassic {
    private static final float[][] BALL = AscensionRelics.ball(false, false);
    private static final float[][] EYE_BALL = AscensionRelics.ball(true, false);
    private static final float[][] BALL_LIGHT = AscensionRelics.ball(false, true);
    private static final float[][] EYE_BALL_LIGHT = AscensionRelics.ball(true, true);
    private static final float[][] STAR = AscensionRelics.star();
    private static final Part[] PARTS = new Part[AscensionRelics.RELICS];

    private AscensionClassic() {}

    public static void render(FxDraw.Ctx ctx, List<AscensionRelics.Prim> prims) {
        VertexConsumer added = null;
        for (AscensionRelics.Prim p : prims) {
            switch (p.kind()) {
                case STAR -> {
                    added = added != null ? added : ctx.additive();
                    sprite(added, ctx, p.at(), (float) p.size(), STAR, 32, (float) p.amount(), false);
                }
                case BALL_LIGHT, EYE_BALL_LIGHT -> {
                    added = added != null ? added : ctx.additive();
                    sprite(added, ctx, p.at(), (float) p.size(),
                            p.kind() == AscensionRelics.Kind.EYE_BALL_LIGHT ? EYE_BALL_LIGHT : BALL_LIGHT,
                            AscensionRelics.BALL_TEXELS, (float) p.amount(), false);
                }
                case MOTE -> {
                    added = added != null ? added : ctx.additive();
                    if (p.amount() > 0.0) {
                        FxDraw.squareAt(added, ctx, p.at().x, p.at().y, p.at().z, (float) p.size() * 0.5F,
                                FxDraw.premultiply(p.rgb(), (float) p.amount()));
                    }
                }
                default -> { }
            }
        }
        // after the added light: another type ends the buffer that is being filled
        VertexConsumer covering = null;
        for (AscensionRelics.Prim p : prims) {
            boolean ofEye = p.kind() == AscensionRelics.Kind.EYE_BALL;
            if (ofEye || p.kind() == AscensionRelics.Kind.BALL) {
                covering = covering != null ? covering : ctx.translucent();
                sprite(covering, ctx, p.at(), (float) p.size(), ofEye ? EYE_BALL : BALL, AscensionRelics.BALL_TEXELS,
                        (float) p.amount(), true);
            }
        }
    }

    /**
     * A camera-facing n x n sprite of size blocks at a world point; each texel's colour times its alpha and strength, or
     * ({@code covers}) the colour itself, as much of it over the ground as its alpha times strength.
     */
    static void sprite(VertexConsumer out, FxDraw.Ctx ctx, Vec3 at, float size, float[][] texels, int n, float strength,
                       boolean covers) {
        if (strength <= 0.0F || size <= 0.0F) {
            return;
        }
        float cell = size / n;
        Vector3f r = new Vector3f(ctx.left()).negate();
        Vector3f u = new Vector3f(ctx.up());
        float ox = ctx.rx(at.x);
        float oy = ctx.ry(at.y);
        float oz = ctx.rz(at.z);
        PoseStack.Pose pose = ctx.pose();
        for (int j = 0; j < n; j++) {
            int i = 0;
            while (i < n) {
                float[] c = texels[j * n + i];
                int i1 = i + 1;
                while (i1 < n && java.util.Arrays.equals(texels[j * n + i1], c)) {
                    i1++;
                }
                if (c[3] > 0.0F) {
                    float k = c[3] * strength;
                    float of = covers ? 1.0F : k;
                    int argb = (covers ? clamp(k) : 255) << 24 | clamp(c[0] * of) << 16 | clamp(c[1] * of) << 8 | clamp(c[2] * of);
                    float x0 = (i - n / 2.0F) * cell;
                    float x1 = (i1 - n / 2.0F) * cell;
                    float y0 = (n / 2.0F - j - 1) * cell;
                    float y1 = (n / 2.0F - j) * cell;
                    // counter-clockwise as seen from the camera, as FxDraw.square
                    corner(out, pose, ox, oy, oz, r, u, x0, y1, argb);
                    corner(out, pose, ox, oy, oz, r, u, x0, y0, argb);
                    corner(out, pose, ox, oy, oz, r, u, x1, y0, argb);
                    corner(out, pose, ox, oy, oz, r, u, x1, y1, argb);
                }
                i = i1;
            }
        }
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, float ox, float oy, float oz, Vector3f r, Vector3f u,
                               float x, float y, int argb) {
        FxDraw.vertex(out, pose, ox + r.x() * x + u.x() * y, oy + r.y() * x + u.y() * y, oz + r.z() * x + u.z() * y, 0, 0,
                argb, 0, 1, 0);
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255.0F)));
    }

    /**
     * The parts of the corpse, each as the game draws its item, shine included; the same in both looks. For the stage before
     * water and glass: solid, so that those are drawn over them, in Fabulous graphics as well. Without rotp-d4c there are none.
     *
     * @param light the packed light they are seen in
     */
    static void relics(MultiBufferSource.BufferSource buffers, FxDraw.Ctx ctx, List<AscensionRelics.Relic> relics, int light) {
        relics(buffers, ctx, relics, light, Sheets.cutoutBlockSheet(), false);
        // after them: it is seen only where their faces are
        relics(buffers, ctx, relics, light, RenderType.glint(), true);
    }

    private static void relics(MultiBufferSource.BufferSource buffers, FxDraw.Ctx ctx, List<AscensionRelics.Relic> relics,
                               int light, RenderType type, boolean shine) {
        ItemRenderer items = Minecraft.getInstance().getItemRenderer();
        VertexConsumer out = buffers.getBuffer(type);
        PoseStack pose = new PoseStack();
        for (AscensionRelics.Relic relic : relics) {
            ItemStack stack = CorpseRelicItems.of(relic.index());
            if (stack.isEmpty() || relic.size() <= 0.0 || shine && !stack.hasFoil()) {
                continue;
            }
            Part part = part(relic.index(), stack, items.getModel(stack, Minecraft.getInstance().level, null, 0));
            if (part.largest() <= 0.0F) {
                continue;
            }
            float scale = (float) relic.size() / part.largest();
            pose.pushPose();
            pose.mulPose(ctx.pose().pose());
            pose.translate(ctx.rx(relic.at().x), ctx.ry(relic.at().y), ctx.rz(relic.at().z));
            pose.mulPose(turned(relic.turned()));
            pose.scale(scale, scale, scale);
            pose.translate(-part.x(), -part.y(), -part.z());
            for (BakedModel pass : part.model().getRenderPasses(stack, true)) {
                items.renderModelLists(pass, stack, light, OverlayTexture.NO_OVERLAY, pose, out);
            }
            pose.popPose();
        }
        buffers.endBatch(type);
    }

    /** A row-major 3 x 3 turn. */
    private static Matrix4f turned(double[] m) {
        return new Matrix4f(
                (float) m[0], (float) m[3], (float) m[6], 0.0F,
                (float) m[1], (float) m[4], (float) m[7], 0.0F,
                (float) m[2], (float) m[5], (float) m[8], 0.0F,
                0.0F, 0.0F, 0.0F, 1.0F);
    }

    /** A part's model with the middle and the largest side of the box round its faces, in blocks; no faces: 0. */
    private record Part(BakedModel model, float x, float y, float z, float largest) {}

    /** Measured once for each model: the parts lie where they lie in the whole body, not in the middle of their block. */
    private static Part part(int relic, ItemStack stack, BakedModel model) {
        Part known = PARTS[relic];
        if (known == null || known.model() != model) {
            known = measured(stack, model);
            PARTS[relic] = known;
        }
        return known;
    }

    private static Part measured(ItemStack stack, BakedModel model) {
        List<BakedQuad> faces = new ArrayList<>();
        RandomSource random = RandomSource.create(0L);
        for (BakedModel pass : model.getRenderPasses(stack, true)) {
            faces.addAll(pass.getQuads(null, null, random, ModelData.EMPTY, null));
            for (Direction side : Direction.values()) {
                faces.addAll(pass.getQuads(null, side, random, ModelData.EMPTY, null));
            }
        }
        if (faces.isEmpty()) {
            return new Part(model, 0.0F, 0.0F, 0.0F, 0.0F);
        }
        Vector3f least = new Vector3f(Float.MAX_VALUE);
        Vector3f most = new Vector3f(-Float.MAX_VALUE);
        for (BakedQuad face : faces) {
            int[] corners = face.getVertices();
            for (int i = IQuadTransformer.POSITION; i < corners.length; i += IQuadTransformer.STRIDE) {
                Vector3f corner = new Vector3f(Float.intBitsToFloat(corners[i]), Float.intBitsToFloat(corners[i + 1]),
                        Float.intBitsToFloat(corners[i + 2]));
                least.min(corner);
                most.max(corner);
            }
        }
        return new Part(model, (least.x + most.x) / 2.0F, (least.y + most.y) / 2.0F, (least.z + most.z) / 2.0F,
                Math.max(most.x - least.x, Math.max(most.y - least.y, most.z - least.z)));
    }
}
