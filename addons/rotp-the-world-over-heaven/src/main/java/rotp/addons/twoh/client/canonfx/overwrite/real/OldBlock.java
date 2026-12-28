package rotp.addons.twoh.client.canonfx.overwrite.real;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.data.ModelData;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealBlockChange.Change;

/**
 * The block that stood there before a write, as this client still knew it: it lies over the new one, texel by texel, until
 * the front has passed ({@link BlockFront}), so that the one turns into the other inside its darkness. Its model is taken
 * down once, lit and shaded by its neighbours as in the world. Solid and cut out textures only: glass and liquids, and
 * what has no model, are not drawn; there the front runs over the new block alone.
 */
@OnlyIn(Dist.CLIENT)
final class OldBlock {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CORNERS = 4;
    private static final int TEXELS_PER_BLOCK = 16;
    /** It lies this far before the new block's faces, in blocks: nothing to be seen, and enough for the depth. */
    private static final float LIFT = 0.004F;
    /** A texel is the new block's once the front is this far past its middle: in its core, not at its rim. */
    private static final float PAST = 0.03F;
    private static boolean failureLogged;

    /** A face as the game would draw it; positions from the block's corner. */
    private static final class Face {
        final RenderType type;
        final float[] x = new float[CORNERS];
        final float[] y = new float[CORNERS];
        final float[] z = new float[CORNERS];
        final float[] u = new float[CORNERS];
        final float[] v = new float[CORNERS];
        /** Red, green, blue, block light, sky light. */
        final float[][] shade = new float[CORNERS][5];
        float normalX;
        float normalY;
        float normalZ;
        int across;
        int down;
        /** Where each texel lies on the front's way. */
        float[] lies;

        Face(RenderType type) {
            this.type = type;
        }

        int texels(int a, int b) {
            double length = Math.sqrt((x[a] - x[b]) * (x[a] - x[b]) + (y[a] - y[b]) * (y[a] - y[b]) + (z[a] - z[b]) * (z[a] - z[b]));
            return Math.min(Math.max((int) Math.round(length * TEXELS_PER_BLOCK), 1), TEXELS_PER_BLOCK);
        }

        static float at(float[] corners, float s, float t) {
            return between(corners[0], corners[1], corners[2], corners[3], s, t);
        }

        float shadeAt(int channel, float s, float t) {
            return between(shade[0][channel], shade[1][channel], shade[2][channel], shade[3][channel], s, t);
        }

        /** The corners go round the face. */
        private static float between(float a, float b, float c, float d, float s, float t) {
            return (1.0F - t) * ((1.0F - s) * a + s * b) + t * ((1.0F - s) * d + s * c);
        }
    }

    /** Takes down what the game's own block renderer writes. */
    private static final class Recorder implements VertexConsumer {
        private final RenderType type;
        private final List<Face> into;
        private Face face;
        private int corner = CORNERS;

        Recorder(RenderType type, List<Face> into) {
            this.type = type;
            this.into = into;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (++corner >= CORNERS) {
                corner = 0;
                face = new Face(type);
                into.add(face);
            }
            face.x[corner] = x;
            face.y[corner] = y;
            face.z[corner] = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            face.shade[corner][0] = red;
            face.shade[corner][1] = green;
            face.shade[corner][2] = blue;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            face.u[corner] = u;
            face.v[corner] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            face.shade[corner][3] = u;
            face.shade[corner][4] = v;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            face.normalX = x;
            face.normalY = y;
            face.normalZ = z;
            return this;
        }
    }

    private final BlockPos pos;
    private final int seed;
    private final List<Face> faces;

    /** {@code seed}: the write's own, by which it is found again in the next frame. */
    OldBlock(ClientLevel level, BlockPos pos, BlockState was, int seed, Change change, BlockFront front) {
        this.pos = pos.immutable();
        this.seed = seed;
        faces = faces(level, pos, was);
        double fromX = pos.getX() - change.x();
        double fromY = pos.getY() - change.y();
        double fromZ = pos.getZ() - change.z();
        for (Face face : faces) {
            face.across = face.texels(0, 1);
            face.down = face.texels(0, 3);
            face.lies = new float[face.across * face.down];
            for (int i = 0; i < face.lies.length; i++) {
                float s = (i % face.across + 0.5F) / face.across;
                float t = (i / face.across + 0.5F) / face.down;
                face.lies[i] = front.lies(fromX + Face.at(face.x, s, t), fromY + Face.at(face.y, s, t), fromZ + Face.at(face.z, s, t));
            }
        }
    }

    private static List<Face> faces(ClientLevel level, BlockPos pos, BlockState was) {
        List<Face> faces = new ArrayList<>();
        if (was.getRenderShape() != RenderShape.MODEL) {
            return faces;
        }
        try {
            BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
            BakedModel model = blocks.getBlockModel(was);
            ModelData data = model.getModelData(level, pos, was, ModelData.EMPTY);
            RandomSource random = RandomSource.create(was.getSeed(pos));
            for (RenderType type : model.getRenderTypes(was, random, data)) {
                if (type != RenderType.translucent()) {
                    random.setSeed(was.getSeed(pos));
                    blocks.renderBatched(was, pos, level, new PoseStack(), new Recorder(type, faces), true, random, data, type);
                }
            }
            return faces;
        } catch (RuntimeException e) {
            // a model that needs what the block has taken with it: the light runs over the new block alone
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.warn("The model of {}, which was overwritten, cannot be drawn once more", was, e);
            }
            return List.of();
        }
    }

    boolean is(BlockPos at, int write) {
        return seed == write && pos.equals(at);
    }

    /** What the light has not passed yet, at that age in ticks; the types it has drawn into go into {@code used}. */
    void draw(FxDraw.Ctx ctx, float age, Set<RenderType> used) {
        float x = ctx.rx(pos.getX());
        float y = ctx.ry(pos.getY());
        float z = ctx.rz(pos.getZ());
        float passed = BlockFront.reached(age) - PAST;
        for (Face face : faces) {
            VertexConsumer out = null;
            for (int row = 0; row < face.down; row++) {
                int from = -1;
                for (int cell = 0; cell <= face.across; cell++) {
                    boolean old = cell < face.across && face.lies[row * face.across + cell] >= passed;
                    if (old && from < 0) {
                        from = cell;
                    } else if (!old && from >= 0) {
                        if (out == null) {
                            out = ctx.buffers().getBuffer(face.type);
                            used.add(face.type);
                        }
                        run(out, ctx.pose(), face, x, y, z, from, cell, row);
                        from = -1;
                    }
                }
            }
        }
    }

    private static void run(VertexConsumer out, PoseStack.Pose pose, Face face, float x, float y, float z, int from, int to, int row) {
        float s0 = from / (float) face.across;
        float s1 = to / (float) face.across;
        float t0 = row / (float) face.down;
        float t1 = (row + 1) / (float) face.down;
        corner(out, pose, face, x, y, z, s0, t0);
        corner(out, pose, face, x, y, z, s1, t0);
        corner(out, pose, face, x, y, z, s1, t1);
        corner(out, pose, face, x, y, z, s0, t1);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, Face face, float x, float y, float z, float s, float t) {
        out.addVertex(pose, x + Face.at(face.x, s, t) + LIFT * face.normalX, y + Face.at(face.y, s, t) + LIFT * face.normalY,
                        z + Face.at(face.z, s, t) + LIFT * face.normalZ)
                .setColor(Math.round(face.shadeAt(0, s, t)), Math.round(face.shadeAt(1, s, t)), Math.round(face.shadeAt(2, s, t)), 255)
                .setUv(Face.at(face.u, s, t), Face.at(face.v, s, t))
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setUv2(Math.round(face.shadeAt(3, s, t)), Math.round(face.shadeAt(4, s, t)))
                .setNormal(pose, face.normalX, face.normalY, face.normalZ);
    }
}
