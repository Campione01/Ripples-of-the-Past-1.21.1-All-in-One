package rotp.addons.twoh.client.canonfx.blink;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * What the Stand's afterimage is drawn into: one batch of its own, from which {@link GhostRoute} keeps the item glint (every
 * render type with the glint's vertex format, the vanilla ones and any other mod's) out. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class GhostBuffers implements MultiBufferSource {
    private final MultiBufferSource.BufferSource batch = MultiBufferSource.immediate(new ByteBufferBuilder(1536));
    private final GhostRoute<RenderType, VertexFormat, VertexConsumer> route = new GhostRoute<>(RenderType::format,
            DefaultVertexFormat.POSITION_TEX, batch::getBuffer, Nothing::new);

    @Override
    public VertexConsumer getBuffer(RenderType renderType) {
        return route.get(renderType);
    }

    /** Draws what the afterimage put into the batch. */
    void end() {
        batch.endBatch();
    }

    /**
     * Takes every vertex and keeps none. The route hands out a new one each time: a doubled consumer refuses two delegates
     * that are the same object.
     */
    private static final class Nothing implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
