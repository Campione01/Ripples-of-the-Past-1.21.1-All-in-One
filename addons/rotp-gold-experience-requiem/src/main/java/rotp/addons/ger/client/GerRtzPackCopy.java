package rotp.addons.ger.client;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.StandTranslucencyFramebuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * One golden copy of a body under a shader pack ({@link GerRtzGhostTrailRenderer}). In the pack's own picture it is hardly golden:
 * packs mix in linear light, where a fifth of a dark body adds nothing beside a bright sky, and what it stands before misses the
 * gold and the cosmos that are painted over that picture. So it goes into the core's Stand queue, which lays it over the finished
 * one, as it looks without a pack.
 *
 * <p>A copy is a group of its own there: its nearest surface is found first and then laid over once. Render thread.</p>
 */
@OnlyIn(Dist.CLIENT)
final class GerRtzPackCopy implements MultiBufferSource {
    private static final int BUFFER_BYTES = 256 * 1024;
    private static final ByteBufferBuilder STORAGE = new ByteBufferBuilder(BUFFER_BYTES);
    private static final VertexConsumer NOTHING = new Nothing();

    @Nullable private static ShaderInstance program;

    private final MultiBufferSource.BufferSource meshes = MultiBufferSource.immediate(STORAGE);
    private final StandTranslucencyFramebuffer queue;
    private final ShaderInstance copyProgram;
    private final Place place;
    private final double viewDepth;
    private final float alpha;
    private int surfaces;
    @Nullable private RenderType lastSource;
    @Nullable private RenderType last;

    private record Place(int entityId, int index) {}

    private GerRtzPackCopy(StandTranslucencyFramebuffer queue, ShaderInstance copyProgram, Place place, double viewDepth, float alpha) {
        this.queue = queue;
        this.copyProgram = copyProgram;
        this.place = place;
        this.viewDepth = viewDepth;
        this.alpha = alpha;
    }

    static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        ModShaders.loadPrivateTargetCoreShader(event, GoldExperienceRequiemAddon.id("rtz_copy"),
                DefaultVertexFormat.NEW_ENTITY, loaded -> program = loaded);
    }

    /** Whether copies are drawn this way in this frame. Else they go into the picture the world is drawn in. */
    static boolean inUse() {
        ModShaders shaders = ModShaders.getInstance();
        return program != null && ClientRenderCompatibility.snapshot().irisShaderPackInUse() && !GerRtzPackAccess.inShadowPass()
                && shaders != null && shaders.standTranslucencyFramebuffer != null
                && shaders.standTranslucencyFramebuffer.canResolveBodySurface();
    }

    /**
     * Only while {@link #inUse}. {@link #end} after the body is drawn.
     *
     * @param viewDepth how far before the camera it stands, along the look, in blocks
     */
    static GerRtzPackCopy of(int entityId, int index, double viewDepth, float alpha) {
        return new GerRtzPackCopy(ModShaders.getInstance().standTranslucencyFramebuffer, program,
                new Place(entityId, index), viewDepth, alpha);
    }

    void end() {
        meshes.endBatch();
    }

    /** Every textured surface; nothing of glints, lines and light. */
    @Override
    public VertexConsumer getBuffer(RenderType source) {
        if (source.format() != DefaultVertexFormat.NEW_ENTITY) {
            return NOTHING;
        }
        if (source != lastSource) {
            lastSource = source;
            last = new Surface(source);
        }
        return meshes.getBuffer(last);
    }

    /** Stands in for a type of the body's while its surface is written, and hands the finished mesh to the queue. */
    private final class Surface extends RenderType {
        private final RenderType source;

        private Surface(RenderType source) {
            super("geraddon:rtz_copy_surface", source.format(), source.mode(), source.bufferSize(), false, false, () -> {}, () -> {});
            this.source = source;
        }

        @Override
        public void draw(MeshData mesh) {
            int skin = textureOf(source);
            if (skin == 0) {
                mesh.close();
                return;
            }
            queue.drawStandSurface(mesh, new Material(copyProgram, skin, alpha), copyProgram, viewDepth, place.entityId(), place,
                    surfaces++, true);
        }
    }

    /** A type tells its texture to nobody, but it sets it. 0 for one that has none. */
    private static int textureOf(RenderType source) {
        RenderSystem.setShaderTexture(0, 0);
        source.setupRenderState();
        try {
            return RenderSystem.getShaderTexture(0);
        }
        finally {
            source.clearRenderState();
        }
    }

    /** What the queue draws one surface with, after its mesh was made: it keeps its own values and sets them at its own draw. */
    private static final class Material extends RenderType {
        private Material(ShaderInstance program, int skin, float alpha) {
            this(create("geraddon:rtz_copy", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                    TRANSIENT_BUFFER_SIZE, false, false, CompositeState.builder()
                            .setShaderState(new ShaderStateShard(() -> program))
                            // The nearest surface takes the place of what is behind it in the copy.
                            .setTransparencyState(NO_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setCullState(NO_CULL)
                            .setWriteMaskState(COLOR_DEPTH_WRITE)
                            .createCompositeState(false)), () -> {
                                RenderSystem.setShaderTexture(0, skin);
                                program.safeGetUniform("Gold").set(
                                        GerRtzGhostFade.red(), GerRtzGhostFade.green(), GerRtzGhostFade.blue());
                                program.safeGetUniform("Opacity").set(alpha);
                            });
        }

        private Material(RenderType state, Runnable values) {
            super("geraddon:rtz_copy", state.format(), state.mode(), state.bufferSize(), false, false,
                    () -> {
                        state.setupRenderState();
                        values.run();
                    }, state::clearRenderState);
        }
    }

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
