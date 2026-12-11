package rotp.addons.softandwet.client;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import rotp.core.api.client.render.ClientRenderCompatibility;

/**
 * Where the bubbles' translucent layers go. A shader pack draws entities into its shadow map as well, where a sheet of
 * translucent water or air becomes solid: a water shield cast a dark disc of shadow round its user. In the shadow pass
 * the layers are therefore not drawn (a bubble casts no shadow); everywhere else they go to the entity buffers as
 * before. How they blend against the sky is the shader pack's: a pack that puts the sky in after its entities (ITRP)
 * darkens every translucent entity there, which only the pack can change.
 */
public final class SwTranslucent {
    private static final VertexConsumer DROP = new Drop();

    private SwTranslucent() {}

    public static VertexConsumer buffer(MultiBufferSource buffers, RenderType type) {
        return ClientRenderCompatibility.isIrisShadowPass() ? DROP : buffers.getBuffer(type);
    }

    private static final class Drop implements VertexConsumer {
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
