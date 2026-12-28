package rotp.addons.twoh.client.overwrite.fx.preview;

import java.util.function.Consumer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.model.BakedQuad;

/** Takes what a renderer of the game writes and hands it on quad by quad, in the renderer's own coordinates. */
final class QuadRecorder implements VertexConsumer {
    static final int CORNERS = 4;

    final float[] x = new float[CORNERS];
    final float[] y = new float[CORNERS];
    final float[] z = new float[CORNERS];
    final float[] u = new float[CORNERS];
    final float[] v = new float[CORNERS];
    /** Red in the lowest byte, then green, blue and alpha: the tint with its shade. */
    final int[] colour = new int[CORNERS];
    /** Packed as the game packs it. */
    final int[] light = new int[CORNERS];
    /** Whether the model asks for a tint of this face, such as the biome's. */
    boolean tinted;

    private final Consumer<QuadRecorder> taker;
    private int corners;

    QuadRecorder(Consumer<QuadRecorder> taker) {
        this.taker = taker;
    }

    /** What was written last is whole; a renderer does not say so itself. */
    void end() {
        if (corners == CORNERS) taker.accept(this);
        corners = 0;
        tinted = false;
    }

    /** Forgets a quad that its renderer has broken off. */
    void drop() {
        corners = 0;
        tinted = false;
    }

    @Override
    public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float red, float green, float blue, float alpha,
            int[] lightmap, int packedOverlay, boolean readAlpha) {
        end();
        tinted = quad.isTinted();
        VertexConsumer.super.putBulkData(pose, quad, brightness, red, green, blue, alpha, lightmap, packedOverlay, readAlpha);
        end();
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (corners == CORNERS) {
            taker.accept(this);
            corners = 0;
        }
        this.x[corners] = x;
        this.y[corners] = y;
        this.z[corners] = z;
        colour[corners] = -1;
        corners++;
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        colour[corners - 1] = red & 0xFF | (green & 0xFF) << 8 | (blue & 0xFF) << 16 | (alpha & 0xFF) << 24;
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        this.u[corners - 1] = u;
        this.v[corners - 1] = v;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        light[corners - 1] = u & 0xFFFF | v << 16;
        return this;
    }

    @Override
    public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
        return this;
    }
}
