package rotp.addons.achtungbaby.client;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;

/**
 * Draws an item at a fraction of its opacity: every vertex alpha is scaled, and the block atlas's opaque and cutout
 * item layers are swapped for the translucent one, since only that layer blends.
 */
public final class TranslucentItemBuffer implements MultiBufferSource {
    private final MultiBufferSource delegate;
    private final float alpha;

    public TranslucentItemBuffer(MultiBufferSource delegate, float alpha) {
        this.delegate = delegate;
        this.alpha = alpha;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        RenderType mapped = type == Sheets.solidBlockSheet() || type == Sheets.cutoutBlockSheet()
                ? Sheets.translucentCullBlockSheet()
                : type;
        return new AlphaConsumer(delegate.getBuffer(mapped), alpha);
    }

    private record AlphaConsumer(VertexConsumer delegate, float alpha) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            delegate.setColor(red, green, blue, Math.round(alpha * this.alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }
}
