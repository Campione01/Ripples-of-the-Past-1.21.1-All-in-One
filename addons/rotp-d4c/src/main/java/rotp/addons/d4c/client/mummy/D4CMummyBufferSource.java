package rotp.addons.d4c.client.mummy;

import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.d4c.client.mummy.D4CMummyRenderTypes.Info;
import rotp.addons.d4c.mummy.D4CMummyEquipment;
import rotp.addons.d4c.mummy.D4CMummyLook;
import rotp.addons.d4c.mummy.D4CMummyRouting;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The buffers one mummified entity is drawn into: its body's textures swapped for their dried copies through the same
 * vanilla factory (same name, shader, format, blending and outline, so a shader pack keeps its entity program), its
 * equipment and effects as they are, and any other entity draw tinted.
 */
final class D4CMummyBufferSource implements MultiBufferSource {
    private final MultiBufferSource delegate;
    private final int stage;
    private final int tint;

    D4CMummyBufferSource(MultiBufferSource delegate, int stage) {
        this.delegate = delegate;
        this.stage = stage;
        this.tint = D4CMummyLook.tint(stage);
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        if (D4CMummyEquipment.active()) {
            return delegate.getBuffer(type);
        }
        Info info = D4CMummyRenderTypes.inspect(type);
        ResourceLocation texture = info.texture();
        D4CMummyRouting.Route route = D4CMummyRouting.route(info.name(), info.entityFormat(),
                texture == null ? null : texture.getNamespace(), texture == null ? null : texture.getPath(),
                texture != null && D4CMummyTextures.isAtlas(texture), false);
        if (route == D4CMummyRouting.Route.PASS) {
            return delegate.getBuffer(type);
        }
        if (route == D4CMummyRouting.Route.SWAP) {
            ResourceLocation dried = D4CMummyTextures.dried(texture, stage);
            RenderType swapped = dried == null ? null : D4CMummyRenderTypes.remake(info.name(), dried, info.outline());
            if (swapped != null) {
                return delegate.getBuffer(swapped);
            }
        }
        return new Tinted(delegate.getBuffer(type), tint);
    }

    /** Multiplies each vertex colour by the stage's tint. */
    private static final class Tinted implements VertexConsumer {
        private final VertexConsumer delegate;
        private final int red;
        private final int green;
        private final int blue;

        Tinted(VertexConsumer delegate, int tint) {
            this.delegate = delegate;
            this.red = tint >> 16 & 255;
            this.green = tint >> 8 & 255;
            this.blue = tint & 255;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            delegate.setColor(r * red / 255, g * green / 255, b * blue / 255, a);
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
