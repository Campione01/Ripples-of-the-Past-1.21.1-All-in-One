package rotp.addons.kingcrimson.client.epitaph;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.kingcrimson.client.KingCrimsonAfterimageHalo;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;

/**
 * A clip of Epitaph seen from the caster's own eye as it will be (EPITAPH-REDESIGN 6): its phantoms, his own
 * and what it rides left out, are drawn after the level into a target of their own, with the projection of now and the
 * view and camera of the eye of the future, and laid over the screen at the opacity of his setting. The terrain is the
 * screen's own. Over that comes the halo of their look (KingCrimsonAfterimageHalo), straight on the screen: at the opacity of the
 * bodies it would sink into the ground with them (EpitaphClipView.haloStrength). A phantom behind that eye, beyond the view
 * distance, or hidden by the blocks (found once a clip tick) is not drawn, nor any face of one over that eye.
 */
@OnlyIn(Dist.CLIENT)
public final class EpitaphClipOverlay {
    private static final Logger LOGGER = LogUtils.getLogger();

    @Nullable
    private static OwnTarget target;
    @Nullable
    private static OverlayBuffers buffers;
    /** A target that could not be made: no new try until the clip is over (close). */
    private static boolean allocationFailed;
    private static boolean failureLogged;

    private EpitaphClipOverlay() {}

    public static void afterLevel(RenderLevelStageEvent event) {
        if (!EpitaphClipClient.playing()) {
            close();
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float alpha = EpitaphClipClient.overlayAlpha(partial);
        EpitaphClipClient.Eye eye = EpitaphClipClient.eye(partial);
        EpitaphClientSession session = EpitaphClientSession.current();
        if (allocationFailed || alpha <= 0.0F || eye == null || session == null || !session.isClipSession()) {
            return;
        }
        draw(Minecraft.getInstance(), event, session, eye, partial, alpha);
    }

    private static void draw(Minecraft minecraft, RenderLevelStageEvent event, EpitaphClientSession session,
            EpitaphClipClient.Eye eye, float partial, float alpha) {
        int drawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int viewportX, viewportY, viewportWidth, viewportHeight;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            viewportX = viewport.get(0);
            viewportY = viewport.get(1);
            viewportWidth = viewport.get(2);
            viewportHeight = viewport.get(3);
        }
        int previousTexture = RenderSystem.getShaderTexture(0);
        try {
            if (!ensureTarget(Math.max(1, viewportWidth), Math.max(1, viewportHeight))) {
                return;
            }
            target.clear(Minecraft.ON_OSX);
            PhantomLook look = EpitaphClientSession.look();
            fromTheFuture(minecraft, event, eye, camera -> {
                List<Entity> shown = shown(minecraft, session, camera);
                drawPhantoms(look, shown, eye, partial);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer);
                GlStateManager._viewport(viewportX, viewportY, viewportWidth, viewportHeight);
                composite(alpha);
                if (look.hasHalo()) {
                    List<KingCrimsonAfterimageHalo.Body> bodies = new ArrayList<>();
                    shown.forEach(puppet -> bodies.add(source -> drawOne(look, puppet, eye.position(), partial, source)));
                    KingCrimsonAfterimageHalo.draw(new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf())),
                            event.getProjectionMatrix(), bodies, EpitaphClipClient.haloStrength(partial));
                }
            });
        }
        catch (RuntimeException | LinkageError failure) {
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.warn("Epitaph[client-clip] the clip could not be drawn from the eye of the future", failure);
            }
        }
        finally {
            RenderSystem.setShaderTexture(0, previousTexture);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer);
            GlStateManager._viewport(viewportX, viewportY, viewportWidth, viewportHeight);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
        }
    }

    // The game's drawing as the eye of the future has it, inside the flag, and as it was before again afterwards.
    private static void fromTheFuture(Minecraft minecraft, RenderLevelStageEvent event, EpitaphClipClient.Eye eye,
            Consumer<FutureCamera> drawing) {
        FutureCamera camera = new FutureCamera(eye, EpitaphClipClient.self() != null ? EpitaphClipClient.self() : minecraft.player);
        Quaternionf view = camera.rotation().conjugate(new Quaternionf());
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        Camera liveCamera = dispatcher.camera;
        Matrix4f previousProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting previousSorting = RenderSystem.getVertexSorting();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity().rotate(view);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(event.getProjectionMatrix()), VertexSorting.DISTANCE_TO_ORIGIN);
        // Renderers that face the camera or ask its distance (a thrown item's billboard) see the eye of the future.
        dispatcher.prepare(minecraft.level, camera, minecraft.crosshairPickEntity);
        boolean active = PhantomContext.active;
        PhantomContext.active = true;
        try {
            drawing.accept(camera);
        }
        finally {
            PhantomContext.active = active;
            if (liveCamera != null) {
                dispatcher.prepare(minecraft.level, liveCamera, minecraft.crosshairPickEntity);
            }
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
        }
    }

    private static List<Entity> shown(Minecraft minecraft, EpitaphClientSession session, FutureCamera camera) {
        List<Entity> shown = new ArrayList<>();
        Entity self = EpitaphClipClient.self();
        Vec3 from = camera.getPosition();
        Vec3 look = new Vec3(camera.getLookVector());
        double reach = minecraft.options.getEffectiveRenderDistance() * 16.0D;
        for (Entity puppet : session.world().puppets()) {
            if (EpitaphClipView.leftOut(self, puppet) || puppet.isRemoved()
                    || !EpitaphClipView.inFront(from, look, puppet.getBoundingBox(), reach) || EpitaphClipClient.hidden(puppet)) {
                continue;
            }
            shown.add(puppet);
        }
        return shown;
    }

    // The bodies, into the overlay's own target.
    private static void drawPhantoms(PhantomLook look, List<Entity> shown, EpitaphClipClient.Eye eye, float partial) {
        if (buffers == null) {
            buffers = new OverlayBuffers();
        }
        OverlayBuffers source = buffers;
        try {
            for (Entity puppet : shown) {
                drawOne(look, puppet, eye.position(), partial, source);
            }
            source.endBatch();
        }
        finally {
            source.discardUnfinished();
        }
    }

    private static void drawOne(PhantomLook look, Entity puppet, Vec3 from, float partial, MultiBufferSource source) {
        try {
            look.drawFrom(from, puppet, partial, source, nearRule(puppet));
        }
        catch (RuntimeException failure) {
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.warn("Epitaph[client-clip] the phantom of a {} could not be drawn", puppet.getType().toShortString(), failure);
            }
        }
    }

    private static PhantomLook.Near nearRule(Entity puppet) {
        return rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView.keepsNearTheEye(puppet) ? PhantomLook.Near.KEEP : PhantomLook.Near.DROP;
    }

    // The overlay is premultiplied (translucent drawing onto a clear target): scaled by the opacity and laid over.
    private static void composite(float alpha) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        Matrix4f previousProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting previousSorting = RenderSystem.getVertexSorting();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            RenderSystem.setShaderColor(alpha, alpha, alpha, alpha);
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            builder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F);
            builder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, 0.0F);
            builder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, 1.0F);
            builder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, 1.0F);
            BufferUploader.drawWithShader(builder.buildOrThrow());
        }
        finally {
            // the silhouettes of the halo take it as their opacity
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
        }
    }

    /**
     * The target at this size: the old one stays until a new one is whole; a new one that cannot be made gives back all it
     * took and is not tried again for this clip. False: nothing to draw into.
     */
    private static boolean ensureTarget(int width, int height) {
        if (target != null && target.width == width && target.height == height) {
            return true;
        }
        OwnTarget fresh = new OwnTarget();
        try {
            fresh.createBuffers(width, height, Minecraft.ON_OSX);
            fresh.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            fresh.setFilterMode(GL11.GL_LINEAR);
        }
        catch (RuntimeException failure) {
            fresh.destroyBuffers();
            allocationFailed = true;
            LOGGER.warn("Epitaph[client-clip] no target of {}x{} for the clip; it is not drawn from the eye of the future", width,
                    height, failure);
            return false;
        }
        if (target != null) {
            target.destroyBuffers();
        }
        target = fresh;
        return true;
    }

    /** No clip plays: the target and the buffers go, and the next clip may try again. */
    public static void close() {
        allocationFailed = false;
        failureLogged = false;
        if (target == null && buffers == null) {
            return;
        }
        RenderSystem.assertOnRenderThread();
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
        if (buffers != null) {
            buffers.close();
            buffers = null;
        }
    }

    /** A target of the overlay's own, made apart from its allocation so that a failed one can be given back whole. */
    private static final class OwnTarget extends RenderTarget {
        private OwnTarget() {
            super(true);
        }
    }

    /** The eye of the future as a camera, for the renderers that ask the camera; it posts no event of the game's. */
    private static final class FutureCamera extends Camera {
        private final Entity entity;

        private FutureCamera(EpitaphClipClient.Eye eye, Entity entity) {
            this.entity = entity;
            setRotation(eye.yaw(), eye.pitch());
            setPosition(eye.position());
        }

        @Override
        public Entity getEntity() {
            return entity;
        }

        @Override
        public boolean isInitialized() {
            return true;
        }
    }

    /**
     * The overlay's buffers: each render type its own, as the game gives the glints theirs, so that a renderer may hold
     * several at once (an enchanted item: its glint and itself); the glints are drawn last, on the depth of what they lie
     * on. Every type is wrapped to draw into the overlay's target.
     */
    private static final class OverlayBuffers implements MultiBufferSource {
        private final Map<RenderType, IntoTarget> wrapped = new IdentityHashMap<>();
        private final Map<RenderType, ByteBufferBuilder> storage = new IdentityHashMap<>();
        private final Map<RenderType, BufferBuilder> started = new IdentityHashMap<>();
        private final List<IntoTarget> order = new ArrayList<>();

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            IntoTarget into = wrapped.computeIfAbsent(type, IntoTarget::new);
            BufferBuilder builder = started.get(into);
            if (builder != null && !into.canConsolidateConsecutiveGeometry()) {
                draw(into, started.remove(into));
                order.remove(into);
                builder = null;
            }
            if (builder == null) {
                builder = new BufferBuilder(storage.computeIfAbsent(into, kind -> new ByteBufferBuilder(kind.bufferSize())),
                        into.mode(), into.format());
                started.put(into, builder);
                order.add(into);
            }
            return builder;
        }

        void endBatch() {
            for (IntoTarget into : List.copyOf(order)) {
                if (!into.glint) {
                    draw(into, started.remove(into));
                }
            }
            for (IntoTarget into : List.copyOf(order)) {
                if (into.glint) {
                    draw(into, started.remove(into));
                }
            }
            order.clear();
        }

        // After a failure inside a draw: what was begun is dropped, not drawn.
        void discardUnfinished() {
            for (BufferBuilder builder : started.values()) {
                MeshData mesh = builder.build();
                if (mesh != null) {
                    mesh.close();
                }
            }
            started.clear();
            order.clear();
        }

        private void draw(IntoTarget into, @Nullable BufferBuilder builder) {
            if (builder == null) {
                return;
            }
            MeshData mesh = builder.build();
            if (mesh == null) {
                return;
            }
            if (into.sortOnUpload) {
                mesh.sortQuads(storage.get(into), RenderSystem.getVertexSorting());
            }
            into.draw(mesh);
        }

        void close() {
            discardUnfinished();
            for (ByteBufferBuilder bytes : storage.values()) {
                bytes.close();
            }
            storage.clear();
            wrapped.clear();
        }
    }

    /** A type of the game with the overlay's target bound in place of the main one. */
    private static final class IntoTarget extends RenderType {
        private final boolean glint;

        private IntoTarget(RenderType type) {
            super("rotp_kingcrimson:epitaph_clip", type.format(), type.mode(), type.bufferSize(), false, type.sortOnUpload,
                    () -> {
                        type.setupRenderState();
                        target.bindWrite(true);
                    },
                    type::clearRenderState);
            this.glint = type == RenderType.glint() || type == RenderType.glintTranslucent() || type == RenderType.entityGlint()
                    || type == RenderType.entityGlintDirect() || type == RenderType.armorEntityGlint();
        }
    }
}
