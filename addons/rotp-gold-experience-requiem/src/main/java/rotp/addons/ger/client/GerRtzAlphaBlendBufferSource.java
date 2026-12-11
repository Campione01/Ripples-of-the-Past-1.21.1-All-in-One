package rotp.addons.ger.client;

import java.util.IdentityHashMap;
import java.util.Map;

import org.lwjgl.opengl.GL30;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Redirects entity and baked-model materials through a scoped alpha blend.
 *
 * <p>A material of positions and textures only is an enchantment glint (the game's, Gold Experience's, a mod's): the item
 * renderer asks for it beside the material it lies on and writes every vertex to both. It has no vertex colour to take a
 * copy's fade and gold from, and the blend set up here would draw it at full strength, so the copies carry none. Its
 * request is answered with a consumer that writes nothing and never reaches the private source, where it would end the
 * batch of the other material that is still being written to.</p>
 */
@OnlyIn(Dist.CLIENT)
final class GerRtzAlphaBlendBufferSource
        implements MultiBufferSource {
    private static final VertexConsumer DISCARDING_VERTICES =
            new DiscardingVertexConsumer();

    private final MultiBufferSource.BufferSource delegate;
    private final Map<RenderType, RenderType> alphaBlendTypes =
            new IdentityHashMap<>();
    private RenderTargetBinding renderTarget;

    private GerRtzAlphaBlendBufferSource(
            MultiBufferSource.BufferSource delegate) {
        this.delegate = delegate;
    }

    static GerRtzAlphaBlendBufferSource over(
            ByteBufferBuilder shared) {
        return new GerRtzAlphaBlendBufferSource(
                MultiBufferSource.immediate(shared));
    }

    void endBatch() {
        delegate.endBatch();
    }

    @Override
    public VertexConsumer getBuffer(RenderType renderType) {
        if (renderTarget == null) {
            throw new IllegalStateException(
                    "RTZ ghost render target is not captured");
        }
        if (renderType.format() == DefaultVertexFormat.POSITION_TEX) {
            return DISCARDING_VERTICES;
        }
        RenderType alphaBlendType =
                alphaBlendTypes.computeIfAbsent(
                        renderType,
                        AlphaBlendRenderType::new);
        return delegate.getBuffer(alphaBlendType);
    }

    void setRenderTarget(
            int drawFramebuffer,
            int readFramebuffer,
            int viewportX,
            int viewportY,
            int viewportWidth,
            int viewportHeight) {
        RenderSystem.assertOnRenderThread();
        renderTarget = new RenderTargetBinding(
                drawFramebuffer,
                readFramebuffer,
                viewportX,
                viewportY,
                viewportWidth,
                viewportHeight);
    }

    void clearRenderTarget() {
        renderTarget = null;
    }

    private void bindRenderTarget() {
        RenderTargetBinding target = renderTarget;
        if (target == null) {
            throw new IllegalStateException(
                    "RTZ ghost render target is not captured");
        }
        GL30.glBindFramebuffer(
                GL30.GL_DRAW_FRAMEBUFFER,
                target.drawFramebuffer());
        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                target.readFramebuffer());
        GlStateManager._viewport(
                target.viewportX(),
                target.viewportY(),
                target.viewportWidth(),
                target.viewportHeight());
    }

    private final class AlphaBlendRenderType
            extends RenderType {
        @Deprecated
        private AlphaBlendRenderType(RenderType source) {
            super(
                    "geraddon:rtz_ghost_alpha_blend",
                    source.format(),
                    source.mode(),
                    source.bufferSize(),
                    source.affectsCrumbling(),
                    source.sortOnUpload(),
                    () -> {
                        source.setupRenderState();
                        bindRenderTarget();
                        RenderSystem.enableBlend();
                        RenderSystem.defaultBlendFunc();
                    },
                    () -> {
                        try {
                            source.clearRenderState();
                        }
                        finally {
                            bindRenderTarget();
                        }
                    });
        }
    }

    private record RenderTargetBinding(
            int drawFramebuffer,
            int readFramebuffer,
            int viewportX,
            int viewportY,
            int viewportWidth,
            int viewportHeight) {}

    private static final class DiscardingVertexConsumer
            implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(
                float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(
                int red, int green, int blue, int alpha) {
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
        public VertexConsumer setNormal(
                float x, float y, float z) {
            return this;
        }
    }
}
